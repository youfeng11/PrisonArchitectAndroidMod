"""Mod selection, path resolution and campaign script discovery."""

from struct import pack, unpack
from zipfile import ZipFile

from unicorn import UC_HOOK_CODE
from unicorn.arm_const import (
    UC_ARM_REG_C1_C0_2, UC_ARM_REG_FPEXC, UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0,
    UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3, UC_ARM_REG_SP,
)

from patch_profile import (
    FAST_LIST_INSERT, MOD_FILE_PATH_HOOKS, MOD_SELECTION_HOOK, NATIVE_ATLAS_IMPORTS,
    SCRIPT_LIST_HOOK, SPRITE_REPLACEMENT_IMPORTS,
)
from support.paths import PROJECT_ROOT


def verify_selection(arm, base, app, stack):
    arm.reg_write(UC_ARM_REG_C1_C0_2, 0xF << 20)
    arm.reg_write(UC_ARM_REG_FPEXC, 0x40000000)
    pref = app + 0x100
    path = app + 0x200
    names = app + 0x300
    arm.mem_write(pref, b"\x12Old Guard\0\0")
    lookup = {base + SPRITE_REPLACEMENT_IMPORTS[name]: name for name in
              ("get_app_save_folder", "append_game_string", "assign_game_string",
               "fopen", "fread", "fclose", "split_game_string")}
    lookup[base + NATIVE_ATLAS_IMPORTS["delete_object"]] = "delete_object"
    lookup[base + FAST_LIST_INSERT] = "fast_list_insert"
    observed = []
    open_selection = None

    def import_call(uc, address, _size, _data):
        a, b, c, d = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3))
        name = lookup[address]
        result = 0
        if name == "get_app_save_folder":
            uc.mem_write(a, b"\x0c/files/\0\0\0\0\0")
        elif name == "append_game_string":
            assert uc.mem_read(b, c) == b"patools-active-mods.txt"
            complete = b"/files/patools-active-mods.txt"
            uc.mem_write(path, complete + b"\0")
            uc.mem_write(a, pack("<3I", 33, len(complete), path))
        elif name == "fopen":
            assert a == path and uc.mem_read(b, 3) == b"rb\0"
            result = int(open_selection is not None)
        elif name == "fread":
            assert (b, c, d) == (1, 4097, 1)
            uc.mem_write(a, open_selection)
            result = len(open_selection)
        elif name == "fclose":
            assert a == 1
        elif name == "delete_object":
            assert a in (path, path + 128)
        elif name == "assign_game_string":
            uc.mem_write(path + 128, bytes(uc.mem_read(b, c)) + b"\0")
            uc.mem_write(a, pack("<3I", 65, c, path + 128))
        elif name == "fast_list_insert":
            count, = unpack("<I", uc.mem_read(names + 8, 4))
            assert a == names and c == count
            _, length, data = unpack("<3I", uc.mem_read(b, 12))
            observed.append((10, bytes(uc.mem_read(data, length))))
            uc.mem_write(names + 8, pack("<I", count + 1))
        elif name == "split_game_string":
            assert c == names
            capacity, length, data = unpack("<3I", uc.mem_read(a, 12))
            if capacity & 1:
                value = bytes(uc.mem_read(data, length))
            else:
                value = bytes(uc.mem_read(a + 1, (capacity & 255) // 2))
            observed.append((b, value))
        uc.reg_write(UC_ARM_REG_R0, result)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, import_call, begin=address, end=address) for address in lookup]
    for open_selection in (None, b"", b"Batman Callout,Office Chair",
                           "\n警卫, 经典版\n\nOffice Chair\n".encode(), b"x" * 4097):
        arm.mem_write(names, bytes(12))
        arm.reg_write(UC_ARM_REG_R0, pref)
        arm.reg_write(UC_ARM_REG_R1, 44)
        arm.reg_write(UC_ARM_REG_R2, names)
        arm.emu_start(base + MOD_SELECTION_HOOK, base + MOD_SELECTION_HOOK + 4, count=10000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + MOD_SELECTION_HOOK + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack
    assert observed == [(44, b"Old Guard"), (44, b""), (44, b"Batman Callout,Office Chair"),
                        (10, "警卫, 经典版".encode()), (10, b"Office Chair"), (44, b"Old Guard")]
    for hook in hooks:
        arm.hook_del(hook)
    print("The native mod loader uses the manager selection and falls back to legacy preferences if absent.")


def verify_script_paths(arm, base, app, stack, mod_fixtures):
    root, relative, result, storage, dirent = (app + i for i in (0x100, 0x200, 0x300, 0x400, 0x600))
    mod_root = b"/files/mods/test/"
    requested = mod_root + b"data/scripts/Batman.lua"
    path = b""
    listing = []
    next_entry = iter(())
    directories = {}
    exact = False
    lookup = {base + SPRITE_REPLACEMENT_IMPORTS[name]: name for name in
              ("concat_game_string", "assign_game_string", "disk_file_exists", "strlen", "strcmp", "strcasecmp",
               "strncmp", "opendir", "readdir", "closedir")}
    lookup[base + NATIVE_ATLAS_IMPORTS["copy_bytes"]] = "copy_bytes"

    def string_at(uc, ptr):
        return bytes(uc.mem_read(ptr, 256)).split(b"\0", 1)[0]

    def import_call(uc, address, _size, _data):
        nonlocal path, next_entry
        a, b, c = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2))
        name = lookup[address]
        returned = 0
        if name == "concat_game_string":
            assert (a, b, c) == (result, root, relative)
            path = requested
            uc.mem_write(storage, path + b"\0")
            uc.mem_write(result, pack("<3I", 65, len(path), storage))
        elif name == "assign_game_string":
            assert a == result
            path = bytes(uc.mem_read(b, c))
        elif name == "disk_file_exists":
            assert a == result
            returned = int(exact)
        elif name == "strlen":
            returned = len(string_at(uc, a))
        elif name == "strcmp":
            returned = int(string_at(uc, a) != string_at(uc, b))
        elif name == "strncmp":
            returned = int(string_at(uc, a)[:c] != string_at(uc, b)[:c])
        elif name == "strcasecmp":
            returned = int(string_at(uc, a).lower() != string_at(uc, b).lower())
        elif name == "copy_bytes":
            uc.mem_write(a, bytes(uc.mem_read(b, c)))
        elif name == "opendir":
            folder = string_at(uc, a).removeprefix(mod_root[:-1])
            assert not exact and folder in directories
            next_entry = iter(directories[folder])
            returned = 1
        elif name == "readdir":
            assert a == 1
            entry = next(next_entry, None)
            if entry:
                uc.mem_write(dirent + 19, entry + b"\0")
                returned = dirent
        elif name == "closedir":
            assert a == 1
        uc.reg_write(UC_ARM_REG_R0, returned)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, import_call, begin=address, end=address) for address in lookup]
    original = b"Sample.ogg"
    if mod_fixtures:
        fixture = PROJECT_ROOT / "fixtures/mods/mods_2010s_Chinese_style_Prison_Mod.zip"
        with ZipFile(fixture) as archive:
            sample = next(n for n in archive.namelist() if n.startswith("data/sounds/") and n.endswith(".ogg"))
            original = sample.split("/")[-1].encode()
            assert original.lower()[:-4] in archive.read("data/sounds.txt").lower()

    for relative_path, exact, directories, expected in (
        (b"data/scripts/Batman.lua", False, {b"": [b"data"], b"/data": [b"Scripts"],
         b"/data/Scripts": [b"readme.txt", b"batman.lua"]}, b"data/Scripts/batman.lua"),
        (b"data/scripts/Batman.lua", True, {}, b"data/scripts/Batman.lua"),
        (b"data/scripts/Batman.lua", False, {b"": [b"data"], b"/data": [b"Scripts", b"SCRIPTS"]},
         b"data/scripts/Batman.lua"),
        (b"data/scripts/Batman.lua", False, {b"": [b"data"], b"/data": [b"SCRIPTS", b"Scripts", b"scripts"],
         b"/data/scripts": [b"batman.lua", b"BATMAN.lua", b"Batman.lua"]}, b"data/scripts/Batman.lua"),
        (b"data/sounds/" + original.lower(), False, {b"": [b"Data"], b"/Data": [b"Sounds"],
         b"/Data/Sounds": [original]}, b"Data/Sounds/" + original),
        (b"data/palogo.png", False, {b"": [b"data"], b"/data": [b"PAlogo.png"]}, b"data/PAlogo.png"),
        (b"data/language/simplifiedchinese/d11.txt", False, {b"": [b"data"], b"/data": [b"Language"],
         b"/data/Language": [b"SimplifiedChinese"], b"/data/Language/SimplifiedChinese": [b"D11.TXT"]},
         b"data/Language/SimplifiedChinese/D11.TXT"),
        (b"data/objects.png", False, {b"": [b"data"], b"/data": [b"Objects.PNG"]}, b"data/Objects.PNG"),
        (b"data/../manifest.txt", False, {b"": [b"data"]}, b"data/../manifest.txt"),
        (b"manifest.txt", False, {}, b"manifest.txt"),
    ):
        arm.mem_write(relative, pack("<3I", 65, len(relative_path), relative + 12))
        arm.mem_write(relative + 12, relative_path + b"\0")
        arm.mem_write(root, pack("<3I", 65, len(mod_root), root + 12))
        arm.mem_write(root + 12, mod_root + b"\0")
        requested = mod_root + relative_path
        for hook in MOD_FILE_PATH_HOOKS:
            arm.reg_write(UC_ARM_REG_R0, result)
            arm.reg_write(UC_ARM_REG_R1, root)
            arm.reg_write(UC_ARM_REG_R2, relative)
            arm.emu_start(base + hook, base + hook + 4, count=10000)
            assert arm.reg_read(UC_ARM_REG_PC) == base + hook + 4
            assert arm.reg_read(UC_ARM_REG_SP) == stack
            assert path == mod_root + expected
    for hook in hooks:
        arm.hook_del(hook)
    print("Mod assets resolve case differences at each path component, preferring exact spelling and rejecting ambiguity.")


