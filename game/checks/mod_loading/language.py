"""Font priority, language layers and the tablet language picker."""

from re import MULTILINE, findall
from struct import pack, unpack
from zipfile import ZipFile

from unicorn import UC_HOOK_CODE
from unicorn.arm_const import (
    UC_ARM_REG_CPSR, UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2,
    UC_ARM_REG_R3, UC_ARM_REG_R6, UC_ARM_REG_SP,
)

from patch_profile import (
    LOAD_LANGUAGE_STRUCTURE, LANGUAGE_DUPLICATE_BRANCH, LANGUAGE_LABELS_HOOK, LANGUAGE_OVERLAY,
    MOD_LANGUAGE_HOOK, MOD_FONT_LOAD_HOOK, NATIVE_ATLAS_IMPORTS, SUPPORTED_LOCALES_HOOK,
    SPRITE_REPLACEMENT_IMPORTS,
)
from support.paths import PROJECT_ROOT


CHINESE_LABEL = "简体中文"


def verify_font_priority(arm, base, app, stack):
    # Run the original FontLoader from the first mod lookup to the success path.
    start = base + MOD_FONT_LOAD_HOOK - 8
    done = base + 0x78A150
    font_set, mods, records, mod_slot, items, strings = (
        app + offset for offset in (0x100, 0x180, 0x200, 0x350, 0x408, 0x580)
    )
    canary = app + 0x358
    arm.mem_write(base + 0xED01BC, pack("<I", canary))
    arm.mem_write(canary, pack("<I", 0xC0FFEE))
    arm.mem_write(base + 0xED0200, pack("<I", mod_slot))
    arm.mem_write(mod_slot, pack("<I", mods))
    roots = (b"/older/", b"/middle/", b"/newest/")
    arm.mem_write(mods, pack("<3I", records, len(roots), len(roots)))

    def read_game_string(address):
        _, size, data = unpack("<3I", arm.mem_read(address, 12))
        return bytes(arm.mem_read(data, size))

    def write_game_string(address, data, value):
        arm.mem_write(address, pack("<3I", (len(value) + 2) | 1, len(value), data))
        arm.mem_write(data, value + b"\0")

    def list_paths(uc, *_):
        assert uc.reg_read(UC_ARM_REG_R3) == 0
        layer, name, result = (
            uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2)
        )
        requested = read_game_string(name)
        assert requested in (fnt, bmp)
        if layer == mods:
            candidates = roots
        else:
            record, capacity, count = unpack("<3I", uc.mem_read(layer, 12))
            index, remainder = divmod(record - records, 108)
            assert capacity == count == 1 and remainder == 0 and 0 <= index < len(roots)
            candidates = (roots[index],)
        assert bytes(uc.mem_read(result, 12)) == bytes(12)
        matching = [root + requested for root in candidates if root + requested in present]
        searched.extend(root + requested for root in candidates)
        if matching:
            uc.mem_write(result, pack("<3I", items, len(matching), len(matching)))
            uc.mem_write(items - 4, pack("<I", len(matching)))
            for index, candidate in enumerate(matching):
                write_game_string(items + index * 12, strings + index * 128, candidate)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    def load_font(uc, *_):
        assert uc.reg_read(UC_ARM_REG_R0) == font_set
        assert uc.reg_read(UC_ARM_REG_R2) == uc.reg_read(UC_ARM_REG_R3) == 0
        candidate = read_game_string(uc.reg_read(UC_ARM_REG_R1))
        attempts.append(candidate)
        uc.reg_write(UC_ARM_REG_R0, int(candidate in usable))
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    def delete_paths(uc, *_):
        result = uc.reg_read(UC_ARM_REG_R0)
        data, capacity, count = unpack("<3I", uc.mem_read(result, 12))
        assert capacity == count
        if count:
            assert data == items and count == 1
            freed.append(read_game_string(data))
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    def return_to_caller(uc, *_):
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [
        arm.hook_add(UC_HOOK_CODE, callback, begin=base + offset, end=base + offset)
        for callback, offset in (
            (list_paths, NATIVE_ATLAS_IMPORTS["get_mod_file_paths"]),
            (load_font, SPRITE_REPLACEMENT_IMPORTS["load_bitmap_font"]),
            (delete_paths, SPRITE_REPLACEMENT_IMPORTS["destroy_file_paths"]),
            (return_to_caller, NATIVE_ATLAS_IMPORTS["delete_object"]),
            (return_to_caller, NATIVE_ATLAS_IMPORTS["delete_array"]),
        )
    ]
    fnt = b"data/fonts/cjk.fnt"
    bmp = b"data/fonts/cjk.bmp"
    older_fnt, middle_fnt, newest_fnt = (root + fnt for root in roots)
    newest_bmp = roots[-1] + bmp
    write_game_string(stack, app + 0x1100, fnt)
    write_game_string(stack + 12, app + 0x1180, bmp)
    try:
        for present, usable, expected, lookups in (
            ({older_fnt, newest_fnt, newest_bmp}, {older_fnt, newest_fnt, newest_bmp}, [newest_fnt], 1),
            ({older_fnt, newest_bmp}, {older_fnt, newest_bmp}, [newest_bmp], 2),
            ({older_fnt, newest_fnt, newest_bmp}, {older_fnt, newest_bmp}, [newest_fnt, newest_bmp], 2),
            ({middle_fnt, newest_fnt}, {middle_fnt}, [newest_fnt, middle_fnt], 3),
            ({newest_fnt}, {fnt}, [newest_fnt, fnt], 6),
            (set(), {bmp}, [fnt, bmp], 6),
        ):
            attempts, searched, freed = [], [], []
            arm.reg_write(UC_ARM_REG_R6, font_set)
            arm.reg_write(UC_ARM_REG_SP, stack)
            arm.emu_start(start, done, count=4000)
            assert arm.reg_read(UC_ARM_REG_PC) == done
            assert arm.reg_read(UC_ARM_REG_SP) == stack
            assert attempts == expected, (attempts, expected)
            assert len(searched) == lookups and len(set(searched)) == lookups
            assert freed == [name for name in attempts if name in present]
    finally:
        for hook in hooks:
            arm.hook_del(hook)
    print("Font overrides honor mod priority across FNT and BMP and retain the original fallback.")


