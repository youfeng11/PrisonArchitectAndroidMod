#pragma once

#include "engine.h"

typedef struct {
    int format, width, height;
    uint8_t reserved[4];
    uint16_t *packed;
    const uint32_t *const *rows;
} Bitmap;

typedef struct {
    Bitmap *bitmap;
    int texture;
    uint8_t owns_bitmap, mipmaps, reserved[2];
    GameString path;
    int width, height;
    uint8_t padding[9], linear_filter;
} Image;
typedef struct { GameString name; int x, y, w, h, rotation; uint8_t flags; } Sprite;
typedef struct {
    Image *image;
    uint8_t reserved[20];
    int count;
    const Sprite *const *sprites;
    const uint8_t *present;
} SpriteBank;
typedef struct { int x, y, w, h; } Rect;

bool read_material_sheet(const GameString *materials, uint32_t dimensions[2]);
bool read_bitmap(Bitmap *image, BinaryReader *reader, const char *format);
bool read_png(Bitmap *image, BinaryReader *reader);
extern void decode_bitmap(Bitmap *, BinaryReader *, const GameString *);
extern void get_mod_sprite_offset(int *, void *, const GameString *);
extern const Sprite *lookup_sprite(SpriteBank *, const GameString *);
extern void sprite_rect(const Sprite *, const float *, int *, int *, int *, int *, int *, int *, int *);
extern void upload_texture_region(unsigned, int, int, int, int, int, unsigned, unsigned, const void *);
extern void bitmap_destroy(Bitmap *);
extern int upload_bitmap(Bitmap *, bool, int, bool);
