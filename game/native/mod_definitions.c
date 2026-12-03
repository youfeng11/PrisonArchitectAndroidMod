/* Apply mod definitions in v49 load order while retaining existing engine IDs. */
#include "engine.h"

#include <stddef.h>
#include <string.h>

typedef struct {
    int kind, material, container, room, stack_room, distribution, first_slot, last_slot, condition, processor;
} ProductionRule;
typedef struct {
    int processor, input;
    uint32_t settings[5];
    int *resources;
    int resources_capacity, resources_count;
    uint32_t qualifiers[4];
} ProcessorRule;
typedef struct { ProductionRule *items; int capacity, count; } ProductionRules;
typedef struct { ProcessorRule *items; int capacity, count; } ProcessorRules;
typedef struct { uint32_t reserved; ProductionRules rules; } ProductionSystem;
typedef struct {
    uint8_t lists[24];
    GameString name;
    uint8_t fields[44];
} WorldEventTemplate;
typedef struct {
    int grow_by, capacity;
    WorldEventTemplate *items;
    const uint8_t *present;
    int count;
    const int *free_indices;
    int first_free;
} EventTemplates;
typedef struct EventSystem EventSystem;
typedef struct {
    GameString name;
    uint8_t settings[16];
    int *objects;
    int object_capacity, object_count;
} JobTemplate;
typedef struct { JobTemplate *items; int capacity, count; } JobTemplates;
typedef struct {
    GameString name, icon;
    int width, height, room;
    int *objects;
    int capacity, count, orientation, base_id;
} Prefab;
typedef struct { Prefab *items; int capacity, count; } Prefabs;

extern bool *event_overlay_slot(void);
extern bool *production_overlay_slot(void);
extern void load_production_rules(void *, const GameString *);
extern int append_production_rule(ProductionRules *, const ProductionRule *, int);
extern int append_processor_rule(ProcessorRules *, const ProcessorRule *, int);

extern void load_events(EventSystem *, const GameString *);
extern int append_event(EventTemplates *, const WorldEventTemplate *);
extern void destroy_event(WorldEventTemplate *);
extern void initialise_event(WorldEventTemplate *);
extern int append_job(JobTemplates *, const JobTemplate *, int);
extern int append_prefab(Prefabs *, const Prefab *, int);
extern void initialise_prefab(Prefab *);

/* GrantSystem keeps the first objective with a given name. Visit higher
 * priority scripts first, leaving the base script last for missing names. */
void list_grant_files(void *mods, const GameString *path, GameStringList *files, bool include_base) {
    int first = files->count;
    get_mod_file_paths(mods, path, files, include_base);
    int last = files->count - 1 - (include_base ? 1 : 0);
    while (first < last) {
        GameString tmp = files->items[first];
        files->items[first++] = files->items[last];
        files->items[last--] = tmp;
    }
}

void add_base_needs_file(void *mods, const GameString *path, GameStringList *files, bool include_base) {
    (void)mods;
    (void)include_base;
    fast_list_insert(files, path, files->count);
}

void list_needs_files(const ModList *mods, const GameString *path, GameStringList *files, bool include_base) {
    // The female base file is optional. Its stock definitions take precedence
    // over the common defaults, and both precede any mod providers.
    static const char female_path[] = "data/needs-female.txt";
    GameString female = borrow_string(female_path, sizeof(female_path) - 1);
    bool female_prison = files->count != 0;
    if (include_base) fast_list_insert(files, path, files->count);
    for (int i = 0; i < mods->count; ++i) {
        ModList layer = {&mods->mods[i], 1, 1};
        get_mod_file_paths(&layer, path, files, false);
        if (female_prison) get_mod_file_paths(&layer, &female, files, false);
    }
}

void load_event_layers(EventSystem *system, const GameString *base) {
    load_events(system, base);
    void *mods = active_mod_system();
    if (!mods) return;
    GameStringList files = {0};
    get_mod_file_paths(mods, base, &files, false);
    bool *overlay = event_overlay_slot();
    *overlay = true;
    for (int i = 0; i < files.count; ++i) {
        load_events(system, &files.items[i]);
        debug_log("PATools events: %s\n", string_data(&files.items[i]));
    }
    *overlay = false;
    destroy_file_paths(&files);
}

static const char *definition_name(const Directory *entry) {
    const GameString key = borrow_string("Name", 4);
    const DirectoryData *name = directory_data(entry, &key);
    return name && name->type == 4 ? string_data(&name->text) : "";
}

int merge_event(EventTemplates *events, const WorldEventTemplate *empty, const Directory *entry) {
    if (*event_overlay_slot()) {
        const char *name = definition_name(entry);
        if (*name) {
            for (int i = 0; i < events->capacity; ++i) {
                WorldEventTemplate *existing = &events->items[i];
                if (events->present[i] && !strcmp(string_data(&existing->name), name)) {
                    destroy_event(existing);
                    initialise_event(existing);
                    return i;
                }
            }
        }
    }
    return append_event(events, empty);
}

