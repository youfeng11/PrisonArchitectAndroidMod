"""Event, job and prefab definitions across mod layers."""

from struct import pack, unpack

from unicorn import UC_HOOK_CODE
from unicorn.arm_const import (
    UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3,
    UC_ARM_REG_R6, UC_ARM_REG_R8, UC_ARM_REG_SP,
)

from patch_profile import (
    EVENTS_LOAD_HOOK, EVENT_ENTRY_HOOK, EVENT_OVERLAY, GRANT_PATHS_HOOK, JOB_ENTRY_HOOK, JOB_PATHS_HOOK,
    PREFAB_ENTRY_HOOK, PREFAB_PATHS_HOOK, FAST_LIST_INSERT, NATIVE_ATLAS_IMPORTS,
    SPRITE_REPLACEMENT_IMPORTS,
)


def verify_template_layers(arm, base, app, stack):
    mods_slot, table, records, source, entry, field, paths, array, owned, output = (
        app + n * 0x100 for n in range(1, 11)
    )
    overlays = base + EVENT_OVERLAY
    arm.mem_write(base + 0xED0200, pack("<I", mods_slot))
    arm.mem_write(mods_slot, pack("<I", app))
    original = b"data/events.txt"

    def set_string(at, value):
        assert len(value) <= 10
        arm.mem_write(at, (bytes([2 * len(value)]) + value).ljust(12, b"\0"))

    def game_string(at):
        flags, length, data = unpack("<3I", arm.mem_read(at, 12))
        return bytes(arm.mem_read(data, length)) if flags & 1 else bytes(arm.mem_read(at + 1, (flags & 255) // 2))

    def run(at, a, b, c=0, d=0):
        regs = (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3)
        for register, value in zip(regs, (a, b, c, d)):
            arm.reg_write(register, value)
        arm.reg_write(UC_ARM_REG_SP, stack)
        arm.emu_start(base + at, base + at + 4, count=10000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + at + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack
        return arm.reg_read(UC_ARM_REG_R0)

    imports = {base + SPRITE_REPLACEMENT_IMPORTS[n]: n for n in (
        "load_events", "destroy_file_paths", "append_event", "destroy_event", "initialise_event",
        "directory_data", "append_job", "append_prefab", "initialise_prefab", "strcmp"
    )}
    imports.update({base + NATIVE_ATLAS_IMPORTS[n]: n for n in (
        "get_mod_file_paths", "move_bytes", "copy_bytes", "new_array", "delete_array", "delete_object", "debug_log"
    )})
    imports[base + FAST_LIST_INSERT] = "fast_list_insert"
    calls = []
    mode = "events"
    active_paths = None
    prefab_calls = 0

    def intercepted(uc, at, _size, _data):
        nonlocal active_paths, prefab_calls
        a, b, c, d = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3))
        name = imports[at]
        result = 0
        if name == "get_mod_file_paths":
            if mode == "prefab":
                # list_prefab_files asks each layer for both prefab files.
                requested = game_string(b)
                assert d == 0 and a != app
                assert requested in (b"data/prefabs.txt", b"data/prefabs_dlc.txt")
                index = prefab_calls // 2
                prefab_calls += 1
                items = () if requested == b"data/prefabs.txt" else (b"ModADlc", b"ModBDlc")[index:index + 1]
                data, slots, used = unpack("<3I", uc.mem_read(c, 12))
                assert data == array and used + len(items) <= slots
                for item in items:
                    set_string(array + used * 12, item)
                    used += 1
                arm.mem_write(c + 8, pack("<I", used))
                active_paths = c
                uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))
                return
            assert a == app
            active_paths = c
            if mode == "events":
                assert d == 0 and game_string(b) == original
                items = (b"/a/events", b"/b/events")
            else:
                assert d == 1 and c == paths
                items = (b"ModA", b"ModB", b"Base")
            for i, item in enumerate(items):
                set_string(array + i * 12, item)
            arm.mem_write(c, pack("<3I", array, len(items), len(items)))
        elif name == "load_events":
            assert a == table
            calls.append((game_string(b), uc.mem_read(overlays, 1)[0]))
        elif name == "destroy_file_paths":
            assert a == active_paths
        elif name == "debug_log":
            message = bytes(uc.mem_read(a, 48)).partition(b"\0")[0]
            assert message.startswith((b"PATools events:", b"PATools jobs:", b"PATools prefabs:"))
        elif name == "directory_data":
            assert a == entry and game_string(b) == b"Name"
            result = field
        elif name == "strcmp":
            left, right = (bytes(uc.mem_read(p, 32)).partition(b"\0")[0] for p in (a, b))
            result = int(left != right)
        elif name in ("move_bytes", "copy_bytes"):
            uc.mem_write(a, bytes(uc.mem_read(b, c)))
        elif name == "fast_list_insert":
            data, slots, used = unpack("<3I", uc.mem_read(a, 12))
            assert data == array and used < slots
            uc.mem_write(data + used * 12, bytes(uc.mem_read(b, 12)))
            arm.mem_write(a + 8, pack("<I", used + 1))
            result = used
        elif name == "new_array":
            assert a == 8
            result = output
        elif name in ("append_event", "append_prefab", "append_job"):
            assert a == table and b == source
            calls.append((name, c))
            result = 2
        else:
            calls.append((name, a))
        uc.reg_write(UC_ARM_REG_R0, result)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    hooks = [arm.hook_add(UC_HOOK_CODE, intercepted, begin=at, end=at) for at in imports]
    arm.mem_write(source, pack("<3I", 33, len(original), source + 32))
    arm.mem_write(source + 32, original + b"\0")
    run(EVENTS_LOAD_HOOK, table, source)
    assert calls == [(original, 0), (b"/a/events", 1), (b"/b/events", 1)]
    assert arm.mem_read(overlays, 1) == b"\0"

    calls.clear()
    arm.mem_write(table, pack("<7I", 0, 2, records, owned, 2, 0, 0))
    arm.mem_write(owned, b"\1\1")
    set_string(records + 24, b"Other")
    set_string(records + 80 + 24, b"Override")
    arm.mem_write(field + 12, pack("<I", 4))
    set_string(field + 28, b"Override")
    arm.reg_write(UC_ARM_REG_R6, entry)
    arm.mem_write(overlays, b"\1")
    assert run(EVENT_ENTRY_HOOK, table, source) == 1
    assert calls == [("destroy_event", records + 80), ("initialise_event", records + 80)]
    set_string(field + 28, b"Added")
    assert run(EVENT_ENTRY_HOOK, table, source) == 2 and calls[-1][0] == "append_event"
    arm.mem_write(overlays, b"\0")

    mode = "base-first"
    run(JOB_PATHS_HOOK, app, source, paths, 1)
    assert [game_string(array + 12 * i) for i in range(3)] == [b"Base", b"ModA", b"ModB"]
    arm.mem_write(paths, pack("<3I", array, 8, 0))
    run(GRANT_PATHS_HOOK, app, source, paths, 1)
    assert [game_string(array + 12 * i) for i in range(3)] == [b"ModB", b"ModA", b"Base"], "grant priority"
    mode = "prefab"
    prefab_path = b"data/prefabs.txt"
    arm.mem_write(source, pack("<3I", 33, len(prefab_path), source + 32))
    arm.mem_write(source + 32, prefab_path + b"\0")
    arm.mem_write(paths, pack("<3I", array, 8, 0))
    run(PREFAB_PATHS_HOOK, app, source, paths, 1)
    assert [game_string(array + 12 * i) for i in range(3)] == [b"data/prefabs.txt", b"ModADlc", b"ModBDlc"]

    calls.clear()
    arm.mem_write(table, pack("<3I", records, 4, 2))
    set_string(records, b"First")
    set_string(records + 40, b"Override")
    arm.mem_write(records + 68, pack("<3I", owned, 2, 2))
    set_string(source, b"Override")
    job_settings = bytes(range(16))
    arm.mem_write(source + 12, job_settings + pack("<3I", entry, 4, 2))
    arm.mem_write(entry, pack("<2I", 10, 20))
    assert run(JOB_ENTRY_HOOK, table, source, 2) == 1
    assert arm.mem_read(records + 52, 28) == job_settings + pack("<3I", output, 2, 2)
    assert arm.mem_read(output, 8) == pack("<2I", 10, 20) and calls == [("delete_array", owned)]
    set_string(source, b"Added")
    assert run(JOB_ENTRY_HOOK, table, source, 2) == 2 and calls[-1][0] == "append_job"

    calls.clear()
    arm.mem_write(records + 56, b"\0" * 56)
    set_string(records + 56, b"Override")
    arm.mem_write(records + 56 + 36, pack("<I", owned))
    set_string(field + 28, b"Override")
    arm.reg_write(UC_ARM_REG_R8, entry)
    assert run(PREFAB_ENTRY_HOOK, table, source, 2) == 1
    assert calls == [("delete_array", owned), ("initialise_prefab", records + 56)]
    set_string(field + 28, b"Added")
    assert run(PREFAB_ENTRY_HOOK, table, source, 2) == 2 and calls[-1][0] == "append_prefab"

    for hook in hooks:
        arm.hook_del(hook)
    print("Events, jobs and prefabs preserve original indices when overridden and append new names.")