def verify_campaign_listing(arm, base, app, stack):
    filesystem, directory, pattern, paths, entries, mod_entries, mods, slot = (
        app + i for i in (0x100, 0x200, 0x300, 0x400, 0x500, 0x900, 0xD00, 0xF00)
    )
    chapter = b"data/campaign/riot/"
    stock = [chapter + b"riot.lua", chapter + b"cutscene.lua"]
    extra = chapter + b"new_script.lua"
    another = chapter + b"another.lua"
    listing = {b"/first/data/campaign/riot/": [b"riot.lua", b"new_script.lua"],
               b"/second/Data/Campaign/Riot/": [b"NEW_SCRIPT.lua", b"another.lua"]}
    folders = {
        b"/first": [b"data"], b"/first/data": [b"campaign"], b"/first/data/campaign": [b"riot"],
        b"/second": [b"Data"], b"/second/Data": [b"Campaign"], b"/second/Data/Campaign": [b"Riot"],
    }
    directory_entry = app + 0x1400
    folder_entries = iter(())

    def put(address, *values):
        arm.mem_write(address, pack(f"<{len(values)}I", *values))

    def words(address, count):
        return unpack(f"<{count}I", arm.mem_read(address, count * 4))

    def string_at(address):
        return bytes(arm.mem_read(address, 128)).partition(b"\0")[0]

    def game_string(address):
        flags, _, data = words(address, 3)
        return string_at(data if flags & 1 else address + 1)

    def store_string(address, storage, value):
        put(address, 65, len(value), storage)
        arm.mem_write(storage, value + b"\0")

    store_string(directory, directory + 16, chapter)
    store_string(pattern, pattern + 16, b"*.lua")
    for offset, root in zip((0, 108), (b"/first/", b"/second/")):
        store_string(mods + offset, mods + offset + 16, root)
    put(app, mods, 2, 2)
    put(slot, app)
    put(base + 0xED0200, slot)
    imports = {base + SPRITE_REPLACEMENT_IMPORTS[name]: name for name in
               ("list_archive", "list_directory", "destroy_file_paths", "strlen", "strcmp", "strncmp", "strcasecmp",
                "opendir", "readdir", "closedir")}
    imports[base + NATIVE_ATLAS_IMPORTS["copy_bytes"]] = "copy_bytes"
    imports[base + FAST_LIST_INSERT] = "insert"
    scanned = []

    def fill(out, start, values):
        put(out, start, 8, len(values))
        for i, value in enumerate(values):
            store_string(start + i * 12, start + 112 + i * 80, value)

    def import_call(uc, address, _size, _data):
        nonlocal folder_entries
        a, b, c, d = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3))
        name = imports[address]
        result = 0
        if name == "list_archive":
            assert (a, b, c, d) == (filesystem, directory, pattern, paths)
            assert words(uc.reg_read(UC_ARM_REG_SP), 2) == (1, 0)
            fill(d, entries, stock)
        elif name == "list_directory":
            assert game_string(b) == b"*.lua" and d == 1
            folder = game_string(a)
            scanned.append(folder)
            fill(c, mod_entries, [folder + n for n in listing[folder]])
        elif name == "opendir":
            folder_entries = iter(folders[string_at(a)])
            result = 1
        elif name == "readdir":
            assert a == 1
            entry = next(folder_entries, None)
            if entry:
                uc.mem_write(directory_entry + 19, entry + b"\0")
                result = directory_entry
        elif name == "closedir":
            assert a == 1
        elif name == "insert":
            assert a == paths and c == words(paths + 8, 1)[0]
            store_string(entries + c * 12, entries + 112 + c * 80, game_string(b))
            put(paths + 8, c + 1)
            result = c
        elif name == "strlen":
            result = len(string_at(a))
        elif name == "strcmp":
            result = int(string_at(a) != string_at(b))
        elif name == "strncmp":
            result = int(string_at(a)[:c] != string_at(b)[:c])
        elif name == "strcasecmp":
            result = int(string_at(a).lower() != string_at(b).lower())
        elif name == "copy_bytes":
            uc.mem_write(a, bytes(uc.mem_read(b, c)))
            result = a
        else:
            assert words(a, 1) == (mod_entries,)
        uc.reg_write(UC_ARM_REG_R0, result)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, import_call, begin=address, end=address) for address in imports]
    for register, value in zip((UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3),
                               (filesystem, directory, pattern, paths)):
        arm.reg_write(register, value)
    arm.reg_write(UC_ARM_REG_SP, stack)
    put(stack, 1, 0)
    arm.emu_start(base + SCRIPT_LIST_HOOK, base + SCRIPT_LIST_HOOK + 4, count=10000)
    assert arm.reg_read(UC_ARM_REG_PC) == base + SCRIPT_LIST_HOOK + 4
    assert arm.reg_read(UC_ARM_REG_SP) == stack
    assert scanned == list(listing)
    assert [game_string(entries + i * 12) for i in range(words(paths + 8, 1)[0])] == stock + [extra, another]
    for hook in hooks:
        arm.hook_del(hook)
    print("Campaign script discovery retains archive order and lists each new script once.")