def verify_chinese_resources(obb):
    with ZipFile(obb) as archive:
        locale = "data/language/simplifiedchinese/"
        for filename in ("base-language.txt", "fullgame.txt", "tablets.txt"):
            translation = archive.read(locale + filename).decode("utf-8-sig")
            has_chinese = any("\u4e00" <= character <= "\u9fff" for character in translation)
            if filename == "tablets.txt" and not has_chinese:
                # Some OBBs keep the tablet translation in the shared table.
                shared = archive.read("data/language/tablets.txt").decode("utf-8-sig")
                has_chinese = any("\u4e00" <= character <= "\u9fff" for character in shared)
            assert has_chinese, filename

        font = archive.read("data/fonts/cjk.fnt").decode("ascii")
        pages = dict(findall(r'^page id=(\d+) file="([^"]+)"', font, flags=MULTILINE))
        glyphs = dict(findall(r"^char +id=(\d+) +.*?\bpage=(\d+)", font, flags=MULTILINE))
        for character in CHINESE_LABEL:
            page = pages[glyphs[str(ord(character))]]
            assert archive.getinfo(f"data/fonts/{page}").file_size > 0, page
    print("The OBB includes Simplified Chinese base, fullgame, and tablet text and the picker label glyphs.")


def verify_chinese_picker(arm, base, app, stack):
    locales, records, labels = app + 0x820, app + 0x1800, app + 0x1a00
    stock_locales = (b"en", b"fr", b"it", b"de", b"es", b"pt", b"pt-br")
    stock_labels = ("English", "Français", "Italiano", "Deutsch", "Español", "Brasil português")
    selected_labels = list(stock_labels)
    destructor = app + 0x1b00
    requests = []
    imports = ("set_supported_locales", "assign_game_string", "append_locale_pair",
               "append_language_label", "register_static_destructor")
    functions = {base + SPRITE_REPLACEMENT_IMPORTS[name]: name for name in imports}

    def put_string(at, value):
        if len(value) <= 10:
            arm.mem_write(at, (bytes([len(value) * 2]) + value).ljust(12, b"\0"))
        else:
            payload = at + 0x400
            arm.mem_write(payload, value + b"\0")
            arm.mem_write(at, pack("<3I", 33, len(value), payload))

    def get_string(at):
        flags, length, data = unpack("<3I", arm.mem_read(at, 12))
        return bytes(arm.mem_read(data, length) if flags & 1 else arm.mem_read(at + 1, (flags & 255) // 2))

    def engine_call(uc, address, _size, _data):
        a, b, c = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2))
        function = functions[address]
        requests.append(function)
        if function == "set_supported_locales":
            assert a == app
            for i, locale in enumerate(stock_locales):
                put_string(records + i * 24, locale)
            arm.mem_write(locales, pack("<3I", records, records + 7 * 24, records + 7 * 24))
        elif function == "assign_game_string":
            put_string(a, bytes(arm.mem_read(b, c)))
        elif function == "append_locale_pair":
            assert a == locales
            arm.mem_write(records + 7 * 24, bytes(arm.mem_read(b, 24)))
            arm.mem_write(locales, pack("<3I", records, records + 8 * 24, records + 8 * 24))
        elif function == "append_language_label":
            assert a == labels
            selected_labels.append(get_string(b).decode())
        else:
            assert (a, b, c) == (destructor, labels, 0x1234)
        uc.reg_write(UC_ARM_REG_R0, 0)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, engine_call, begin=address, end=address) for address in functions]
    for at, values in ((SUPPORTED_LOCALES_HOOK, (app, 0, 0)), (LANGUAGE_LABELS_HOOK, (destructor, labels, 0x1234))):
        for reg, value in zip((UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2), values, strict=True):
            arm.reg_write(reg, value)
        arm.reg_write(UC_ARM_REG_SP, stack)
        arm.emu_start(base + at, base + at + 4, count=10000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + at + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack
    assert requests == [imports[0], imports[1], imports[1], *imports[2:]]
    assert [get_string(records + i * 24) for i in range(8)] == [*stock_locales[:6], b"zh", stock_locales[6]]
    assert get_string(records + 6 * 24 + 12) == b"simplifiedchinese"
    assert selected_labels == [*stock_labels, CHINESE_LABEL]
    for hook in hooks:
        arm.hook_del(hook)
    print("The seventh language picker entry maps to the Simplified Chinese OBB locale.")


def verify_language_layers(arm, base, app, stack):
    mods, slot, table, table_slot, path, stock = (app + n * 0x100 for n in range(1, 7))
    filenames = (b"d11.txt", b"base-language.txt", b"fullgame.txt", b"tablets.txt")
    prefixes = (b"/office/", b"/chinese-style/")
    root = b"data/language/"
    fixtures = PROJECT_ROOT / "fixtures/mods"
    with ZipFile(fixtures / "mods_Office_Chair.zip") as archive:
        office_paths = {n.encode() for n in archive.namelist() if n.startswith(root.decode())}
    with ZipFile(fixtures / "mods_2010s_Chinese_style_Prison_Mod.zip") as archive:
        locale_paths = {
            n.encode(): archive.read(n).decode("utf-8-sig").splitlines()
            for n in archive.namelist()
            if n.startswith(root.decode()) and n.rsplit("/", 1)[-1].encode() in filenames
            and (n.count("/") == 2 or n.split("/")[2] in ("german", "simplifiedchinese"))
        }
    phrase_values = {
        name: {parts[0]: parts[1] for line in lines
               if len(parts := line.split(maxsplit=1)) == 2
               and parts[0] in ("equipment_ModifiedHandgun", "interfacedeployment_patrols")}
        for name, lines in locale_paths.items()
    }
    listed = []
    loaded = []
    cleared = []
    phrases = {}

    def put(address, *values):
        arm.mem_write(address, pack(f"<{len(values)}I", *values))

    def string(address):
        return bytes(arm.mem_read(address, 112)).partition(b"\0")[0]

    def game_string(address):
        flags, _, data = unpack("<3I", arm.mem_read(address, 12))
        return string(data if flags & 1 else address + 1)

    def set_string(address, storage, value):
        put(address, 113, len(value), storage)
        arm.mem_write(storage, value + b"\0")

    put(app, mods, 2, 2)
    put(slot, app)
    put(base + 0xED0200, slot)
    put(table_slot, table)
    put(base + 0xED0218, table_slot)
    set_string(stock, stock + 12, b"data/language")
    imports = {base + NATIVE_ATLAS_IMPORTS[n]: n for n in
               ("load_language_table", "get_mod_file_paths", "copy_bytes")}
    imports.update({base + SPRITE_REPLACEMENT_IMPORTS[n]: n for n in ("strlen", "strcmp", "destroy_file_paths")})
    imports[base + LOAD_LANGUAGE_STRUCTURE] = "load_stock"

    def intercept(uc, address, _size, _data):
        a, b, c, d = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3))
        name = imports[address]
        ret = 0
        if name == "load_stock":
            assert b == stock
            loaded.append(game_string(b))
        elif name == "get_mod_file_paths":
            candidate = game_string(b)
            entry, cap, count = unpack("<3I", uc.mem_read(a, 12))
            assert (cap, count, d) == (1, 1, 0) and entry in (mods, mods + 108)
            i = (entry - mods) // 108
            listed.append((i, candidate))
            if candidate in (office_paths, locale_paths)[i]:
                put(c, path, 1, 1)
                set_string(path, path + 16, prefixes[i] + candidate)
        elif name == "load_language_table":
            assert a == table and c == 0
            assert uc.mem_read(base + LANGUAGE_OVERLAY, 1) == b"\x01"
            filename = game_string(b)
            loaded.append(filename)
            if filename.startswith(prefixes[1]):
                phrases.update(phrase_values[filename.removeprefix(prefixes[1])])
        elif name == "destroy_file_paths":
            cleared.append(a)
        elif name == "strlen":
            ret = len(string(a))
        elif name == "strcmp":
            ret = int(string(a) != string(b))
        else:
            uc.mem_write(a, bytes(uc.mem_read(b, c)))
            ret = a
        uc.reg_write(UC_ARM_REG_R0, ret)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, intercept, begin=address, end=address) for address in imports]
    for locale, handgun in ((b"german", "Modifizierte Pistole"),
                            (b"simplifiedchinese", "改装过的手枪"),
                            (b"english", "Modified Handgun")):
        listed.clear()
        loaded.clear()
        cleared.clear()
        phrases.clear()
        set_string(stack + 40, stack + 64, locale)
        arm.reg_write(UC_ARM_REG_R1, stock)
        arm.reg_write(UC_ARM_REG_SP, stack)
        arm.emu_start(base + MOD_LANGUAGE_HOOK, base + MOD_LANGUAGE_HOOK + 4, count=20000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + MOD_LANGUAGE_HOOK + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack
        assert arm.mem_read(base + LANGUAGE_OVERLAY, 1) == b"\0"
        folders = (root,) if locale == b"english" else (root, root + locale + b"/")
        expected = [b"data/language"]
        for i, available in enumerate((office_paths, locale_paths)):
            expected.extend(prefixes[i] + folder + name for folder in folders for name in filenames
                            if folder + name in available)
        assert loaded == expected
        assert listed == [(i, folder + name) for i in range(2) for folder in folders for name in filenames]
        assert len(cleared) == len(listed)
        assert phrases["equipment_ModifiedHandgun"] == handgun
        if locale == b"simplifiedchinese":
            assert phrases["interfacedeployment_patrols"] == "民警巡逻"
    for hook in hooks:
        arm.hook_del(hook)
    for overlay, target in ((0, 0xAF2A50), (1, 0xAF2744)):
        arm.mem_write(base + LANGUAGE_OVERLAY, bytes([overlay]))
        arm.reg_write(UC_ARM_REG_CPSR, arm.reg_read(UC_ARM_REG_CPSR) & ~(1 << 30))
        arm.emu_start(base + LANGUAGE_DUPLICATE_BRANCH, base + target, count=20)
        assert arm.reg_read(UC_ARM_REG_PC) == base + target
    arm.mem_write(base + LANGUAGE_OVERLAY, b"\0")
    print("Mod translations include desktop d11 phrases and preserve shared, tablet and locale precedence.")
