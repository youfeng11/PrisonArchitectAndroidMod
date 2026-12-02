"""Audio extension matching, event layers and sample groups."""

from struct import pack, unpack

from unicorn import UC_HOOK_CODE
from unicorn.arm_const import (
    UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3,
    UC_ARM_REG_R7, UC_ARM_REG_SP,
)

from patch_profile import (
    NATIVE_ATLAS_IMPORTS, SOUND_EVENT_HOOK, SOUND_GROUP_HOOK, SOUND_PATHS_HOOKS,
    READER_EXTENSION_HOOKS, SOUND_EXTENSION_COMPARE_HOOKS, SPRITE_REPLACEMENT_IMPORTS,
)


def verify_sound_file_types(arm, base, app, stack):
    path, extension, expected = (app + n * 0x100 for n in range(1, 4))
    for hook in READER_EXTENSION_HOOKS:
        for candidate, suffix in (
            (b"/data/user/0/com.paradoxplaza.prisonarchitect/files/mods/sample.ogg", b".ogg"),
            (b"/mods/test.1/siren.close.WAV", b".WAV"),
            (b"/mods/test.1/sample", b""),
            (b"data/sounds/sample.wav", b".wav"),
        ):
            arm.mem_write(path, candidate + b"\0")
            arm.reg_write(UC_ARM_REG_R0, path)
            arm.reg_write(UC_ARM_REG_R1, ord("."))
            arm.reg_write(UC_ARM_REG_SP, stack)
            arm.emu_start(base + hook, base + hook + 4, count=1000)
            assert arm.reg_read(UC_ARM_REG_PC) == base + hook + 4
            result = path + len(candidate) - len(suffix) if suffix else 0
            assert arm.reg_read(UC_ARM_REG_R0) == result

    def compare(uc, address, _size, _data):
        a, b = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1))
        values = [bytes(uc.mem_read(p, 8)).partition(b"\0")[0].lower() for p in (a, b)]
        uc.reg_write(UC_ARM_REG_R0, int(values[0] != values[1]))
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    address = base + SPRITE_REPLACEMENT_IMPORTS["strcasecmp"]
    comparison = arm.hook_add(UC_HOOK_CODE, compare, begin=address, end=address)
    for hook, kind in zip(SOUND_EXTENSION_COMPARE_HOOKS, (b"wav", b"ogg")):
        arm.mem_write(expected, kind + b"\0")
        for actual, matches in ((kind.upper(), True), (b"mp3", False)):
            arm.mem_write(extension, b"\x06" + actual + b"\0")
            arm.reg_write(UC_ARM_REG_R0, extension)
            arm.reg_write(UC_ARM_REG_R1, expected)
            arm.reg_write(UC_ARM_REG_SP, stack)
            arm.emu_start(base + hook, base + hook + 4, count=100)
            assert arm.reg_read(UC_ARM_REG_PC) == base + hook + 4
            assert (arm.reg_read(UC_ARM_REG_R0) == 0) == matches
    arm.hook_del(comparison)
    print("Audio reader parses the basename extension on Android paths, ignoring case in the decoder.")


