/* Verify installed APK bytes without PackageManager or Java signature objects. */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <unistd.h>
#include <zlib.h>
#include "sha256/sha256.h"
#include "guard_expected.h"

enum { GUARD_OK, GUARD_ARCHIVE, GUARD_SIGNER, GUARD_CONTENT };
typedef struct { const unsigned char *data; size_t size; } Slice;

static uint16_t u16(const unsigned char *p) { return p[0] | ((uint16_t)p[1] << 8); }
static uint32_t u32(const unsigned char *p) {
    return u16(p) | ((uint32_t)u16(p + 2) << 16);
}
static uint64_t u64(const unsigned char *p) { return u32(p) | ((uint64_t)u32(p + 4) << 32); }

static int read_at(int fd, uint64_t offset, void *buffer, size_t size) {
    unsigned char *p = buffer;
    while (size) {
        ssize_t n = pread(fd, p, size, (off_t)offset);
        if (n <= 0) return 0;
        p += n; offset += (size_t)n; size -= (size_t)n;
    }
    return 1;
}

static int take(Slice *input, Slice *out) {
    if (input->size < 4) return 0;
    uint32_t size = u32(input->data);
    if (size > input->size - 4) return 0;
    *out = (Slice){input->data + 4, size};
    input->data += size + 4; input->size -= size + 4;
    return 1;
}

static int signer_matches(Slice value, int version3) {
    Slice signers, signer, signed_data, digests, certificates, certificate, signatures, key;
    if (!take(&value, &signers) || value.size || !take(&signers, &signer) || signers.size ||
        !take(&signer, &signed_data) || !take(&signed_data, &digests) ||
        !take(&signed_data, &certificates) || !take(&certificates, &certificate) || !certificate.size) return 0;
    unsigned char digest[32];
    SHA256_CTX hash;
    sha256_init(&hash);
    sha256_update(&hash, certificate.data, certificate.size);
    sha256_final(&hash, digest);
    if (memcmp(digest, expected_certificate, 32)) return 0;
    if (version3) {
        if (signer.size < 8) return 0;
        signer.data += 8; signer.size -= 8;
    }
    return take(&signer, &signatures) && signatures.size && take(&signer, &key) && key.size && !signer.size;
}

static int signing_block(int fd, uint64_t central, uint64_t *block_start) {
    unsigned char footer[24], header[8];
    if (central < 32 || !read_at(fd, central - 24, footer, sizeof(footer)) ||
        memcmp(footer + 8, "APK Sig Block 42", 16)) return 0;
    uint64_t size = u64(footer);
    if (size < 24 || size > central - 8) return 0;
    *block_start = central - size - 8;
    if (!read_at(fd, *block_start, header, 8) || u64(header) != size) return 0;
    uint64_t at = *block_start + 8, end = central - 24;
    unsigned seen = 0;
    while (at < end) {
        unsigned char pair[12];
        if (end - at < 12 || !read_at(fd, at, pair, 12)) return 0;
        uint64_t length = u64(pair);
        if (length < 4 || length > end - at - 8) return 0;
        uint32_t id = u32(pair + 8);
        unsigned bit = id == 0x7109871a ? 1 : id == 0xf05368c0 ? 2 : id == 0x1b93ad61 ? 4 : 0;
        if (bit) {
            if (seen & bit) return 0;
            size_t payload = (size_t)(length - 4);
            unsigned char *data = malloc(payload);
            if (!data) return 0;
            int valid = read_at(fd, at + 12, data, payload) && signer_matches((Slice){data, payload}, bit != 1);
            free(data);
            if (!valid) return 0;
            seen |= bit;
        }
        at += length + 8;
    }
    return at == end && (seen & 1);
}

static int hash_entry(int fd, uint64_t at, uint32_t packed, uint32_t unpacked,
                      uint16_t method, unsigned char digest[32]) {
    unsigned char input[16384], output[16384];
    SHA256_CTX hash;
    sha256_init(&hash);
    if (method == 0) {
        if (packed != unpacked) return 0;
        while (packed) {
            size_t n = packed < sizeof(input) ? packed : sizeof(input);
            if (!read_at(fd, at, input, n)) return 0;
            sha256_update(&hash, input, n);
            packed -= n; at += n;
        }
    } else if (method == 8) {
        z_stream stream = {0};
        if (inflateInit2(&stream, -MAX_WBITS) != Z_OK) return 0;
        int status = Z_OK, valid = 1;
        while (status != Z_STREAM_END) {
            if (!stream.avail_in && packed) {
                size_t n = packed < sizeof(input) ? packed : sizeof(input);
                if (!read_at(fd, at, input, n)) { valid = 0; break; }
                stream.next_in = input; stream.avail_in = (uInt)n;
                at += n; packed -= n;
            }
            stream.next_out = output; stream.avail_out = sizeof(output);
            status = inflate(&stream, Z_NO_FLUSH);
            size_t n = sizeof(output) - stream.avail_out;
            if ((status != Z_OK && status != Z_STREAM_END) || stream.total_out > unpacked ||
                (!n && !stream.avail_in && !packed && status != Z_STREAM_END)) { valid = 0; break; }
            sha256_update(&hash, output, n);
        }
        valid = valid && status == Z_STREAM_END && stream.total_out == unpacked && !packed && !stream.avail_in;
        inflateEnd(&stream);
        if (!valid) return 0;
    } else return 0;
    sha256_final(&hash, digest);
    return 1;
}

