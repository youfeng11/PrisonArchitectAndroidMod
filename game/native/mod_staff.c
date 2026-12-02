/* Read default staff behaviour from materials and apply it to generic entities. */
#include "mod_staff.h"

#include <stddef.h>
#include <string.h>

typedef struct DefaultStaff {
    struct DefaultStaff *next;
    int type;
    bool needs_rest;
    char hangout_room[];
} DefaultStaff;

extern DefaultStaff **default_staff_slot(void);
extern int lookup_object_id(const GameString *);
extern int lookup_zone_id(const GameString *);
extern void entity_ctor(void *);
extern void worker_ctor(void *);
extern bool gets_tired(int);

void clear_default_staff(void) {
    DefaultStaff **staff = default_staff_slot();
    while (*staff) {
        DefaultStaff *entry = *staff;
        *staff = entry->next;
        delete_object(entry);
    }
}

static const DefaultStaff *find_default_staff(int type) {
    for (const DefaultStaff *staff = *default_staff_slot(); staff; staff = staff->next) {
        if (staff->type == type) return staff;
    }
    return NULL;
}

void read_default_staff(const GameString *name, const Directory *entry) {
    bool behaviour = false, entity = false, staff = false, scripted = false, needs = false;
    for (int i = 0; i < entry->capacity; ++i) {
        if (!entry->present[i] || !entry->items[i]) continue;
        const DirectoryData *data = entry->items[i];
        if (data->type != 4 || strcmp(string_data(&data->name), "Properties")) continue;
        const char *value = string_data(&data->text);
        if (!strcmp(value, "DefaultBehaviour")) behaviour = true;
        else if (!strcmp(value, "Entity")) entity = true;
        else if (!strcmp(value, "Staff")) staff = true;
        else if (!strcmp(value, "Scripted")) scripted = true;
        else if (!strcmp(value, "StaffNeeds")) needs = true;
    }
    DefaultStaff **slot = default_staff_slot();
    if (!behaviour && !*slot) return;
    int type = lookup_object_id(name);
    if (type < 0) return;
    while (*slot) {
        if ((*slot)->type != type) { slot = &(*slot)->next; continue; }
        DefaultStaff *previous = *slot;
        *slot = previous->next;
        delete_object(previous);
    }
    if (!behaviour || !entity || !staff || scripted) return;
    GameString key = borrow_string("HangOutRoom", 11);
    const DirectoryData *room = directory_data(entry, &key);
    const char *room_name = room && room->type == 4 ? string_data(&room->text) : "";
    size_t size = strlen(room_name) + 1;
    DefaultStaff *config = new_object(sizeof(*config) + size);
    DefaultStaff **head = default_staff_slot();
    *config = (DefaultStaff){*head, type, needs};
    copy_bytes(config->hangout_room, room_name, size);
    *head = config;
}

/* Only the factory's generic Entity fallback uses this hook. Stock subclasses
 * and script-driven entities keep their original constructors and vtables. */
void *construct_default_staff(int type) {
    bool worker = find_default_staff(type) != NULL;
    void *object = new_object(worker ? 0x1e0 : 0x1d0);
    if (worker) worker_ctor(object); else entity_ctor(object);
    return object;
}

int default_staff_hangout_room(const void *entity, int fallback) {
    int type = *(const int *)((const uint8_t *)entity + 0x18);
    const DefaultStaff *staff = find_default_staff(type);
    if (!staff || !staff->hangout_room[0]) return fallback;
    GameString room = borrow_string(staff->hangout_room, strlen(staff->hangout_room));
    return lookup_zone_id(&room);
}

bool default_staff_gets_tired(int type) {
    const DefaultStaff *staff = find_default_staff(type);
    return staff ? staff->needs_rest : gets_tired(type);
}
