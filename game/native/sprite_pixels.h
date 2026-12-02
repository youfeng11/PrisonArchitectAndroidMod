#pragma once

#include "sprites.h"

static inline bool visible_rgba(uint32_t rgba) {
    return (rgba & 0xffffff) != 0xff00ff && (rgba >> 24) >= 9;
}

/* Ordered RGB dithering retains sub-step texture detail in the 17-spaced
 * RGBA4444 palette. Use one threshold for all channels to keep neutral grays
 * neutral. Alpha is rounded without dithering to avoid stippled silhouettes.
 * Palette colors (multiples of 17) remain exact at every pixel position. */
static inline __attribute__((always_inline)) uint16_t rgba4444(uint32_t rgba, unsigned x, unsigned y) {
    static const uint8_t bayer[64] = {
         0, 48, 12, 60,  3, 51, 15, 63,
        32, 16, 44, 28, 35, 19, 47, 31,
         8, 56,  4, 52, 11, 59,  7, 55,
        40, 24, 36, 20, 43, 27, 39, 23,
         2, 50, 14, 62,  1, 49, 13, 61,
        34, 18, 46, 30, 33, 17, 45, 29,
        10, 58,  6, 54,  9, 57,  5, 53,
        42, 26, 38, 22, 41, 25, 37, 21,
    };
    if (!visible_rgba(rgba)) return 0;
    unsigned threshold = (bayer[((y & 7) << 3) | (x & 7)] * 17 + 8) >> 6;
    /* Exact division by 17 for 0..271, without ARM's per-channel divide calls. */
    unsigned r = (((rgba & 255) + threshold) * 241) >> 12;
    unsigned g = ((((rgba >> 8) & 255) + threshold) * 241) >> 12;
    unsigned b = ((((rgba >> 16) & 255) + threshold) * 241) >> 12;
    unsigned a = (((rgba >> 24) + 8) * 241) >> 12;
    return (r << 12) | (g << 8) | (b << 4) | a;
}
