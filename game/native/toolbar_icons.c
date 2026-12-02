/* Collect inline toolbar and callout sprites, then draw their previews. */
#include "sprites.h"
#include "mod_staff.h"
#include <string.h>
#include <strings.h>

typedef struct UiTexture UiTexture;
typedef struct { UiTexture *texture; void *owner; } TextureRef;
typedef struct { float x, y, w, h; } UVs;
typedef struct {
    GameString name;
    uint8_t reserved[88];
    int sprite;
    uint8_t properties[8];
    int toolbar_sprite;
} ObjectTemplate;
typedef struct {
    GameString name;
    int price, max_count, vehicle, entity, entity_count, interface_sprite;
} CalloutTemplate;
typedef struct CalloutIcon {
    UVs tiles;
    struct CalloutIcon *next;
    bool toolbar;
    char name[];
} CalloutIcon;

enum { MODE_OBJECTS = 5, MODE_STAFF = 8, MODE_EMERGENCIES = 13, FIRST_SPECIAL_ACTION = 9999 };

extern SpriteBank *object_preview_state(int *stock_count, UiTexture ***texture_slot);
extern CalloutIcon **callout_icon_slot(void);
extern void create_ui_texture(UiTexture **texture);
extern void build_ui_texture(UiTexture *texture, const int *dimensions);
extern void *make_atlas_drawable(void *, const TextureRef *, const void *, const GameString *,
                                 const void *, const UVs *);
extern void *make_texture_drawable(void *, const TextureRef *, const void *, const UVs *);
extern const ObjectTemplate *get_object_template(int);
extern const CalloutTemplate *get_callout_template(int);
extern bool language_has_phrase(const LanguageTable *, const GameString *);
extern const void *language_lookup(const LanguageTable *, const GameString *);
extern void draw_texture_box(void *, const void *, const void *, const void *, float,
                             const TextureRef *, const void *, int);
extern void draw_sprite_bank_box(void *, const void *, const void *, const void *, float,
                                 const SpriteBank *, const UVs *, const void *, int);

void clear_callout_icons(void) {
    CalloutIcon **slot = callout_icon_slot();
    while (*slot) {
        CalloutIcon *entry = *slot;
        *slot = entry->next;
        delete_object(entry);
    }
    clear_default_staff();
}

void find_squad_icon_name(GameString *target, int id, const GameStringList *interface_names) {
    static const char fallback[] = "Blank";
    const CalloutTemplate *callout = get_callout_template(id);
    int sprite = callout->interface_sprite;
    GameString blank = borrow_string(fallback, sizeof(fallback) - 1);
    zero_bytes(target, sizeof(*target));
    copy_game_string(target, sprite >= 0 && sprite < interface_names->count ? &interface_names->items[sprite] : &blank);
}

/* Names of callouts that came from a mod's materials file. A zero-tile entry
 * marks a callout that has no icon of its own. */
static CalloutIcon *note_mod_callout(const char *name) {
    CalloutIcon **slot = callout_icon_slot();
    for (CalloutIcon *icon = *slot; icon; icon = icon->next) {
        if (!icon->toolbar && !icon->tiles.w && !strcmp(icon->name, name)) return icon;
    }
    size_t size = strlen(name) + 1;
    CalloutIcon *marker = new_object(sizeof(*marker) + size);
    *marker = (CalloutIcon){{0, 0, 0, 0}, *slot, false};
    copy_bytes(marker->name, name, size);
    *slot = marker;
    return marker;
}

static bool is_mod_callout(const GameString *name) {
    const char *text = string_data(name);
    for (CalloutIcon *icon = *callout_icon_slot(); icon; icon = icon->next) {
        if (!icon->toolbar && !icon->tiles.w && !strcmp(icon->name, text)) return true;
    }
    return false;
}

