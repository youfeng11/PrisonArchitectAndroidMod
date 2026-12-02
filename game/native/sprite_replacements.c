/* Register material sprites and apply directional replacement PNGs. */
#include "mod_files.h"
#include "sprite_pixels.h"

#include <dirent.h>
#include <string.h>
#include <strings.h>

extern void read_sprite_definition(Sprite *, Directory *);
extern int add_user_defined_sprite(void *, const GameString *, Directory *, const GameString *);
extern void *game_world_renderer(void);

static void read_frames(const Sprite *sprite, Rect *frames) {
    const float d = 0.70710677f;
    static const float directions[][2] = {
        {0, 1}, {-d, d}, {-1, 0}, {-d, -d}, {0, -1}, {d, -d}, {1, 0}, {d, d}
    };
    for (int i = 0; i < 8; ++i) {
        Rect *frame = &frames[i];
        int orientation, w = sprite->w, h = sprite->h;
        sprite_rect(sprite, directions[i], &orientation, &frame->x, &frame->y,
                    &frame->w, &frame->h, &w, &h);
    }
}

static bool frame_fits(const Rect *frame, int columns, int rows) {
    return frame->x >= 0 && frame->y >= 0 && frame->w > 0 && frame->h > 0 &&
        frame->x < columns && frame->y < rows &&
        frame->w <= columns - frame->x && frame->h <= rows - frame->y;
}

int register_material_sprite(void *library, const GameString *file, Directory *entry, const GameString *name) {
    const char *path = string_data(file);
    if (path[0] == '/') {
        void *renderer = game_world_renderer();
        int offset[2];
        get_mod_sprite_offset(offset, renderer, file);
        uint32_t size[2];
        if (offset[0] < 0 || offset[1] <= 0 || !read_material_sheet(file, size)) {
            // The original parser uses the same sprite for omitted definitions.
            debug_log("PATools skipped sprite without a packed atlas: %s in %s\n", string_data(name), path);
            return 457; // Nothing in the pinned v49 Objects sprite bank.
        }
        Sprite sprite;
        zero_bytes(&sprite, sizeof(sprite));
        read_sprite_definition(&sprite, entry);
        if (sprite.name.short_size & 1) delete_object((void *)sprite.name.long_string.data);
        // Keep the stock rotation arithmetic bounded before asking for each frame.
        if ((unsigned)sprite.x > 256 || (unsigned)sprite.y > 256 ||
            (unsigned)sprite.w > 256 || (unsigned)sprite.h > 256 || (unsigned)sprite.rotation > 256) {
            goto invalid_frame;
        }
        Rect frames[8];
        read_frames(&sprite, frames);
        for (unsigned i = 0; i < 8; ++i) {
            if (!frame_fits(&frames[i], size[0] / 32, size[1] / 32)) goto invalid_frame;
        }
    }
    return add_user_defined_sprite(library, file, entry, name);
invalid_frame:
    debug_log("PATools skipped sprite outside its atlas: %s in %s\n", string_data(name), path);
    return 457;
}

static void copy_frame(Bitmap *atlas, const Bitmap *png, const Rect *frame, int left, int top, int row) {
    int src_x = (frame->x - left) * 32;
    int src_y = (frame->y - top + row) * 32;
    int width = frame->w * 32;
    int height = frame->h * 32;
    uint16_t *dst = atlas->packed +
        (atlas->height - (frame->y + frame->h) * 32) * atlas->width + frame->x * 32;
    for (int y = 0; y < height; ++y, dst += atlas->width) {
        const uint32_t *src = png->rows[png->height - src_y - height + y] + src_x;
        for (int x = 0; x < width; ++x) {
            dst[x] = rgba4444(src[x], src_x + x, src_y + height - 1 - y);
        }
    }
}

/* The death renderer uses the fourth tile of square rotation-1 bodies.
 * It is absent from the directional bank. Record the stock duplicate only
 * when the tile is unclaimed and its silhouette matches the front frame. */