static int dex_name(const char *name) {
    if (strncmp(name, "classes", 7)) return 0;
    const char *p = name + 7;
    while (*p >= '0' && *p <= '9') ++p;
    return !strcmp(p, ".dex");
}

static int contents_match(int fd, uint64_t central, uint64_t end, uint64_t block_start, unsigned count) {
    unsigned char seen[EXPECTED_COUNT] = {0};
    uint64_t at = central;
    for (unsigned i = 0; i < count; ++i) {
        unsigned char header[46];
        if (end - at < 46 || !read_at(fd, at, header, 46) || u32(header) != 0x02014b50) return 0;
        size_t names = u16(header + 28);
        uint64_t size = 46 + names + u16(header + 30) + u16(header + 32);
        if (size > end - at || !names || names >= 1024) return 0;
        char name[1024];
        if (!read_at(fd, at + 46, name, names) || memchr(name, 0, names)) return 0;
        name[names] = 0;
        int index = -1;
        for (unsigned j = 0; j < EXPECTED_COUNT; ++j) {
            if (!strcmp(name, expected_entries[j].name)) { index = (int)j; break; }
        }
        if (index < 0 && dex_name(name)) return 0;
        if (index >= 0) {
            if (seen[index]++ || (u16(header + 8) & 1)) return 0;
            uint32_t packed = u32(header + 20), unpacked = u32(header + 24);
            uint64_t local = u32(header + 42);
            unsigned char entry[30], digest[32], local_name[1024];
            if (local > block_start || block_start - local < 30 || !read_at(fd, local, entry, 30) ||
                u32(entry) != 0x04034b50 || u16(entry + 26) != names ||
                u16(entry + 8) != u16(header + 10) || (u16(entry + 6) & 1) ||
                !read_at(fd, local + 30, local_name, names) || memcmp(local_name, name, names)) return 0;
            uint64_t data = local + 30 + names + u16(entry + 28);
            if (data > block_start || packed > block_start - data ||
                !hash_entry(fd, data, packed, unpacked, u16(header + 10), digest) ||
                memcmp(digest, expected_entries[index].digest, 32)) return 0;
        }
        at += size;
    }
    for (unsigned i = 0; i < EXPECTED_COUNT; ++i) if (seen[i] != 1) return 0;
    return at == end;
}

static int verify_apk(const char *path) {
    int fd = (int)syscall(SYS_openat, AT_FDCWD, path, O_RDONLY | O_CLOEXEC | O_NOFOLLOW, 0);
    if (fd < 0) return GUARD_ARCHIVE;
    struct stat info;
    int result = GUARD_ARCHIVE;
    if (fstat(fd, &info) || info.st_size < 22) goto done;
    size_t tail_size = info.st_size < 65557 ? (size_t)info.st_size : 65557;
    unsigned char *tail = malloc(tail_size);
    if (!tail) goto done;
    uint64_t tail_at = (uint64_t)info.st_size - tail_size;
    if (read_at(fd, tail_at, tail, tail_size)) {
        for (size_t pos = tail_size - 22;; --pos) {
            if (u32(tail + pos) == 0x06054b50 && pos + 22 + u16(tail + pos + 20) == tail_size) {
                uint64_t central = u32(tail + pos + 16), size = u32(tail + pos + 12), block_start;
                if (u16(tail + pos + 4) || u16(tail + pos + 6) ||
                    u16(tail + pos + 8) != u16(tail + pos + 10) || central + size != tail_at + pos) break;
                result = GUARD_SIGNER;
                if (signing_block(fd, central, &block_start)) {
                    result = contents_match(fd, central, central + size, block_start,
                        u16(tail + pos + 10)) ? GUARD_OK : GUARD_CONTENT;
                }
                break;
            }
            if (pos == 0) break;
        }
    }
    free(tail);
done:
    close(fd);
    return result;
}

#ifdef PA_GUARD_TEST
int main(int argc, char **argv) {
    if (argc != 2) return 4;
    int result = verify_apk(argv[1]);
    printf("APK guard result=%d\n", result);
    return result;
}
#else
#include <jni.h>
static int checked;

static void enforce_installed(void) {
    if (checked) return;
    Dl_info info;
    char path[4096];
    if (!dladdr((void *)&enforce_installed, &info) || !info.dli_fname ||
        strlen(info.dli_fname) >= sizeof(path)) goto reject;
    strcpy(path, info.dli_fname);
    char *suffix = strstr(path, ".apk!/");
    if (suffix) suffix[4] = 0;
    else {
        suffix = strstr(path, "/lib/");
        if (!suffix || (size_t)(suffix - path) + sizeof("/base.apk") > sizeof(path)) goto reject;
        strcpy(suffix, "/base.apk");
    }
    if (verify_apk(path) != GUARD_OK) goto reject;
    checked = 1;
    return;
reject:
    syscall(SYS_exit_group, 0);
    _exit(0);
}

__attribute__((constructor)) static void guard_startup(void) { enforce_installed(); }
JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm; (void)reserved;
    enforce_installed();
    return JNI_VERSION_1_6;
}
JNIEXPORT void JNICALL Java_com_paradoxplaza_prisonarchitect_patools_ReleaseSignature_nativeEnforce(
    JNIEnv *env, jobject object) {
    (void)env; (void)object;
    enforce_installed();
}
#endif