static GameString *read_inline_icon(GameString *target, const GameString *name, const Directory *entry,
                                   void *renderer, const GameString *materials_file, bool toolbar) {
    copy_game_string(target, name);
    const char *icon_name = string_data(name);
    CalloutIcon **slot = callout_icon_slot();
    while (*slot) {
        if ((*slot)->toolbar != toolbar || strcmp((*slot)->name, icon_name)) {
            slot = &(*slot)->next;
            continue;
        }
        CalloutIcon *previous = *slot;
        *slot = previous->next;
        delete_object(previous);
    }
    // Reuse this marker for a valid icon, keeping one record per name and kind.
    CalloutIcon *icon = !toolbar && string_data(materials_file)[0] == '/' ? note_mod_callout(icon_name) : NULL;
    GameString sprite_key = toolbar ? borrow_string("ToolbarSprite", 13) : borrow_string("Sprite", 6);
    const Directory *definition = directory_child(entry, &sprite_key);
    if (!definition) return target;

    const char *file = string_data(materials_file);
    static const char materials_suffix[] = "data/materials.txt";
    size_t file_length = strlen(file);
    if (file_length <= sizeof(materials_suffix) - 1 || file_length >= 1024) return target;
    size_t prefix = file_length - (sizeof(materials_suffix) - 1);
    if (file[prefix - 1] != '/' || strcasecmp(file + prefix, materials_suffix)) return target;

    float coordinates[4];
    const char keys[] = "xywh";
    for (int i = 0; i < 4; ++i) {
        char field[] = {keys[i], '\0'};
        GameString key = borrow_string(field, 1);
        coordinates[i] = directory_number(definition, &key);
        if (!(coordinates[i] >= 0 && coordinates[i] <= 256)) return target;
    }
    if (coordinates[2] == 0 || coordinates[3] == 0) return target;
    int offset[2];
    get_mod_sprite_offset(offset, renderer, materials_file);
    // A missing sheet resolves to (0, 0). The mobile packer only writes below
    // the base atlas, so sampling that offset would show an unrelated sprite.
    if (offset[0] < 0 || offset[1] <= 0) return target;
    uint32_t size[2];
    if (!read_material_sheet(materials_file, size) ||
        (coordinates[0] + coordinates[2]) * 32 > size[0] ||
        (coordinates[1] + coordinates[3]) * 32 > size[1]) return target;
    size_t name_size = strlen(icon_name) + 1;
    if (!icon) {
        icon = new_object(sizeof(*icon) + name_size);
        CalloutIcon **head = callout_icon_slot();
        *icon = (CalloutIcon){{0}, *head, toolbar};
        copy_bytes(icon->name, icon_name, name_size);
        *head = icon;
    }
    icon->tiles = (UVs){coordinates[0] + offset[0], coordinates[1] + offset[1],
                        coordinates[2], coordinates[3]};
    return target;
}

GameString *read_callout_icon(GameString *target, const GameString *name, const Directory *entry,
                             void *renderer, const GameString *materials_file) {
    return read_inline_icon(target, name, entry, renderer, materials_file, false);
}

GameString *read_toolbar_icon(GameString *target, const GameString *name, const Directory *entry,
                             void *renderer, const GameString *materials_file) {
    read_default_staff(name, entry);
    return read_inline_icon(target, name, entry, renderer, materials_file, true);
}

static UVs lookup_inline_icon(const GameString *name, bool toolbar) {
    for (const CalloutIcon *icon = *callout_icon_slot(); icon; icon = icon->next) {
        if (icon->toolbar == toolbar && !strcmp(icon->name, string_data(name))) return icon->tiles;
    }
    return (UVs){0};
}

const void *lookup_callout_label(const LanguageTable *language, const GameString *key) {
    if (language_has_phrase(language, key)) return language_lookup(language, key);
    const char prefix[] = "interfacecallout_";
    const size_t prefix_size = sizeof(prefix) - 1;
    const char *raw = string_data(key);
    size_t length = strlen(raw);
    if (length < prefix_size || length >= 256 || strncmp(raw, prefix, prefix_size)) {
        return language_lookup(language, key);
    }
    char alias[256];
    for (size_t i = 0; i <= length; ++i) {
        char ch = raw[i];
        alias[i] = ch >= 'A' && ch <= 'Z' ? ch + ('a' - 'A') : ch;
    }
    GameString canonical = borrow_string(alias, length);
    if (language_has_phrase(language, &canonical)) return language_lookup(language, &canonical);
    if (length > prefix_size + 5 && !strncmp(alias + prefix_size, "call_", 5)) {
        size_t short_length = length - 5;
        for (size_t i = prefix_size; i <= short_length; ++i) alias[i] = alias[i + 5];
        GameString desktop = borrow_string(alias, short_length);
        if (language_has_phrase(language, &desktop)) return language_lookup(language, &desktop);
    }
    return language_lookup(language, key);
}