static uint8_t *find_fallen_frames(const SpriteBank *bank) {
    Bitmap *atlas = bank->image->bitmap;
    int columns = atlas->width / 32, rows = atlas->height / 32;
    if (bank->count <= 0 || columns <= 0 || rows <= 0 || columns > 256 || rows > 256) return 0;
    uint8_t *fallen = new_array(bank->count);
    uint8_t *reserved = new_array(columns * rows);
    zero_bytes(fallen, bank->count);
    zero_bytes(reserved, columns * rows);
    for (int i = 0; i < bank->count; ++i) {
        if (!bank->present[i] || !bank->sprites[i]) continue;
        Rect frames[8];
        read_frames(bank->sprites[i], frames);
        for (int n = 0; n < 8; ++n) {
            const Rect *frame = &frames[n];
            if (!frame_fits(frame, columns, rows)) continue;
            for (int y = frame->y; y < frame->y + frame->h; ++y) {
                for (int x = frame->x; x < frame->x + frame->w; ++x) reserved[y * columns + x] = 1;
            }
        }
    }
    for (int i = 0; i < bank->count; ++i) {
        if (!bank->present[i] || !bank->sprites[i]) continue;
        const Sprite *sprite = bank->sprites[i];
        if (sprite->rotation != 1 || sprite->w != sprite->h || sprite->w <= 0 || sprite->w > columns / 4) continue;
        Rect front = {sprite->x, sprite->y, sprite->w, sprite->h};
        Rect death = {sprite->x + sprite->w * 3, sprite->y, sprite->w, sprite->h};
        if (!frame_fits(&front, columns, rows) || !frame_fits(&death, columns, rows)) continue;
        bool free = true;
        for (int y = death.y; y < death.y + death.h; ++y) {
            for (int x = death.x; x < death.x + death.w; ++x) free &= !reserved[y * columns + x];
        }
        if (!free) continue;
        int visible = 0, mismatch = 0;
        const uint16_t *line = atlas->packed +
            (atlas->height - (front.y + front.h) * 32) * atlas->width + front.x * 32;
        for (int y = 0; y < front.h * 32; ++y, line += atlas->width) {
            for (int x = 0; x < front.w * 32; ++x) {
                uint16_t a = line[x], b = line[x + sprite->w * 96];
                if (!(a & 15) && !(b & 15)) continue;
                ++visible;
                int r = (a >> 12) - (b >> 12), g = ((a >> 8) & 15) - ((b >> 8) & 15);
                int blue = ((a >> 4) & 15) - ((b >> 4) & 15);
                mismatch += !(a & 15) || !(b & 15) || r * r + g * g + blue * blue > 12;
            }
        }
        fallen[i] = visible > 0 && mismatch * 8 <= visible;
    }
    delete_array(reserved);
    return fallen;
}

static bool has_fallen_frame(const SpriteBank *bank, const Sprite *sprite, const uint8_t *fallen) {
    if (!fallen) return false;
    for (int i = 0; i < bank->count; ++i) {
        if (bank->present[i] && bank->sprites[i] == sprite) return fallen[i];
    }
    return false;
}

static bool replace_row(Bitmap *atlas, const Bitmap *png, const Sprite *sprite, int row, bool fallen) {
    Rect frames[9];
    int count = 8;
    read_frames(sprite, frames);
    if (fallen && png->width / 32 >= sprite->w * 4) {
        frames[count++] = (Rect){sprite->x + sprite->w * 3, sprite->y, sprite->w, sprite->h};
    }
    int left = atlas->width / 32, top = atlas->height / 32;
    int right = 0, bottom = 0;
    for (int i = 0; i < count; ++i) {
        const Rect *frame = &frames[i];
        if (!frame_fits(frame, atlas->width / 32, atlas->height / 32)) return false;
        int x = frame->x, y = frame->y, r = x + frame->w, b = y + frame->h;
        if (x < left) left = x;
        if (y < top) top = y;
        if (r > right) right = r;
        if (b > bottom) bottom = b;
    }
    if ((right - left) * 32 > png->width || (bottom - top + row) * 32 > png->height) return false;
    for (int i = 0; i < count; ++i) {
        int earlier = 0;
        while (earlier < i && memcmp(&frames[i], &frames[earlier], sizeof(Rect))) ++earlier;
        if (earlier == i) copy_frame(atlas, png, &frames[i], left, top, row);
    }
    return true;
}

/* The desktop can group stacked variants in one PNG. Match every extra row
 * to a corresponding numbered sprite with the same geometry in the bank. */
