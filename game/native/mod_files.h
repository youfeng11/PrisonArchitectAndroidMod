#ifndef PA_MOD_FILES_H
#define PA_MOD_FILES_H

#include "engine.h"

#include <stddef.h>

bool resolve_mod_path(char *path, size_t root_length);
bool png_dimensions(const GameString *path, uint32_t minimum, uint32_t dimensions[2]);
BinaryReader *open_mod_binary(void *filesystem, void *mods, const GameString *path,
                              uint32_t minimum_png_dimension);

#endif