/* The tablet build menu draws stock objects from a separate atlas. Use the
 * composite image when the selected sprite was added by mod materials. */
void *make_object_preview(void *drawable, const TextureRef *texture, const void *atlas,
                          const GameString *name, int object_id, int mode,
                          const void *colour, const UVs *uv) {
    int stock_count;
    UiTexture **preview;
    SpriteBank *bank = object_preview_state(&stock_count, &preview);
    if (bank && bank->image && bank->image->texture >= 0 && stock_count > 0) {
        const Sprite *sprite = 0;
        UVs tiles = {0};
        if (mode == MODE_EMERGENCIES && object_id > 0 && object_id < FIRST_SPECIAL_ACTION) {
            const CalloutTemplate *callout = get_callout_template(object_id);
            tiles = lookup_inline_icon(&callout->name, false);
            // A mod callout without its own icon shows the unit it summons.
            if (tiles.w == 0 && is_mod_callout(&callout->name) && callout->entity > 0) {
                const ObjectTemplate *entity = get_object_template(callout->entity);
                if (entity) {
                    int id = entity->toolbar_sprite >= 0 ? entity->toolbar_sprite : entity->sprite;
                    if (id >= 0 && id < bank->count && bank->present[id]) sprite = bank->sprites[id];
                }
            }
        } else if ((mode == MODE_OBJECTS || mode == MODE_STAFF || mode == 2 || mode == 7)
                   && object_id >= 0 && object_id < FIRST_SPECIAL_ACTION) {
            const ObjectTemplate *object = get_object_template(object_id);
            if (object) {
                tiles = lookup_inline_icon(&object->name, true);
                int id = object->toolbar_sprite >= 0 ? object->toolbar_sprite : object->sprite;
                if (tiles.w == 0 && id >= stock_count && id < bank->count && bank->present[id]) {
                    sprite = bank->sprites[id];
                }
            }
        }
        if (tiles.w == 0 && !sprite) {
            const Sprite *named = lookup_sprite(bank, name);
            for (int i = stock_count; named && i < bank->count; ++i) {
                if (bank->present[i] && bank->sprites[i] == named) {
                    sprite = named;
                    break;
                }
            }
        }
        if (sprite) tiles = (UVs){sprite->x, sprite->y, sprite->w, sprite->h};
        const Image *image = bank->image;
        if (tiles.x >= 0 && tiles.y >= 0 && tiles.w * 32 > 1 && tiles.h * 32 > 1
                && (tiles.x + tiles.w) * 32 <= image->width && (tiles.y + tiles.h) * 32 <= image->height) {
            if (!*preview) create_ui_texture(preview);
            int dimensions[] = {image->width, image->height};
            build_ui_texture(*preview, dimensions);
            TextureRef live = {*preview, 0};
            UVs crop = {
                (tiles.x * 32 + 0.5f) / image->width,
                (tiles.y * 32 + 0.5f) / image->height,
                (tiles.w * 32 - 1.0f) / image->width,
                (tiles.h * 32 - 1.0f) / image->height,
            };
            return make_texture_drawable(drawable, &live, colour, &crop);
        }
    }
    return make_atlas_drawable(drawable, texture, atlas, name, colour, uv);
}

void draw_preview(void *canvas, const void *matrix, const float *size, const void *offset, float depth,
                  const TextureRef *texture, const void *colour, int anchor, const UVs *uv) {
    int stock_count;
    UiTexture **preview;
    SpriteBank *bank = object_preview_state(&stock_count, &preview);
    if (bank && *preview && texture->texture == *preview) {
        // Undo the half-texel inset at each edge when computing the sprite's aspect ratio.
        float width = uv->w * bank->image->width + 1.0f;
        float height = uv->h * bank->image->height + 1.0f;
        float scale_x = size[0] / width;
        float scale_y = size[1] / height;
        float scale = scale_x < scale_y ? scale_x : scale_y;
        float fitted[] = {width * scale, height * scale};
        draw_sprite_bank_box(canvas, matrix, fitted, offset, depth, bank, uv, colour, anchor);
    } else {
        draw_texture_box(canvas, matrix, size, offset, depth, texture, colour, anchor);
    }
}
