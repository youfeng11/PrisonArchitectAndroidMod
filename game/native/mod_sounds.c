/* Resolve mod audio samples and merge sound definitions by mod priority. */
#include "mod_files.h"

#include <string.h>
#include <strings.h>

typedef struct { GameString name; } SoundInstanceBlueprint;
typedef struct SoundInstanceNode {
    SoundInstanceBlueprint *instance;
    struct SoundInstanceNode *next, *previous;
} SoundInstanceNode;
typedef struct { SoundInstanceNode *first, *last; int count; unsigned revision; } SoundEventBlueprint;
typedef struct SampleGroup SampleGroup;

extern SampleGroup *find_sample_group(void *, const char *);
extern SampleGroup *create_sample_group(void *, const char *);
extern void destroy_sample_group(SampleGroup *);
extern void remove_sound_instance(SoundEventBlueprint *, int);
extern void destroy_sound_instance(SoundInstanceBlueprint *);
extern void clear_sound_event(SoundEventBlueprint *);

BinaryReader *open_sound_sample(void *filesystem, const GameString *path, bool search_paths) {
    const ModList *mods = active_mod_system();
    const char *name = string_data(path);
    size_t length = strlen(name);
    if (mods && mods->count && length > 16 && length < 256 && !strcmp(name + length - 4, ".ogg")) {
        char wav[256];
        copy_bytes(wav, name, length - 4);
        copy_bytes(wav + length - 4, ".wav", 5);
        GameString alternate = borrow_string(wav, length);
        for (int i = mods->count; i > 0; --i) {
            // Keep the engine's mod eligibility and filename rules, with
            // both formats at the same priority within a single mod.
            ModList layer = {&mods->mods[i - 1], 1, 1};
            BinaryReader *reader = open_mod_binary(filesystem, &layer, path, 0);
            if (!reader) reader = open_mod_binary(filesystem, &layer, &alternate, 0);
            if (reader) return reader;
        }
    }
    return get_binary_reader(filesystem, path, search_paths);
}

const char *find_file_extension(const char *path, int separator) {
    const char *extension = 0;
    for (; *path; ++path) {
        if (*path == '/') extension = 0;
        else if (*path == separator) extension = path;
    }
    return extension;
}

int compare_sound_file_type(const GameString *extension, const char *type) {
    return strcasecmp(string_data(extension), type);
}

SampleGroup *replace_sample_group(void *manager, const char *name) {
    SampleGroup *group = find_sample_group(manager, name);
    if (!group) return create_sample_group(manager, name);
    destroy_sample_group(group);
    return group;
}

void merge_sound_event(SoundEventBlueprint *incoming, SoundEventBlueprint *existing, const GameString *file) {
    if (!existing || !strcmp(string_data(file), "data/sounds.txt")) {
        clear_sound_event(incoming);
        return;
    }
    if (!incoming->first) return;

    // Repeated event names in one object are separate instances. Replace the
    // previous layer's instances for those names and keep all incoming ones.
    int index = 0;
    for (SoundInstanceNode *node = existing->first; node;) {
        SoundInstanceNode *next = node->next;
        SoundInstanceBlueprint *instance = node->instance;
        SoundInstanceNode *replacement = incoming->first;
        while (replacement && strcasecmp(string_data(&replacement->instance->name), string_data(&instance->name))) {
            replacement = replacement->next;
        }
        if (replacement) {
            remove_sound_instance(existing, index);
            destroy_sound_instance(instance);
            delete_object(instance);
        } else {
            ++index;
        }
        node = next;
    }

    if (existing->last) existing->last->next = incoming->first;
    else existing->first = incoming->first;
    incoming->first->previous = existing->last;
    existing->last = incoming->last;
    existing->count += incoming->count;
    ++existing->revision;
    incoming->first = incoming->last = 0;
    incoming->count = 0;
}
