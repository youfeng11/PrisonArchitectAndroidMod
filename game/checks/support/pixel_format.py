"""Reference RGBA4444 pixel conversion for sprite and atlas checks."""

from struct import pack


BAYER_8 = (
    (0, 48, 12, 60, 3, 51, 15, 63),
    (32, 16, 44, 28, 35, 19, 47, 31),
    (8, 56, 4, 52, 11, 59, 7, 55),
    (40, 24, 36, 20, 43, 27, 39, 23),
    (2, 50, 14, 62, 1, 49, 13, 61),
    (34, 18, 46, 30, 33, 17, 45, 29),
    (10, 58, 6, 54, 9, 57, 5, 53),
    (42, 26, 38, 22, 41, 25, 37, 21),
)


def rgba4444(pixels, width=1, *, x=0, top=0):
    """Reference conversion for bottom-first native bitmap rows."""
    output = bytearray(len(pixels) // 2)
    height = len(pixels) // (width * 4)
    for i, (r, g, b, a) in enumerate(zip(*[iter(pixels)] * 4)):
        row, column = divmod(i, width)
        bias = (BAYER_8[(top + height - 1 - row) % 8][(x + column) % 8] * 17 + 8) // 64
        color = 0 if (r, g, b) == (255, 0, 255) or a < 9 else (
            ((r + bias) // 17) << 12 | ((g + bias) // 17) << 8 |
            ((b + bias) // 17) << 4 | ((a + 8) // 17))
        output[i * 2:i * 2 + 2] = pack("<H", color)
    return output
