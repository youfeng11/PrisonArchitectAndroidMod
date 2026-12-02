/* Resolve mod files and the active selection using the engine's load order. */
#include "mod_files.h"

#include <dirent.h>
#include <stdio.h>
#include <string.h>
#include <strings.h>

/* The manager stores selections separately from the game's preferences.
 * The game may save those preferences while it is still using the old mods. */
void split_mod_preferences(const GameString *preferences, char separator, void *names) {
    const char filename[] = "patools-active-mods.txt";
    GameString path = {0};
    get_app_save_folder(&path);
    append_game_string(&path, filename, sizeof(filename) - 1);
    FILE *file = fopen(string_data(&path), "rb");
    if (path.short_size & 1) delete_object((void *)path.long_string.data);
    if (file) {
        char selection[4097];
        size_t size = fread(selection, 1, sizeof(selection), file);
        fclose(file);
        if (size < sizeof(selection)) {
            selection[size] = '\0';
            // A leading newline marks a line-separated list. Older lists use commas.
            if (selection[0] == '\n') {
                GameStringList *list = names;
                char *start = selection + 1;
                for (char *end = start; end <= selection + size; ++end) {
                    if (*end != '\n' && *end != '\0') continue;
                    if (end != start) {
                        GameString entry = {0};
                        assign_game_string(&entry, start, (unsigned)(end - start));
                        fast_list_insert(list, &entry, list->count);
                        if (entry.short_size & 1) delete_object((void *)entry.long_string.data);
                    }
                    if (!*end) break;
                    start = end + 1;
                }
            } else {
                GameString active = borrow_string(selection, size);
                split_game_string(&active, separator, names);
            }
            return;
        }
    }
    split_game_string(preferences, separator, names);
}

/* Keep the mod root as published by the engine. Prefer exact matches at each
 * level, and require a unique case-insensitive match when the spelling differs. */
bool resolve_mod_path(char *resolved, size_t root_length) {
    for (char *segment = resolved + root_length; *segment;) {
        char *end = segment;
        while (*end && *end != '/') ++end;
        size_t length = end - segment;
        if (!length || (length == 1 && segment[0] == '.') ||
            (length == 2 && segment[0] == '.' && segment[1] == '.')) return false;
        char *separator = segment - 1;
        *separator = '\0';
        DIR *directory = opendir(resolved);
        *separator = '/';
        if (!directory) return false;

        char boundary = *end;
        *end = '\0';
        bool matched = false;
        bool ambiguous = false;
        bool exact = false;
        char alternative[256];
        struct dirent *entry;
        while ((entry = readdir(directory))) {
            if (!strcmp(entry->d_name, segment)) {
                exact = true;
                break;
            }
            if (length >= sizeof(alternative) || strcasecmp(entry->d_name, segment)) continue;
            if (matched) {
                ambiguous = true;
            } else {
                copy_bytes(alternative, entry->d_name, length);
                matched = true;
            }
        }
        closedir(directory);
        if (!exact && (!matched || ambiguous)) return false;
        *end = boundary;
        if (!exact) copy_bytes(segment, alternative, length);
        segment = boundary ? end + 1 : end;
    }
    return true;
}

void join_mod_file_path(GameString *result, const GameString *root, const GameString *relative) {
    concat_game_string(result, root, relative);
    const char *path = string_data(result);
    const char *asset = string_data(relative);
    size_t root_length = strlen(string_data(root));
    size_t length = strlen(path);
    char resolved[1024];
    if (strncmp(asset, "data/", 5) || !root_length || root_length >= length ||
        path[root_length - 1] != '/' || length >= sizeof(resolved) || disk_file_exists(result)) return;
    copy_bytes(resolved, path, length + 1);
    if (resolve_mod_path(resolved, root_length)) assign_game_string(result, resolved, length);
}

