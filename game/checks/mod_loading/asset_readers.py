"""Resource lookup through the native mod asset readers."""

from struct import pack, unpack
from zipfile import ZipFile

from unicorn import UC_HOOK_CODE
from unicorn.arm_const import (
    UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3,
    UC_ARM_REG_SP,
)

from patch_profile import (
    BIOGRAPHY_READER_HOOK, CAMPAIGN_MAP_READER_HOOKS, DIALOG_READER_HOOK, DSP_EFFECTS_READER_HOOK,
    FRAGMENT_SHADER_READER_HOOK, GALLERY_IMAGE_HOOK, IMAGE_READER_HOOK,
    PRISONER_RECORDS_READER_HOOK, VERTEX_SHADER_READER_HOOK, NATIVE_ATLAS_IMPORTS,
    SCRIPT_READER_HOOKS, SOUND_SAMPLE_HOOK, SPRITE_REPLACEMENT_IMPORTS, branch,
)
from support.paths import PROJECT_ROOT


def verify_asset_readers(arm, base, app, stack):
    path, filesystem, paths, slot, reader = (app + i for i in (0x100, 0x200, 0x300, 0x700, 0xf00))
    requested = b"data/sounds/sample.ogg"
    arm.mem_write(path, pack("<3I", 33, len(requested), path + 12))
    arm.mem_write(path + 12, requested + b"\0")
    arm.mem_write(base + 0xED0200, pack("<I", slot))
    lookups = {
        **{base + SPRITE_REPLACEMENT_IMPORTS[name]: name for name in
           ("get_binary_reader", "get_text_reader", "destroy_file_paths", "strlen", "strcmp", "strncmp",
            "strcasecmp", "memcmp", "fopen", "fread", "fclose")},
        **{base + NATIVE_ATLAS_IMPORTS[name]: name for name in ("get_mod_file_paths", "copy_bytes", "debug_log")},
    }
    attempts = []
    searched = []
    reachable = set()
    palette_files = {}
    opened_palette = None
    gallery_reads = None
    gallery_headers_read = set()
    active = 0
    destroyed = 0
    archive_search = 1
    mod_records = app + 0x1100
    prefixes = (b"/older/", b"/newer/")
    arm.mem_write(app, pack("<3I", mod_records, 2, 2))

    def string_at(address):
        return bytes(arm.mem_read(address, 128)).partition(b"\0")[0]

    def game_string(address):
        flag, _, data = unpack("<3I", arm.mem_read(address, 12))
        return string_at(data if flag & 1 else address + 1)

    def import_call(uc, address, _size, _data):
        nonlocal destroyed, opened_palette
        a, b, c, d = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3))
        name = lookups[address]
        result = 0
        if name == "get_mod_file_paths":
            assert active == app and d == 0
            searched.append(game_string(b))
            if a == active:
                roots = prefixes
            else:
                item, capacity, count = unpack("<3I", uc.mem_read(a, 12))
                assert (capacity, count) == (1, 1) and item in (mod_records, mod_records + 108)
                roots = (prefixes[(item - mod_records) // 108],)
            entries = [prefix + searched[-1] for prefix in roots]
            uc.mem_write(c, pack("<3I", paths, len(entries), len(entries)))
            for i, entry in enumerate(entries):
                data = paths + 32 + i * 64
                uc.mem_write(paths + i * 12, pack("<3I", 65, len(entry), data))
                uc.mem_write(data, entry + b"\0")
        elif name in ("get_binary_reader", "get_text_reader"):
            assert a == filesystem
            sample = game_string(b)
            assert c == (archive_search if sample == requested else 0)
            attempts.append(sample)
            result = reader if sample in reachable else 0
        elif name == "destroy_file_paths":
            destroyed += 1
        elif name == "strlen":
            result = len(string_at(a))
        elif name == "strcmp":
            result = int(string_at(a) != string_at(b))
        elif name == "strcasecmp":
            result = int(string_at(a).lower() != string_at(b).lower())
        elif name == "strncmp":
            result = int(string_at(a)[:c] != string_at(b)[:c])
        elif name == "memcmp":
            result = int(uc.mem_read(a, c) != uc.mem_read(b, c))
        elif name == "fopen":
            assert opened_palette is None and string_at(b) == b"rb"
            filename = string_at(a)
            if gallery_reads is not None:
                gallery_reads.append(filename)
            if gallery_reads is not None and filename in reachable and (
                filename not in palette_files or filename in gallery_headers_read
            ):
                result = reader
            else:
                opened_palette = palette_files.get(filename)
                if gallery_reads is not None:
                    gallery_headers_read.add(filename)
                result = slot if opened_palette is not None else 0
        elif name == "fread":
            assert b == 1 and c == 24 and d == slot and opened_palette is not None
            uc.mem_write(a, opened_palette[:c])
            result = len(opened_palette[:c])
        elif name == "fclose":
            assert a == slot and opened_palette is not None
            opened_palette = None
        elif name == "debug_log":
            assert string_at(a) == b"PATools image: %s\n" and string_at(b) in palette_files
        else:
            uc.mem_write(a, bytes(uc.mem_read(b, c)))
            result = a
        uc.reg_write(UC_ARM_REG_R0, result)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, import_call, begin=address, end=address) for address in lookups]

    def verify_lookup(hook, expected, queries):
        nonlocal destroyed
        attempts.clear()
        searched.clear()
        destroyed = 0
        arm.mem_write(slot, pack("<I", active))
        for register, value in zip((UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2),
                                   (filesystem, path, archive_search)):
            arm.reg_write(register, value)
        arm.reg_write(UC_ARM_REG_SP, stack)
        arm.emu_start(base + hook, base + hook + 4, count=10000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + hook + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack
        assert arm.reg_read(UC_ARM_REG_R0) == reader
        assert attempts == expected and searched == queries and destroyed == len(queries)

    wav = requested[:-4] + b".wav"
    newer_ogg, older_ogg = [prefix + requested for prefix in reversed(prefixes)]
    newer_wav, older_wav = [prefix + wav for prefix in reversed(prefixes)]
    all_mod_paths = [newer_ogg, newer_wav, older_ogg, older_wav]
    all_queries = [requested, wav, requested, wav]
    for active, reachable, expected, queries in (
        (app, {newer_ogg, newer_wav}, all_mod_paths[:1], all_queries[:1]),
        (app, {newer_wav, older_ogg}, all_mod_paths[:2], all_queries[:2]),
        (app, {older_wav}, all_mod_paths, all_queries),
        (app, {requested}, all_mod_paths + [requested], all_queries),
        (0, {requested}, [requested], []),
    ):
        verify_lookup(SOUND_SAMPLE_HOOK, expected, queries)
    print("Sound samples honor mod priority across formats and prefer OGG within a single mod.")

    root = PROJECT_ROOT
    stock = next((root / "com.paradoxplaza.prisonarchitect").glob("*.obb"))
    with ZipFile(stock) as archive, ZipFile(root / "fixtures/mods/mods_2010s_Chinese_style_Prison_Mod.zip") as fixture:
        stock_paths = set(archive.namelist())
        changed_files = [next(n for n in fixture.namelist()
                              if n.startswith("data/campaign/") and n.endswith(ext) and n in stock_paths
                              and fixture.getinfo(n).CRC != archive.getinfo(n).CRC)
                         for ext in (".lua", ".prison")]
        images = [next(n for n in fixture.namelist()
                       if n.startswith(prefix) and n.endswith(".png") and n in stock_paths
                       and fixture.getinfo(n).CRC != archive.getinfo(n).CRC)
                  for prefix in ("data/campaign/", "data/advisers/")]
        clothing = "data/clothes.png"
        skin = "data/skin.png"
        assert fixture.getinfo(clothing).CRC != archive.getinfo(clothing).CRC
        palette_headers = {clothing: fixture.read(clothing)[:24], skin: archive.read(skin)[:24]}
        logo = "data/PAlogo.png"
        assert fixture.getinfo(logo).CRC != archive.getinfo(logo).CRC
        logo_header = fixture.read(logo)[:24]
        photo = "data/polaroids/canteen.png"
        standalone = "data/clipboard.png"
        photo_header = archive.read(photo)[:24]
        standalone_header = archive.read(standalone)[:24]
        bmp = "data/papersheet.bmp"
        assert archive.read(bmp)[:2] == b"BM"

    def check_override(hook, changed_path, original_flag, unrelated=None):
        nonlocal active, archive_search, reachable, requested
        archive_search = original_flag
        requested = changed_path.encode()
        arm.mem_write(path, pack("<3I", 97, len(requested), path + 12))
        arm.mem_write(path + 12, requested + b"\0")
        active = app
        mod_candidates = [b"/newer/" + requested, b"/older/" + requested]
        reachable = {mod_candidates[0]}
        verify_lookup(hook, mod_candidates[:1], [requested])
        reachable = {mod_candidates[1]}
        verify_lookup(hook, mod_candidates, [requested])
        reachable = {requested}
        verify_lookup(hook, mod_candidates + [requested], [requested])
        active = 0
        verify_lookup(hook, [requested], [])
        if unrelated is None:
            return
        active = app
        requested = unrelated
        arm.mem_write(path, pack("<3I", 97, len(requested), path + 12))
        arm.mem_write(path + 12, requested + b"\0")
        reachable = {requested}
        verify_lookup(hook, [requested], [])

    script_cases = (*((hook, flag, changed_files[0]) for hook, flag in zip(SCRIPT_READER_HOOKS, (1, 0))),
                    *((hook, 1, changed_files[1]) for hook in CAMPAIGN_MAP_READER_HOOKS))
    for hook, flag, changed_path in script_cases:
        if arm.mem_read(base + hook, 4) != pack("<I", branch(
            hook, SPRITE_REPLACEMENT_IMPORTS["get_text_reader"], True
        )):
            check_override(hook, changed_path, flag, b"/installed/mod/data/scripts/Guard.lua")
    print("Campaign script and map overrides follow mod priority and use the archive when absent.")
    for hook, path_name, flag in (
        (BIOGRAPHY_READER_HOOK, "data/biographies.txt", 1),
        (DSP_EFFECTS_READER_HOOK, "data/dsp-effects.txt", 1),
        (DIALOG_READER_HOOK, "data/dialogs/biography.txt", 1),
    ):
        assert path_name in stock_paths
        check_override(hook, path_name, flag)
    print("Prisoner biographies, DSP definitions and dialog layouts use the last available enabled mod or the original file.")
    for hook, shader in (
        (VERTEX_SHADER_READER_HOOK, "data/shaders/gles/lightmap.vs"),
        (FRAGMENT_SHADER_READER_HOOK, "data/shaders/gles/lightmap.fs"),
    ):
        assert shader in stock_paths
        check_override(hook, shader, 1)
    print("GLES vertex and fragment shader readers use mod priority and fall back to the archive.")
    if arm.mem_read(base + PRISONER_RECORDS_READER_HOOK, 4) != pack("<I", branch(
        PRISONER_RECORDS_READER_HOOK, SPRITE_REPLACEMENT_IMPORTS["get_text_reader"], True
    )):
        assert "data/names_in_the_game.txt" in stock_paths
        check_override(PRISONER_RECORDS_READER_HOOK, "data/names_in_the_game.txt", 0)
        print("Named prisoner records use mod priority and retain the original lookup when no mod supplies them.")
    if arm.mem_read(base + IMAGE_READER_HOOK, 4) != pack("<I", branch(
        IMAGE_READER_HOOK, SPRITE_REPLACEMENT_IMPORTS["get_binary_reader"], True
    )):
        for image in (*images, photo, bmp):
            check_override(IMAGE_READER_HOOK, image, 1, b"data/tablet/composite.csimage")
        requested = b"data/campaign/riot/snapshot.bmp"
        arm.mem_write(path, pack("<3I", 97, len(requested), path + 12))
        arm.mem_write(path + 12, requested + b"\0")
        reachable = {requested}
        verify_lookup(IMAGE_READER_HOOK, [requested], [])
        print("Campaign and adviser PNGs can override archive images through the original image loader.")
        for filename, header, invalid_width in (
            *((name, header, 1) for name, header in palette_headers.items()),
            ("data/palogo.png", logo_header, 0),
            (standalone, standalone_header, 0),
        ):
            requested = filename.encode()
            arm.mem_write(path, pack("<3I", 97, len(requested), path + 12))
            arm.mem_write(path + 12, requested + b"\0")
            newer, older = (prefix + requested for prefix in reversed(prefixes))
            reachable = {newer, older, requested}
            palette_files = {newer: header, older: header}
            verify_lookup(IMAGE_READER_HOOK, [newer], [requested])
            palette_files[newer] = header[:16] + pack(">2I", invalid_width, 128)
            verify_lookup(IMAGE_READER_HOOK, [older], [requested])
            palette_files[older] = b"truncated"
            verify_lookup(IMAGE_READER_HOOK, [requested], [requested])
            palette_files = {}
            verify_lookup(IMAGE_READER_HOOK, [requested], [requested])
        print("Standalone PNGs and palettes use mod priority and skip missing or invalid PNG headers.")

    encoded_photo = photo.encode()
    newer_photo, older_photo = (prefix + encoded_photo for prefix in reversed(prefixes))
    mode = app + 0x1200
    arm.mem_write(mode, b"rb\0")
    for filename, enabled, headers, expected, queries in (
        (encoded_photo, app, {newer_photo: photo_header}, [newer_photo, newer_photo], [encoded_photo]),
        (encoded_photo.removeprefix(b"data/"), app, {older_photo: photo_header, newer_photo: b"bad"},
         [newer_photo, older_photo, older_photo], [encoded_photo]),
        (encoded_photo, app, {}, [newer_photo, older_photo, encoded_photo], [encoded_photo]),
        (encoded_photo, 0, {}, [encoded_photo], []),
        (b"saves/polaroids/canteen.png", app, {}, [b"saves/polaroids/canteen.png"], []),
    ):
        active = enabled
        palette_files = headers
        reachable = {expected[-1]}
        gallery_reads = []
        gallery_headers_read.clear()
        searched.clear()
        destroyed = 0
        arm.mem_write(slot, pack("<I", active))
        arm.mem_write(path, filename + b"\0")
        for reg, value in ((UC_ARM_REG_R0, path), (UC_ARM_REG_R1, mode), (UC_ARM_REG_SP, stack)):
            arm.reg_write(reg, value)
        arm.emu_start(base + GALLERY_IMAGE_HOOK, base + GALLERY_IMAGE_HOOK + 4, count=20000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + GALLERY_IMAGE_HOOK + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack
        assert arm.reg_read(UC_ARM_REG_R0) == reader
        assert gallery_reads == expected and searched == queries and destroyed == len(queries)
    print("Standalone interface images and packaged Polaroids accept mod textures, with original save paths retained.")
    for hook in hooks:
        arm.hook_del(hook)