static void replace_variants(SpriteBank *bank, const Bitmap *png, const Sprite *first,
                             char *name, unsigned length, const uint8_t *fallen) {
    if (first->h <= 0 || first->h > png->height / 64 || length > 252 ||
        (length && name[length - 1] >= '0' && name[length - 1] <= '9')) return;
    for (int variant = 2; variant <= 99 && variant * first->h <= png->height / 32; ++variant) {
        unsigned end = length;
        if (variant >= 10) name[end++] = '0' + variant / 10;
        name[end++] = '0' + variant % 10;
        name[end] = 0;
        GameString key = borrow_string(name, end);
        const Sprite *next = lookup_sprite(bank, &key);
        if (!next || next->rotation != first->rotation || next->w != first->w ||
            next->h != first->h || next->x != first->x || next->y != first->y + (variant - 1) * first->h ||
            !replace_row(bank->image->bitmap, png, next, (variant - 1) * first->h,
                         has_fallen_frame(bank, next, fallen))) break;
    }
    name[length] = 0;
}

static bool replace_sprite(SpriteBank *bank, void *filesystem, char *path, unsigned end, char *name,
                           unsigned name_length, const uint8_t *fallen) {
    name[name_length] = 0;
    GameString key = borrow_string(name, name_length);
    const Sprite *sprite = lookup_sprite(bank, &key);
    if (!sprite) return false;
    GameString path_string = borrow_string(path, end);
    Bitmap png;
    if (!read_png(&png, get_binary_reader(filesystem, &path_string, false))) return false;
    bool changed = false;
    if (png.rows && png.width > 0 && png.height > 0 && png.width % 32 == 0 && png.height % 32 == 0) {
        Bitmap *atlas = bank->image->bitmap;
        changed = replace_row(atlas, &png, sprite, 0, has_fallen_frame(bank, sprite, fallen));
        if (changed) {
            replace_variants(bank, &png, sprite, name, name_length, fallen);
            debug_log("Loaded mod sprite replacement %s", name);
        }
    }
    bitmap_destroy(&png);
    return changed;
}

static bool apply_replacement_files(SpriteBank *bank, void *filesystem, DIR *folder, char *path,
                                    unsigned end, const uint8_t *fallen, bool numbered) {
    static const char prefix[] = "default_";
    const unsigned offset = sizeof(prefix) - 1;
    char name[256];
    bool changed = false;
    const struct dirent *entry;
    while ((entry = readdir(folder))) {
        const char *file = entry->d_name;
        unsigned length = strlen(file);
        if (length <= offset + 4 || length >= sizeof(name) || strncasecmp(file, prefix, offset) ||
            strcasecmp(file + length - 4, ".png")) continue;
        char last = file[length - 5];
        if ((last >= '0' && last <= '9') != numbered) continue;
        unsigned name_length = length - offset - 4;
        copy_bytes(name, file + offset, name_length);
        if (strncmp(file, prefix, offset) || strcmp(file + length - 4, ".png")) {
            copy_bytes(path + end, prefix, offset);
            copy_bytes(path + end + offset, name, name_length);
            copy_bytes(path + end + length - 4, ".png", 5);
            if (!resolve_mod_path(path, end) || strcmp(path + end, file)) continue;
        }
        copy_bytes(path + end, file, length + 1);
        changed |= replace_sprite(bank, filesystem, path, end + length, name, name_length, fallen);
    }
    closedir(folder);
    path[end] = '\0';
    return changed;
}

void apply_mod_sprite_replacements(SpriteBank *bank, const ModList *list, void *filesystem) {
    static const char directory[] = "data/sprite_replacement/default/";
    Image *image = bank->image;
    if (!list || !list->count || !image || !image->bitmap ||
        image->bitmap->format != 0x8033 || !image->bitmap->packed) return;
    bool changed = false;
    uint8_t *fallen = 0;
    for (int i = 0; i < list->count; ++i) {
        char path[1024];
        const char *root = string_data(&list->mods[i].path);
        unsigned end = strlen(root);
        if (!end || end + sizeof(directory) + 256 >= sizeof(path)) continue;
        copy_bytes(path, root, end);
        if (path[end - 1] != '/') path[end++] = '/';
        unsigned root_length = end;
        copy_bytes(path + end, directory, sizeof(directory));
        end += sizeof(directory) - 1;
        DIR *folder = opendir(path);
        if (!folder && resolve_mod_path(path, root_length)) folder = opendir(path);
        if (!folder) continue;
        if (!fallen) fallen = find_fallen_frames(bank);
        changed |= apply_replacement_files(bank, filesystem, folder, path, end, fallen, false);
        // Explicit numbered files override the same row in a stacked PNG.
        folder = opendir(path);
        if (folder) changed |= apply_replacement_files(bank, filesystem, folder, path, end, fallen, true);
    }
    if (fallen) delete_array(fallen);
    if (changed && image->texture >= 0) {
        upload_bitmap(image->bitmap, image->mipmaps, image->texture, image->linear_filter);
    }
}