int merge_job(JobTemplates *jobs, const JobTemplate *incoming, int end) {
    const char *name = string_data(&incoming->name);
    for (int i = 0; *name && i < jobs->count; ++i) {
        JobTemplate *existing = &jobs->items[i];
        if (!strcmp(string_data(&existing->name), name)) {
            int *objects = 0;
            if (incoming->object_count > 0) {
                size_t size = incoming->object_count * sizeof(*objects);
                objects = new_array(size);
                copy_bytes(objects, incoming->objects, size);
            }
            if (existing->objects) delete_array(existing->objects);
            copy_bytes(existing->settings, incoming->settings, sizeof(existing->settings));
            existing->objects = objects;
            existing->object_capacity = existing->object_count = incoming->object_count;
            debug_log("PATools jobs: replaced %s at %d\n", name, i);
            return i;
        }
    }
    return append_job(jobs, incoming, end);
}

int merge_prefab(Prefabs *prefabs, const Prefab *empty, int end, const Directory *entry) {
    const char *name = definition_name(entry);
    for (int i = 0; *name && i < prefabs->count; ++i) {
        Prefab *existing = &prefabs->items[i];
        if (!strcmp(string_data(&existing->name), name)) {
            if (existing->name.short_size & 1) delete_object((void *)existing->name.long_string.data);
            if (existing->icon.short_size & 1) delete_object((void *)existing->icon.long_string.data);
            if (existing->objects) delete_array(existing->objects);
            initialise_prefab(existing);
            debug_log("PATools prefabs: replaced %s at %d\n", name, i);
            return i;
        }
    }
    return append_prefab(prefabs, empty, end);
}

/* Desktop mods keep their quickbuilds in data/prefabs_dlc.txt. The mobile
 * engine only asks for data/prefabs.txt, so list the DLC file as well. */
void list_prefab_files(const ModList *mods, const GameString *path, GameStringList *files, bool include_base) {
    static const char dlc_path[] = "data/prefabs_dlc.txt";
    if (include_base) fast_list_insert(files, path, files->count);
    for (int i = 0; i < mods->count; ++i) {
        ModList layer = {&mods->mods[i], 1, 1};
        get_mod_file_paths(&layer, path, files, false);
        GameString dlc = borrow_string(dlc_path, sizeof(dlc_path) - 1);
        get_mod_file_paths(&layer, &dlc, files, false);
    }
}

void list_production_files(const ModList *mods, const GameString *path, GameStringList *files, bool include_base) {
    static const char processors_path[] = "data/processors.txt";
    const GameString processors = borrow_string(processors_path, sizeof(processors_path) - 1);
    if (include_base) fast_list_insert(files, path, files->count);
    for (int i = 0; i < mods->count; ++i) {
        ModList layer = {&mods->mods[i], 1, 1};
        get_mod_file_paths(&layer, path, files, false);
        get_mod_file_paths(&layer, &processors, files, false);
    }
}

void load_production_layer(ProductionSystem *system, const GameString *file) {
    bool *overlay = production_overlay_slot();
    const char *path = string_data(file);
    *overlay = strcmp(path, "data/production.txt") != 0;
    load_production_rules(system, file);
    bool loaded_mod = *overlay;
    *overlay = false;
    if (loaded_mod) {
        debug_log("PATools production: %s (%d total production rules)\n", path, system->rules.count);
    }
}

int merge_production_rule(ProductionRules *rules, const ProductionRule *incoming, int end) {
    if (*production_overlay_slot()) {
        for (int i = 0; i < rules->count; ++i) {
            ProductionRule *existing = &rules->items[i];
            // The processor is a rule parameter. The remaining fields
            // distinguish the storage and distribution rules for one object.
            if (!memcmp(existing, incoming, offsetof(ProductionRule, processor))) {
                copy_bytes(existing, incoming, sizeof(*existing));
                return i;
            }
        }
    }
    return append_production_rule(rules, incoming, end);
}

int merge_processor_rule(ProcessorRules *rules, const ProcessorRule *incoming, int end) {
    if (*production_overlay_slot()) {
        for (int i = 0; i < rules->count; ++i) {
            ProcessorRule *existing = &rules->items[i];
            if (existing->processor != incoming->processor || existing->input != incoming->input) continue;
            int *resources = 0;
            if (incoming->resources_count > 0) {
                size_t size = incoming->resources_count * sizeof(*resources);
                resources = new_array(size);
                copy_bytes(resources, incoming->resources, size);
            }
            if (existing->resources) delete_array(existing->resources);
            copy_bytes(existing, incoming, sizeof(*existing));
            existing->resources = resources;
            existing->resources_capacity = existing->resources_count;
            return i;
        }
    }
    return append_processor_rule(rules, incoming, end);
}