bool png_dimensions(const GameString *path, uint32_t minimum, uint32_t dimensions[2]) {
    static const unsigned char signature[] = {137, 'P', 'N', 'G', 13, 10, 26, 10,
                                               0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    unsigned char header[24];
    FILE *file = fopen(string_data(path), "rb");
    if (!file) return false;
    size_t size = fread(header, 1, sizeof(header), file);
    fclose(file);
    if (size != sizeof(header) || memcmp(header, signature, sizeof(signature))) return false;
    for (size_t offset = 16; offset < sizeof(header); offset += 4) {
        const unsigned char *dimension = header + offset;
        uint32_t value = (uint32_t)dimension[0] << 24 | (uint32_t)dimension[1] << 16 |
                         (uint32_t)dimension[2] << 8 | dimension[3];
        if (value < minimum || value > INT32_MAX) return false;
        if (dimensions) dimensions[(offset - 16) / 4] = value;
    }
    return true;
}

static bool has_png_dimensions(const GameString *path, uint32_t minimum) {
    return png_dimensions(path, minimum, NULL);
}

BinaryReader *open_mod_binary(void *filesystem, void *mods, const GameString *path,
                              uint32_t minimum_png_dimension) {
    GameStringList files = {0};
    get_mod_file_paths(mods, path, &files, false);
    BinaryReader *reader = 0;
    for (int i = files.count; i > 0 && !reader; --i) {
        const GameString *candidate = &files.items[i - 1];
        if (minimum_png_dimension && !has_png_dimensions(candidate, minimum_png_dimension)) continue;
        reader = get_binary_reader(filesystem, candidate, false);
        if (minimum_png_dimension && reader) debug_log("PATools image: %s\n", string_data(candidate));
    }
    destroy_file_paths(&files);
    return reader;
}

BinaryReader *open_mod_image(void *filesystem, const GameString *path, bool search_paths) {
    const char *name = string_data(path);
    size_t length = strlen(name);
    bool palette = !strcmp(name, "data/clothes.png") || !strcmp(name, "data/skin.png");
    bool logo = !strcasecmp(name, "data/palogo.png");
    bool png = length > 4 && !strcmp(name + length - 4, ".png");
    bool illustration = png && (!strncmp(name, "data/campaign/", 14) ||
                                !strncmp(name, "data/advisers/", 14) ||
                                !strncmp(name, "data/polaroids/", 15));
    static const char standalone[][27] = {
        "data/clipboard.png", "data/codex.png", "data/cloudyglow.bmp",
        "data/glow.bmp", "data/letter.png", "data/papersheet.bmp",
        "data/qualification.bmp", "data/sound.bmp", "data/starburst.bmp",
        "data/stripes.png", "data/tab.png", "data/target.png",
        "data/texture_corkboard.png", "data/viewcone.png"
    };
    bool texture = false;
    if (!palette && !logo && !illustration && !strncmp(name, "data/", 5)) {
        for (unsigned i = 0; i < sizeof(standalone) / sizeof(*standalone) && !texture; ++i) {
            texture = !strcmp(name, standalone[i]);
        }
    }
    if (palette || logo || illustration || texture) {
        void *mods = active_mod_system();
        if (mods) {
            // The biography generator samples quadrants of the clothing palette.
            uint32_t minimum = palette ? 2 : logo || (texture && png);
            BinaryReader *reader = open_mod_binary(filesystem, mods, path, minimum);
            if (reader) return reader;
        }
    }
    return get_binary_reader(filesystem, path, search_paths);
}

FILE *open_gallery_image(const char *name, const char *mode) {
    ModList *mods = active_mod_system();
    if (mods && mods->count && !strcmp(mode, "rb")) {
        const char *relative = !strncmp(name, "data/", 5) ? name + 5 : name;
        size_t length = strlen(relative);
        char logical[256];
        if (length > 14 && length < sizeof(logical) - 5 && !strncmp(relative, "polaroids/", 10) &&
            !strcmp(relative + length - 4, ".png")) {
            copy_bytes(logical, "data/", 5);
            copy_bytes(logical + 5, relative, length + 1);
            const GameString path = borrow_string(logical, length + 5);
            GameStringList files = {0};
            get_mod_file_paths(mods, &path, &files, false);
            FILE *file = NULL;
            for (int i = files.count; i > 0 && !file; --i) {
                const GameString *candidate = &files.items[i - 1];
                if (has_png_dimensions(candidate, 1)) file = fopen(string_data(candidate), mode);
            }
            destroy_file_paths(&files);
            if (file) return file;
        }
    }
    return fopen(name, mode);
}

TextReader *open_mod_text(void *filesystem, const GameString *path, bool search_paths) {
    ModList *mods = active_mod_system();
    if (mods && mods->count) {
        GameStringList files = {0};
        get_mod_file_paths(mods, path, &files, false);
        TextReader *reader = 0;
        for (int i = files.count; i > 0 && !reader; --i) {
            reader = get_text_reader(filesystem, &files.items[i - 1], false);
        }
        destroy_file_paths(&files);
        if (reader) return reader;
    }
    return get_text_reader(filesystem, path, search_paths);
}

TextReader *open_campaign_text_reader(void *filesystem, const GameString *path, bool search_paths) {
    if (!strncmp(string_data(path), "data/campaign/", sizeof("data/campaign/") - 1)) {
        return open_mod_text(filesystem, path, search_paths);
    }
    return get_text_reader(filesystem, path, search_paths);
}

void list_campaign_scripts(void *filesystem, const GameString *directory, const GameString *pattern,
                           GameStringList *paths, bool full_path, bool strip_extension) {
    list_archive(filesystem, directory, pattern, paths, full_path, strip_extension);
    const char *relative = string_data(directory);
    const ModList *mods = active_mod_system();
    if (!mods || !full_path || strip_extension || strncmp(relative, "data/campaign/", 14)) return;
    size_t directory_length = strlen(relative);
    if (relative[directory_length - 1] != '/') return;

    for (int i = 0; i < mods->count; ++i) {
        const char *root = string_data(&mods->mods[i].path);
        size_t root_length = strlen(root);
        char mod_folder[1024];
        if (!root_length || root_length + directory_length + 2 > sizeof(mod_folder)) continue;
        copy_bytes(mod_folder, root, root_length);
        if (root[root_length - 1] != '/') mod_folder[root_length++] = '/';
        copy_bytes(mod_folder + root_length, relative, directory_length + 1);
        size_t prefix = root_length + directory_length;
        if (!resolve_mod_path(mod_folder, root_length)) continue;
        GameString folder = borrow_string(mod_folder, prefix);
        GameStringList files = {0};
        list_directory(&folder, pattern, &files, true);
        for (int j = 0; j < files.count; ++j) {
            const char *absolute = string_data(&files.items[j]);
            if (strncmp(absolute, mod_folder, prefix)) continue;
            const char *filename = absolute + prefix;
            size_t filename_length = strlen(filename);
            char logical[1024];
            if (directory_length + filename_length >= sizeof(logical)) continue;
            copy_bytes(logical, relative, directory_length);
            copy_bytes(logical + directory_length, filename, filename_length + 1);
            bool listed = false;
            for (int k = 0; k < paths->count && !listed; ++k) {
                listed = !strcasecmp(string_data(&paths->items[k]), logical);
            }
            if (!listed) {
                GameString entry = borrow_string(logical, strlen(logical));
                fast_list_insert(paths, &entry, paths->count);
            }
        }
        destroy_file_paths(&files);
    }
}
