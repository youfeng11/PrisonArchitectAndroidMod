/* Pack mod sheets and update the world and interface atlases. */
#include "mod_files.h"
#include "sprite_pixels.h"

#include <string.h>
#include <strings.h>

extern void construct_sprite_bank(SpriteBank *);
extern void destroy_sprite_bank(SpriteBank *);
extern void load_sprite_bank_path(SpriteBank *, const GameString *);
extern Image **menu_title_image_slot(void);
extern bool make_image_texture(Image *, bool, bool, bool, bool);
extern void gl_get_integer(unsigned, int *);
extern void gl_bind_texture(unsigned, unsigned);
extern void gl_generate_mipmap(unsigned);

static const char ui_atlas_path[] = "data/tablet/TextureAtlasses/TextureAtlasses.ui.csimage";
static const char ui_bank_path[] = "data/tablet/TextureAtlasses/TextureAtlasses.ui.spritebank";

static bool fit_icon(const Bitmap *png, const Rect *source, const Rect *frame, uint16_t *pixels, int stride);

static void apply_complaint_icons(Bitmap *atlas, Image *uploaded_ui, bool ui) {
    enum { columns = 21 };
    ModList *mods = active_mod_system();
    if (!mods || !mods->count) return;
    const int width = uploaded_ui ? uploaded_ui->width : atlas->width;
    const int height = uploaded_ui ? uploaded_ui->height : atlas->height;
    if (width <= 0 || height <= 0 || height > 4096 || (!ui && width != columns * height)) return;
    uint16_t *upload = NULL;
    int previous = 0;
    void *filesystem = game_filesystem();
    GameString png_path = borrow_string("data/complaints.png", sizeof("data/complaints.png") - 1);
    GameString bank_path = borrow_string("data/complaints.spritebank", sizeof("data/complaints.spritebank") - 1);
    GameString target_path = ui ? borrow_string(ui_bank_path, sizeof(ui_bank_path) - 1) : bank_path;
    // Native SpriteBank includes members beyond the renderer fields exposed here.
    union { SpriteBank bank; uint32_t words[23]; } stock, source;
    bool stock_loaded = false;
    for (int i = 0; i < mods->count; ++i) {
        ModList layer = {&mods->mods[i], 1, 1};
        GameStringList files = {0};
        get_mod_file_paths(&layer, &bank_path, &files, false);
        if (files.count || !ui) {
            Bitmap png;
            if (read_png(&png, open_mod_binary(filesystem, &layer, &png_path, 1))) {
                int cell = png.width > 0 ? (unsigned)png.width / columns : 0;
                if (png.rows && cell > 0 && cell * columns == png.width && png.height <= 4096 &&
                    cell <= png.height) {
                    if (!stock_loaded) {
                        construct_sprite_bank(&stock.bank);
                        load_sprite_bank_path(&stock.bank, &target_path);
                        stock_loaded = true;
                    }
                    if (files.count) {
                        construct_sprite_bank(&source.bank);
                        load_sprite_bank_path(&source.bank, files.items);
                    }
                    bool changed = false;
                    for (int j = 0; j < stock.bank.count; ++j) {
                        if (!stock.bank.present[j]) continue;
                        const Sprite *target = stock.bank.sprites[j];
                        if (!target) continue;
                        const GameString *name = &target->name;
                        GameString alias;
                        if (ui) {
                            const char *key = string_data(name);
                            if (strncmp(key, "IconNeeds", 9) || !key[9]) continue;
                            key += 9;
                            if (!strcmp(key, "Cloathing")) key = "Clothing";
                            if (!strcmp(key, "Enviroment")) key = "Environment";
                            alias = borrow_string(key, strlen(key));
                            name = &alias;
                        }
                        const Sprite *icon = files.count ? lookup_sprite(&source.bank, name) : target;
                        if (!icon || icon->w != 1 || icon->h != 1 || icon->x < 0 || icon->x >= columns ||
                            icon->y < 0 || icon->y >= png.height || (icon->y + 1) * cell > png.height) continue;
                        Rect frame = {target->x, target->y, target->w, target->h};
                        if (!ui) {
                            if (frame.x < 0 || frame.x >= columns || frame.y != 0 || frame.w != 1 || frame.h != 1) continue;
                            frame = (Rect){frame.x * height, 0, height, height};
                        }
                        if (frame.w <= 0 || frame.h <= 0 || frame.x < 0 || frame.y < 0 ||
                            frame.w > width - frame.x || frame.h > height - frame.y) continue;
                        // Spritebank rows start at the top, decoded bitmap rows at the bottom.
                        Rect crop = {icon->x * cell, png.height - (icon->y + 1) * cell, cell, cell};
                        int bottom = height - frame.y - frame.h;
                        if (uploaded_ui) {
                            if (frame.w > 128 || frame.h > 128) continue;
                            int stride = (frame.w + 1) & ~1;
                            if (!upload) {
                                upload = new_array(128 * 128 * sizeof(*upload));
                                gl_get_integer(0x8069, &previous);
                                gl_bind_texture(0x0de1, uploaded_ui->texture);
                            }
                            if (!fit_icon(&png, &crop, &frame, upload, stride)) continue;
                            upload_texture_region(0x0de1, 0, frame.x, bottom, frame.w, frame.h, 0x1908, 0x8033, upload);
                        } else if (ui) {
                            if (!fit_icon(&png, &crop, &frame, atlas->packed + bottom * width + frame.x, width)) continue;
                        } else {
                            unsigned tile = height;
                            for (unsigned y = 0; y < tile; ++y) {
                                uint16_t *dest = atlas->packed + y * width + frame.x;
                                const uint32_t *row = png.rows[crop.y + y * cell / tile] + crop.x;
                                for (unsigned x = 0; x < tile; ++x) {
                                    dest[x] = rgba4444(row[x * cell / tile], x, tile - 1 - y);
                                }
                            }
                        }
                        changed = true;
                    }
                    if (changed) debug_log(ui ? "PATools needs panel icons: %s\n" : "PATools complaint icons: %s\n",
                                           files.count ? string_data(files.items) : string_data(&png_path));
                    if (files.count) destroy_sprite_bank(&source.bank);
                }
                bitmap_destroy(&png);
            }
        }
        destroy_file_paths(&files);
    }
    if (stock_loaded) destroy_sprite_bank(&stock.bank);
    if (upload) {
        if (uploaded_ui->mipmaps) gl_generate_mipmap(0x0de1);
        gl_bind_texture(0x0de1, previous);
        delete_array(upload);
    }
}

