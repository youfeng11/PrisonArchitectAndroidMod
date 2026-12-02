"""Exercise v49's composite LoadImage call and UV mapping on the ARM engine."""

from argparse import ArgumentParser
from math import isclose
from struct import unpack
from zipfile import ZipFile

from support.atlas_coordinates import read_coordinates
from support.game_data import sprites


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("previous_apk")
    parser.add_argument("fixed_apk")
    parser.add_argument("expanded_obb")
    args = parser.parse_args()
    bank, bindings = sprites(args.expanded_obb)
    with ZipFile(args.expanded_obb) as archive, archive.open("data/tablet/composite.csimage") as texture:
        _, _, width, height = unpack("<4I", texture.read(16))
    assert width != height
    rectangles = [coords[:4] for _, _, coords in bank]
    square_before = read_coordinates(args.previous_apk, 4096, 4096, rectangles[:734])
    assert square_before == read_coordinates(args.fixed_apk, 4096, 4096, rectangles[:734])
    expected = [(x * 32 + .5, y * 32 + .5, w * 32 - 1, h * 32 - 1) for x, y, w, h in rectangles]

    def matches(actual, wanted):
        return all(isclose(a, b, abs_tol=.001) for a, b in zip(actual, wanted))

    broken = read_coordinates(args.previous_apk, width, height, rectangles)
    assert any(not matches(a, b) for a, b in zip(broken[:734], expected[:734]))
    fixed = read_coordinates(args.fixed_apk, width, height, rectangles)
    for (index, name, _), actual, wanted in zip(bank, fixed, expected):
        assert matches(actual, wanted), (index, name, actual, wanted)
    print(f"{width}x{height}: reproduced wrong stock UVs on old APK; fixed APK maps all {len(bank)} entries correctly.")
    print(f"4096x4096: all 734 stock UV rectangles unchanged. Expanded archive binds {len(bindings)} objects.")


if __name__ == "__main__":
    main()
