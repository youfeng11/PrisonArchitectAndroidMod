"""Exercise the v49 cold-start mod hook with a relocated ARM image."""

from argparse import ArgumentParser
from io import BytesIO
from struct import pack
from zipfile import ZipFile

from elftools.elf.elffile import ELFFile
from unicorn import UC_ARCH_ARM, UC_HOOK_CODE, UC_MODE_ARM, Uc
from unicorn.arm_const import (
    UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0, UC_ARM_REG_R4, UC_ARM_REG_SP,
)

from patch_profile import (
    EVENTS_LOAD_HOOK, INITIALISE_MODS, INITIALISE_RENDERER, LIBRARY, LOAD_LANGUAGE_STRUCTURE,
    MOD_FILE_PATH_HOOKS, MOD_LANGUAGE_HOOK, MOD_SELECTION_HOOK, SUPPORTED_LOCALES_HOOK,
    READ_MOD_TYPES, SCRIPT_LIST_HOOK, SOUND_EVENT_HOOK, SOUND_SAMPLE_HOOK, READER_EXTENSION_HOOKS,
    SPRITE_REPLACEMENT_IMPORTS, STARTUP_MOD_HOOK, branch,
)
from mod_loading.asset_readers import verify_asset_readers
from mod_loading.language import (
    verify_font_priority, verify_chinese_resources, verify_chinese_picker, verify_language_layers,
)
from mod_loading.paths import verify_selection, verify_script_paths, verify_campaign_listing
from mod_loading.sound import verify_sound_file_types, verify_sound_definitions
from mod_loading.templates import verify_template_layers


def verify(apk, obb=None, mod_fixtures=True):
    with ZipFile(apk) as archive:
        elf = ELFFile(BytesIO(archive.read(LIBRARY)))
    base = 0x10000000
    app = 0x20000000
    renderer = app + 0x310
    stack = app + 0x3000
    arm = Uc(UC_ARCH_ARM, UC_MODE_ARM)
    segments = list(elf.iter_segments(type="PT_LOAD"))
    end = max(segment["p_vaddr"] + segment["p_memsz"] for segment in segments)
    arm.mem_map(base, (end + 4095) & ~4095)
    for segment in segments:
        arm.mem_write(base + segment["p_vaddr"], segment.data())
    arm.mem_map(app, 0x4000)
    arm.reg_write(UC_ARM_REG_R0, renderer)
    arm.reg_write(UC_ARM_REG_R4, app)
    arm.reg_write(UC_ARM_REG_SP, stack)
    calls = []

    def record_call(uc, address, _size, _data):
        calls.append((address - base, uc.reg_read(UC_ARM_REG_R0)))
        assert uc.reg_read(UC_ARM_REG_SP) % 8 == 0
        uc.reg_write(UC_ARM_REG_R0, 0)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    for target in (READ_MOD_TYPES, INITIALISE_MODS, INITIALISE_RENDERER):
        arm.hook_add(UC_HOOK_CODE, record_call, begin=base + target, end=base + target)
    resume = base + STARTUP_MOD_HOOK + 4
    arm.emu_start(base + STARTUP_MOD_HOOK, resume, count=200)
    assert calls == [(READ_MOD_TYPES, app), (INITIALISE_MODS, app), (INITIALISE_RENDERER, renderer)]
    assert arm.reg_read(UC_ARM_REG_PC) == resume
    assert arm.reg_read(UC_ARM_REG_SP) == stack
    if arm.mem_read(base + MOD_SELECTION_HOOK, 4) != pack("<I", branch(
        MOD_SELECTION_HOOK, SPRITE_REPLACEMENT_IMPORTS["split_game_string"], True
    )):
        verify_selection(arm, base, app, stack)
    if arm.mem_read(base + MOD_FILE_PATH_HOOKS[0], 4) != pack("<I", branch(
        MOD_FILE_PATH_HOOKS[0], SPRITE_REPLACEMENT_IMPORTS["concat_game_string"], True
    )):
        verify_script_paths(arm, base, app, stack, mod_fixtures)
    verify_font_priority(arm, base, app, stack)
    if mod_fixtures and arm.mem_read(base + SOUND_SAMPLE_HOOK, 4) != pack("<I", branch(
        SOUND_SAMPLE_HOOK, SPRITE_REPLACEMENT_IMPORTS["get_binary_reader"], True
    )):
        verify_asset_readers(arm, base, app, stack)
    if arm.mem_read(base + READER_EXTENSION_HOOKS[0], 4) != pack("<I", branch(
        READER_EXTENSION_HOOKS[0], 0x3B4668, True
    )):
        verify_sound_file_types(arm, base, app, stack)
    if arm.mem_read(base + SCRIPT_LIST_HOOK, 4) != pack("<I", branch(
        SCRIPT_LIST_HOOK, SPRITE_REPLACEMENT_IMPORTS["list_archive"], True
    )):
        verify_campaign_listing(arm, base, app, stack)
    if mod_fixtures and arm.mem_read(base + MOD_LANGUAGE_HOOK, 4) != pack("<I", branch(
        MOD_LANGUAGE_HOOK, LOAD_LANGUAGE_STRUCTURE, True
    )):
        verify_language_layers(arm, base, app, stack)
    has_chinese_picker = arm.mem_read(base + SUPPORTED_LOCALES_HOOK, 4) != pack("<I", branch(
        SUPPORTED_LOCALES_HOOK, SPRITE_REPLACEMENT_IMPORTS["set_supported_locales"], True
    ))
    if obb is not None:
        assert has_chinese_picker, "The APK is missing the Simplified Chinese picker entry."
        verify_chinese_resources(obb)
    if has_chinese_picker:
        verify_chinese_picker(arm, base, app, stack)
    if arm.mem_read(base + SOUND_EVENT_HOOK, 4) != pack("<I", branch(
        SOUND_EVENT_HOOK, SPRITE_REPLACEMENT_IMPORTS["clear_sound_event"], True
    )):
        verify_sound_definitions(arm, base, app, stack)
    if arm.mem_read(base + EVENTS_LOAD_HOOK, 4) != pack("<I", branch(
        EVENTS_LOAD_HOOK, SPRITE_REPLACEMENT_IMPORTS["load_events"], True
    )):
        verify_template_layers(arm, base, app, stack)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--obb", help="Require the Chinese picker and check its assets in this OBB.")
    parser.add_argument("--no-mod-fixtures", action="store_true", help="Skip checks using local third-party mod ZIPs.")
    args = parser.parse_args()
    verify(args.apk, args.obb, mod_fixtures=not args.no_mod_fixtures)
    print("The relocated ARM startup hook calls both native mod routines before the renderer.")