static const Rect main_title = {1, 457, 615, 254};
static const Rect new_game_title = {923, 1051, 507, 323};
static void apply_mod_sheet(Bitmap *atlas, void *filesystem, const char *name, const char *format,
                            int x, int y, int size);
static bool fit_icon(const Bitmap *png, const Rect *source, const Rect *frame, uint16_t *pixels, int stride) {
    if (png->rows && source->w > 0 && source->h > 0) {
        int left = source->x + source->w, bottom = source->y + source->h, right = 0, top = 0;
        for (int y = source->y; y < source->y + source->h; ++y) {
            for (int x = source->x; x < source->x + source->w; ++x) {
                if (!visible_rgba(png->rows[y][x])) continue;
                if (x < left) left = x;
                if (x + 1 > right) right = x + 1;
                if (y < bottom) bottom = y;
                top = y + 1;
            }
        }
        if (right > left && top > bottom) {
            int source_w = right - left, source_h = top - bottom;
            float scale_x = (float)frame->w / source_w, scale_y = (float)frame->h / source_h;
            float scale = scale_x < scale_y ? scale_x : scale_y;
            int w = (int)(source_w * scale + 0.5f), h = (int)(source_h * scale + 0.5f);
            if (w < 1) w = 1;
            if (h < 1) h = 1;
            int inset_x = (frame->w - w) / 2;
            int inset_y = (frame->h - h) / 2;
            for (int y = 0; y < frame->h; ++y) {
                uint16_t *dst = pixels + y * stride;
                zero_bytes(dst, frame->w * sizeof(*dst));
                int row = y - inset_y;
                if (row < 0 || row >= h) continue;
                const uint32_t *src = png->rows[bottom + (unsigned)row * source_h / h] + left;
                for (int x = 0; x < w; ++x) {
                    dst[inset_x + x] = rgba4444(src[(unsigned)x * source_w / w], x, h - 1 - row);
                }
            }
            return true;
        }
    }
    return false;
}

static bool render_menu_title(const Rect *frame, uint16_t *pixels, int stride) {
    ModList *mods = active_mod_system();
    if (!mods || !mods->count) return false;
    GameString logo = borrow_string("data/PAlogo.png", sizeof("data/PAlogo.png") - 1);
    Bitmap png;
    if (!read_png(&png, open_mod_binary(game_filesystem(), mods, &logo, 1))) return false;
    Rect source = {0, 0, png.width, png.height};
    bool drawn = fit_icon(&png, &source, frame, pixels, stride);
    bitmap_destroy(&png);
    return drawn;
}

