/* Load translations and fonts, and register the tablet language picker. */
#include "engine.h"

#include <string.h>

typedef struct { GameString device, game; } LocalePair;
typedef struct { LocalePair *begin, *end, *capacity; } LocaleVector;
typedef struct { GameString *begin, *end, *capacity; } LabelVector;

extern void set_supported_locales(void *);
extern void append_locale_pair(LocaleVector *, LocalePair *);
extern void append_language_label(LabelVector *, const GameString *);
extern int register_static_destructor(void (*)(void *), void *, void *);
extern bool *language_overlay_slot(void);
extern bool load_bitmap_font(void *, const GameString *, int, float);
extern void load_language_table(LanguageTable *, const GameString *, bool);

static bool load_layer_font(void *font_set, ModList *layer, const GameString *path) {
    GameStringList files = {0};
    get_mod_file_paths(layer, path, &files, false);
    bool loaded = files.count > 0 && load_bitmap_font(font_set, &files.items[0], 0, 0.0f);
    destroy_file_paths(&files);
    return loaded;
}

bool load_mod_fonts(void *font_set, const GameString *fnt, const GameString *bmp) {
    const ModList *mods = active_mod_system();
    if (!mods) return false;
    for (int i = mods->count; i > 0; --i) {
        ModList layer = {&mods->mods[i - 1], 1, 1};
        if (load_layer_font(font_set, &layer, fnt) || load_layer_font(font_set, &layer, bmp)) {
            return true;
        }
    }
    return false;
}

void set_supported_locales_with_chinese(void *app) {
    static const char device[] = "zh";
    static const char game[] = "simplifiedchinese";
    set_supported_locales(app);
    LocaleVector *locales = (void *)((char *)app + 0x820);
    LocalePair entry = {0};
    assign_game_string(&entry.device, device, sizeof(device) - 1);
    assign_game_string(&entry.game, game, sizeof(game) - 1);
    append_locale_pair(locales, &entry);
    // The original final locale is a device alias for Brazilian Portuguese.
    // Keep picker indices aligned and leave the alias available to Auto.
    LocalePair *alias = locales->end - 2;
    entry = *alias;
    *alias = locales->end[-1];
    locales->end[-1] = entry;
}

int register_language_labels(void (*destroy)(void *), LabelVector *labels, void *dso) {
    static const char chinese[] = "简体中文";
    const GameString label = borrow_string(chinese, sizeof(chinese) - 1);
    append_language_label(labels, &label);
    return register_static_destructor(destroy, labels, dso);
}

void apply_mod_languages(LanguageTable *table, const GameString *locale) {
    const ModList *mods = active_mod_system();
    if (!table || !mods || !mods->count) return;
    static const char prefix[] = "data/language/";
    // Load desktop phrases first so the mod's shared and tablet text can override them.
    static const char filenames[][18] = {"d11.txt", "base-language.txt", "fullgame.txt", "tablets.txt"};
    const char *language = string_data(locale);
    size_t length = strlen(language);
    bool translated = length && length < 64 && strcmp(language, "english");
    for (int i = 0; i < mods->count; ++i) {
        ModList layer = {&mods->mods[i], 1, 1};
        for (unsigned level = 0; level <= (unsigned)translated; ++level) {
            for (unsigned j = 0; j < sizeof(filenames) / sizeof(*filenames); ++j) {
                char path[112];
                size_t offset = sizeof(prefix) - 1;
                copy_bytes(path, prefix, offset);
                if (level) {
                    copy_bytes(path + offset, language, length);
                    offset += length;
                    path[offset++] = '/';
                }
                size_t size = strlen(filenames[j]);
                copy_bytes(path + offset, filenames[j], size + 1);
                GameString relative = borrow_string(path, offset + size);
                GameStringList files = {0};
                get_mod_file_paths(&layer, &relative, &files, false);
                if (files.count) {
                    bool *overlay = language_overlay_slot();
                    *overlay = true;
                    load_language_table(table, files.items, false);
                    *overlay = false;
                }
                destroy_file_paths(&files);
            }
        }
    }
}
