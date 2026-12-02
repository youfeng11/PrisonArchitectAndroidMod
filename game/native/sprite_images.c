/* Read mod bitmaps and convert source pixels to the v49 atlas format. */
#include "mod_files.h"
#include "sprite_pixels.h"

#include <string.h>
#include <strings.h>

bool read_material_sheet(const GameString *materials, uint32_t dimensions[2]) {
    static const char suffix[] = "data/materials.txt";
    static const char sheet[] = "data/sprites.png";
    const char *file = string_data(materials);
    char path[1024];
    size_t length = strlen(file);
    if (length <= sizeof(suffix) - 1 || length >= sizeof(path)) return false;
    size_t prefix = length - (sizeof(suffix) - 1);
    if (file[prefix - 1] != '/' || strcasecmp(file + prefix, suffix)) return false;
    copy_bytes(path, file, prefix);
    copy_bytes(path + prefix, sheet, sizeof(sheet));
    GameString candidate = borrow_string(path, prefix + sizeof(sheet) - 1);
    if (!disk_file_exists(&candidate)) {
        if (!resolve_mod_path(path, prefix)) return false;
        candidate = borrow_string(path, strlen(path));
    }
    return png_dimensions(&candidate, 1, dimensions);
}

/* Called by the native sprite packer's Blit shim. Coordinates are relative to
 * the PNG so atlas placement and rebuilding do not change the dither pattern. */
void copy_mod_sprite_pixels(uint16_t *destination, const Bitmap *png, int stride) {
    for (int row = 0; row < png->height; ++row, destination += stride) {
        const uint32_t *source = png->rows[row];
        for (int x = 0; x < png->width; ++x) {
            destination[x] = rgba4444(source[x], x, png->height - 1 - row);
        }
    }
}

bool read_bitmap(Bitmap *image, BinaryReader *reader, const char *format) {
    if (!reader) return false;
    GameString extension = {.short_size = 6};
    copy_bytes((char *)&extension + 1, format, 4);
    decode_bitmap(image, reader, &extension);
    reader->vtable[1](reader);
    return true;
}

bool read_png(Bitmap *image, BinaryReader *reader) {
    return read_bitmap(image, reader, "png");
}