void decode_mod_atlas(Bitmap *atlas, BinaryReader *reader, const GameString *extension, const GameString *path) {
    decode_bitmap(atlas, reader, extension);
    if (atlas->format != 0x8033 || !atlas->packed) return;
    const char *name = string_data(path);
    if (!strcmp(name, "data/complaints.csimage")) {
        apply_complaint_icons(atlas, NULL, false);
        return;
    }
    if (!strcmp(name, "data/tileset.csimage") || !strcmp(name, "tileset.csimage")) {
        if (atlas->width == 2048 && atlas->height == 2048) {
            apply_mod_sheet(atlas, game_filesystem(), "data/tileset.png", "png", 0, 0, 2048);
        }
        return;
    }
    if (!strcmp(name, "effects.csimage") || !strcmp(name, "data/effects.csimage")) {
        if (atlas->width == 512 && atlas->height == 512) {
            apply_mod_sheet(atlas, game_filesystem(), "data/effects.bmp", "bmp", 0, 0, 512);
        }
        return;
    }
    bool main = !strcmp(name, ui_atlas_path);
    if (main) apply_complaint_icons(atlas, NULL, true);
    const Rect *frame = main ? &main_title :
        !strcmp(name, "data/tablet/TextureAtlasses/TextureAtlasses.pausemenu.csimage") ? &new_game_title : NULL;
    if (frame && frame->x + frame->w <= atlas->width && frame->y + frame->h <= atlas->height &&
        render_menu_title(frame, atlas->packed + (atlas->height - frame->y - frame->h) * atlas->width + frame->x,
                          atlas->width)) {
        debug_log("PATools menu title: %s\n", name);
    }
}

bool track_menu_title(Image *image, bool mipmaps, bool pink, bool keep, bool linear) {
    bool ready = make_image_texture(image, mipmaps, pink, keep, linear);
    if (ready && !active_mod_system() && !strcmp(string_data(&image->path), ui_atlas_path)) {
        *menu_title_image_slot() = image;
    }
    return ready;
}

void refresh_menu_title(void) {
    Image **slot = menu_title_image_slot();
    Image *image = *slot;
    *slot = NULL;
    const Rect *frame = &main_title;
    if (!image || image->texture < 0 || frame->x + frame->w > image->width || frame->y + frame->h > image->height) return;
    apply_complaint_icons(NULL, image, true);
    // An even row stride keeps the stock GL unpack alignment.
    int stride = (frame->w + 1) & ~1;
    uint16_t *pixels = new_array(stride * frame->h * sizeof(*pixels));
    if (render_menu_title(frame, pixels, stride)) {
        int previous;
        gl_get_integer(0x8069, &previous);
        gl_bind_texture(0x0de1, image->texture);
        upload_texture_region(0x0de1, 0, frame->x, image->height - frame->y - frame->h,
                              frame->w, frame->h, 0x1908, 0x8033, pixels);
        if (image->mipmaps) gl_generate_mipmap(0x0de1);
        gl_bind_texture(0x0de1, previous);
        debug_log("PATools menu title: %s\n", ui_atlas_path);
    }
    delete_array(pixels);
}


static void apply_mod_sheet(Bitmap *atlas, void *filesystem, const char *name, const char *format,
                            int x, int y, int size) {
    ModList *mods = active_mod_system();
    if (!mods || !mods->count) return;
    GameString path = borrow_string(name, strlen(name));
    GameStringList files = {0};
    get_mod_file_paths(mods, &path, &files, false);
    Bitmap baseline;
    if (files.count && read_bitmap(&baseline, get_binary_reader(filesystem, &path, false), format)) {
        if (baseline.rows && baseline.width == size && baseline.height == size) {
            for (int i = 0; i < files.count; ++i) {
                Bitmap sheet;
                const GameString *file = &files.items[i];
                if (!read_bitmap(&sheet, get_binary_reader(filesystem, file, false), format)) continue;
                if (sheet.rows && sheet.width == size && sheet.height == size) {
                    uint16_t *destination = atlas->packed + x + (atlas->height - y - size) * atlas->width;
                    for (int row = 0; row < size; ++row, destination += atlas->width) {
                        const uint32_t *original = baseline.rows[row];
                        const uint32_t *replacement = sheet.rows[row];
                        for (int column = 0; column < size; ++column) {
                            uint32_t old = original[column], pixel = replacement[column];
                            if (old != pixel && (old | pixel) >> 24) {
                                destination[column] = rgba4444(pixel, column, size - 1 - row);
                            }
                        }
                    }
                    debug_log("PATools atlas sheet: %s\n", string_data(file));
                } else {
                    debug_log("PATools atlas sheet has incompatible dimensions: %s\n", string_data(file));
                }
                bitmap_destroy(&sheet);
            }
        }
        bitmap_destroy(&baseline);
    }
    destroy_file_paths(&files);
}

void apply_mod_composite_sheets(Bitmap *atlas, void *filesystem) {
    enum { sheet_size = 2048 };
    static const struct {
        char path[32];
        int x, y;
    } sheets[] = {
        {"data/objects.png", 0, 0},
        {"data/people.png", 0, sheet_size},
        {"data/special-entities.png", sheet_size, 0}
    };
    if (!atlas->packed || atlas->width != 4096 || atlas->height < 4096) return;
    for (unsigned n = 0; n < sizeof(sheets) / sizeof(*sheets); ++n) {
        apply_mod_sheet(atlas, filesystem, sheets[n].path, "png", sheets[n].x, sheets[n].y, sheet_size);
    }
}