def verify_sound_definitions(arm, base, app, stack):
    paths, records, manager, values, existing, incoming = (app + n * 0x100 for n in range(1, 7))
    group, group_name = app + 0x700, app + 0x800
    stock_path = b"data/sounds.txt"
    layer_paths = (b"/mods/first/data/sounds.txt", b"/mods/second/data/sounds.txt", stock_path)
    cleared, removed, destroyed, freed = [], [], [], []
    found_group = 0

    def put(address, *values):
        arm.mem_write(address, pack(f"<{len(values)}I", *values))

    def words(address, n):
        return unpack(f"<{n}I", arm.mem_read(address, 4 * n))

    def string_at(address):
        return bytes(arm.mem_read(address, 80)).partition(b"\0")[0]

    def game_string(address):
        flags, _, data = words(address, 3)
        return string_at(data if flags & 1 else address + 1)

    lookups = {base + SPRITE_REPLACEMENT_IMPORTS[name]: name for name in
               ("strcmp", "strcasecmp", "clear_sound_event", "remove_sound_instance", "destroy_sound_instance",
                "find_sample_group", "create_sample_group", "destroy_sample_group")}
    lookups.update({base + NATIVE_ATLAS_IMPORTS[name]: name for name in
                    ("get_mod_file_paths", "move_bytes", "delete_object")})

    def import_call(uc, address, _size, _data):
        a, b, c, d = (uc.reg_read(reg) for reg in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3))
        name = lookups[address]
        result = 0
        if name == "strcmp":
            result = int(string_at(a) != string_at(b))
        elif name == "strcasecmp":
            result = int(string_at(a).lower() != string_at(b).lower())
        elif name == "get_mod_file_paths":
            assert c == paths and d == 1 and game_string(b) == stock_path
            put(paths, records, 3, 3)
            for i, path in enumerate(layer_paths):
                data = records + 40 + i * 50
                arm.mem_write(data, path + b"\0")
                put(records + i * 12, 49, len(path), data)
        elif name == "move_bytes":
            uc.mem_write(a, bytes(uc.mem_read(b, c)))
            result = a
        elif name == "clear_sound_event":
            cleared.append(a)
        elif name == "remove_sound_instance":
            head, tail, count, revision = words(a, 4)
            node = head
            for _ in range(b):
                node = words(node + 4, 1)[0]
            instance, next_node, previous = words(node, 3)
            if previous:
                put(previous + 4, next_node)
            if next_node:
                put(next_node + 8, previous)
            put(a, head if previous else next_node, tail if next_node else previous, count - 1, revision + 1)
            removed.append(instance)
        elif name in ("destroy_sound_instance", "destroy_sample_group"):
            destroyed.append(a)
        elif name == "delete_object":
            freed.append(a)
        else:
            assert a == manager and b == group_name
            result = found_group if name == "find_sample_group" else group
        uc.reg_write(UC_ARM_REG_R0, result)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    def run_hook(hook, *args):
        for reg, arg in zip((UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3), args):
            arm.reg_write(reg, arg)
        arm.reg_write(UC_ARM_REG_SP, stack)
        arm.emu_start(base + hook, base + hook + 4, count=10000)
        assert arm.reg_read(UC_ARM_REG_PC) == base + hook + 4
        assert arm.reg_read(UC_ARM_REG_SP) == stack

    hooks = [arm.hook_add(UC_HOOK_CODE, import_call, begin=address, end=address) for address in lookups]
    arm.mem_write(group_name, stock_path + b"\0")
    put(group_name + 32, 33, len(stock_path), group_name)
    for hook in SOUND_PATHS_HOOKS:
        run_hook(hook, app, group_name + 32, paths, 1)
        assert tuple(game_string(records + i * 12) for i in range(3)) == (stock_path, *layer_paths[:2])

    def event(address, offset, names):
        nodes = [app + offset + i * 32 for i in range(len(names))]
        for i, (node, name) in enumerate(zip(nodes, names)):
            arm.mem_write(node + 12, (bytes([len(name) * 2]) + name).ljust(12, b"\0"))
            put(node, node + 12, nodes[i + 1] if i + 1 < len(nodes) else 0, nodes[i - 1] if i else 0)
        put(address, nodes[0], nodes[-1], len(nodes), 0)
        return nodes

    base_nodes = event(existing, 0x900, [b"Place", b"Remove", b"PLACE"])
    mod_nodes = event(incoming, 0xA00, [b"place", b"Place", b"Use"])
    put(manager + 4, values)
    put(values + 4, existing)
    put(stack + 0x24, manager)
    put(stack + 8, paths)
    arm.reg_write(UC_ARM_REG_R7, 1)
    put(stack + 0x1c, 0)
    run_hook(SOUND_EVENT_HOOK, incoming)
    assert cleared == [incoming] and not removed
    put(stack + 0x1c, 1)
    run_hook(SOUND_EVENT_HOOK, incoming)
    assert removed == destroyed == freed == [base_nodes[0] + 12, base_nodes[2] + 12]
    assert words(existing, 4) == (base_nodes[1], mod_nodes[-1], 4, 3)
    assert words(base_nodes[1] + 4, 2) == (mod_nodes[0], 0)
    assert words(mod_nodes[0] + 4, 2) == (mod_nodes[1], base_nodes[1])
    assert words(incoming, 3) == (0, 0, 0)

    run_hook(SOUND_GROUP_HOOK, manager, group_name)
    assert arm.reg_read(UC_ARM_REG_R0) == group and group not in destroyed
    found_group = group
    run_hook(SOUND_GROUP_HOOK, manager, group_name)
    assert arm.reg_read(UC_ARM_REG_R0) == group and destroyed[-1] == group
    for hook in hooks:
        arm.hook_del(hook)
    print("Sound definitions load base first and preserve unrelated events and same-layer event instances.")
