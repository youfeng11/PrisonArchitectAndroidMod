#pragma once

/* Shared ABI of the Android v49 ARMv7 engine. The patcher checks the ELF hash. */
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef union {
    uint8_t short_size;
    struct { unsigned capacity, size; const char *data; } long_string;
} GameString;

/* Borrowed long strings remain owned by the caller. Do not destroy them. */
static inline const char *string_data(const GameString *text) {
    return text->short_size & 1 ? text->long_string.data : (const char *)text + 1;
}

static inline GameString borrow_string(const char *text, unsigned length) {
    return (GameString){.long_string = {((length + 2) & ~1u) | 1u, length, text}};
}

_Static_assert(sizeof(GameString) == 12, "v49 libc++ string layout");

typedef struct { GameString path; uint8_t reserved[96]; } Mod;
typedef struct { const Mod *mods; int capacity, count; } ModList;
typedef struct { const GameString *items; int capacity, count; } GameStringList;
typedef struct { void (*const *vtable)(void *); } BinaryReader;
typedef struct TextReader TextReader;
typedef struct Directory Directory;
typedef struct LanguageTable LanguageTable;

typedef struct {
    GameString name;
    int type;
    uint8_t reserved[12];
    GameString text;
} DirectoryData;

/* Directory's DArray<DirectoryData *> preserves repeated Properties fields. */
struct Directory {
    uint8_t reserved[40];
    int grow_by, capacity;
    const DirectoryData *const *items;
    const uint8_t *present;
};

extern GameString *copy_game_string(GameString *, const GameString *);
extern const Directory *directory_child(const Directory *, const GameString *);
extern const DirectoryData *directory_data(const Directory *, const GameString *);
extern double directory_number(const Directory *, const GameString *);

extern BinaryReader *get_binary_reader(void *, const GameString *, bool);
extern TextReader *get_text_reader(void *, const GameString *, bool);
extern void list_archive(void *, const GameString *, const GameString *, GameStringList *, bool, bool);
extern void list_directory(const GameString *, const GameString *, GameStringList *, bool);
extern int fast_list_insert(GameStringList *, const GameString *, int);
extern void *active_mod_system(void);
extern void get_mod_file_paths(void *, const GameString *, GameStringList *, bool);
extern void destroy_file_paths(GameStringList *);
extern void *game_filesystem(void);

extern void debug_log(const char *, ...);
extern void copy_bytes(void *, const void *, unsigned);
extern void *new_array(unsigned);
extern void *new_object(unsigned);
extern void delete_array(void *);
extern void zero_bytes(void *, unsigned);
extern void get_app_save_folder(GameString *);
extern void append_game_string(GameString *, const char *, unsigned);
extern void assign_game_string(GameString *, const char *, unsigned);
extern void concat_game_string(GameString *, const GameString *, const GameString *);
extern bool disk_file_exists(const GameString *);
extern void split_game_string(const GameString *, char, void *);
extern void delete_object(void *);
