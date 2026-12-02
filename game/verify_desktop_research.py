"""Exercise the retained desktop research entry with the actual v49 ARM code."""

from argparse import ArgumentParser
from io import BytesIO
from struct import pack, unpack, unpack_from
from zipfile import ZipFile

from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm_const import (
    UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3, UC_ARM_REG_R5, UC_ARM_REG_R10,
    UC_ARM_REG_SP, UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_C1_C0_2, UC_ARM_REG_FPEXC,
)
from verify_native_production import definitions
from patch_profile import (LIBRARY, DESKTOP_RESEARCH_OPEN, DESKTOP_RESEARCH_OPEN_HOOK,
                           DESKTOP_RESEARCH_CANVAS_HOOK, DESKTOP_RESEARCH_COMPONENT_HOOK,
                           DESKTOP_RESEARCH_UPDATE_HOOK, DESKTOP_RESEARCH_RENDER_HOOKS,
                           DESKTOP_RESEARCH_CLOSE_HOOK, DESKTOP_RESEARCH_IMPORTS,
                           DESKTOP_RESEARCH_CONTROLS_STATE, DESKTOP_RESEARCH_TOUCH_HOOKS,
                           DESKTOP_RESEARCH_ENABLE_TOUCH_HOOK, DESKTOP_RESEARCH_HIDE_HOOK,
                           DESKTOP_RESEARCH_TOOLTIP_HOOKS, DESKTOP_RESEARCH_TOOLTIP_POSITION_HOOK,
                           branch)

BASE, ARENA = 0x10000000, 0x20000000
STACK, STOP, APP, WORLD, TAB = (ARENA + n for n in (0x8000, 0x9000, 0x10000, 0x12000, 0x15000))


def verify(apk, obb, mod_archives):
    with ZipFile(apk) as archive:
        elf = ELFFile(BytesIO(archive.read(LIBRARY)))
    symbols = list(elf.get_section_by_name('.dynsym').iter_symbols())
    by_name = {s.name: s['st_value'] for s in symbols}
    arm = Uc(UC_ARCH_ARM, UC_MODE_ARM)
    segments = list(elf.iter_segments(type='PT_LOAD'))
    end = max(s['p_vaddr'] + s['p_memsz'] for s in segments)
    arm.mem_map(BASE, (end + 4095) & ~4095)
    for segment in segments:
        arm.mem_write(BASE + segment['p_vaddr'], segment.data())
    arm.mem_map(ARENA, 0x100000)
    arm.reg_write(UC_ARM_REG_C1_C0_2, 0xF << 20)
    arm.reg_write(UC_ARM_REG_FPEXC, 0x40000000)

    def put(address, *values):
        arm.mem_write(address, pack('<'+'I'*len(values), *values))

    def word(address):
        return unpack_from('<I', arm.mem_read(address, 4))[0]

    # Apply loader relocations so GOT accesses use the same globals as a process.
    rel = elf.get_section_by_name('.rel.dyn')
    for item in rel.iter_relocations():
        at, kind = BASE + item['r_offset'], item['r_info_type']
        if kind == 23: put(at, word(at) + BASE)
        elif kind in (2, 21) and item['r_info_sym']:
            symbol = symbols[item['r_info_sym']]
            if symbol['st_shndx'] != 'SHN_UNDEF': put(at, BASE + symbol['st_value'])
    plt = elf.get_section_by_name('.plt')
    imports = {BASE + plt['sh_addr'] + 20 + 12*i: symbols[r['r_info_sym']].name
               for i, r in enumerate(elf.get_section_by_name('.rel.plt').iter_relocations())}
    imports.update({BASE + address: name for name, address in DESKTOP_RESEARCH_IMPORTS.items()
                    if name != 'desktop_open_research'})
    imports[BASE + 0x4621B4] = 'mobile-hide-prologue'
    aliases = {'_ZN12ChilliSource6Widget18GetWidgetRecursiveERKNSt6__ndk112basic_stringIcNS1_11char_traitsIcEENS1_9allocatorIcEEEE': 'widget_child',
               '_ZNSt6__ndk119__shared_weak_count16__release_sharedEv': 'release_widget_reference'}
    imports = {address: aliases.get(name, name) for address, name in imports.items()}

    calls, windows = [], []
    heap = ARENA + 0x20000
    research_count, unlocked = 38, True
    items, sizes = {}, []
    component_calls = []
    tooltip_rows = []
    screen, mobile_root, background, button = (ARENA + n for n in (0x60000, 0x61000, 0x62000, 0x63000))
    children_buffer = ARENA + 0x64000
    child_lookups, visibility = [], []
    mobile_widgets = {'Background': background, 'CloseButton': button}
    widget_enabled, window_exists = True, False
    dragged = []

    def string(address):
        return bytes(arm.mem_read(address, 128)).partition(b'\0')[0].decode()

    def intercept(uc, address, _size, _data):
        nonlocal heap, window_exists
        name = imports.get(address)
        if not name: return
        a, b, c = (uc.reg_read(r) for r in (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2))
        result = 0
        if name == '_ZN14ResearchSystem24IsResearchedAndActivatedEi':
            assert (a, b) == (WORLD + 0xCB4, 1)
            result = int(unlocked)
        elif name == 'research_item_count': result = len(items) + 1
        elif name == 'research_item': result = items[a]
        elif name == 'original_canvas_size':
            sizes.append((a, *unpack('<ff', pack('<II', b, c))))
        elif name == 'original_popup_style':
            assert a == 2
            result = ARENA + 0x6B000
            put(result, 0xFFFFFFFF, bits(16))
        elif name in ('desktop_widget_centre', 'desktop_widget_size'):
            assert b == button
            # Coordinates from the tablet canvas use a bottom-left origin.
            pair = (900, 45) if name == 'desktop_widget_centre' else (160, 60)
            put(a, *(bits(v) for v in pair))
        elif name == 'original_text_part_width':
            assert c == bits(16)
            part = bytes(uc.mem_read(word(b), 4 * word(b + 4))).decode('utf-32-le')
            result = bits(sum(12 if ord(char) >= 0x3000 else 6 for char in part))
        elif name in ('original_popup_line', 'original_popup_lines'):
            assert c == 2
            count, chars = ((word(b + 4), word(b + 8)) if word(b) & 1
                            else ((word(b) & 0xff) >> 1, b + 4))
            tooltip_rows.append((name, bytes(uc.mem_read(chars, 4 * count)).decode('utf-32-le')))
        elif name == 'original_popup_blank': tooltip_rows.append((name, ''))
        elif name == 'strlen': result = len(string(a))
        elif name == 'strcmp':
            result = int(string(a) != string(b))
        elif name == 'original_dialog_render_event': component_calls.append('original')
        elif name == 'close_research_tooltip': component_calls.append('close-tooltip')
        elif name == 'desktop_widget_enabled': result = int(widget_enabled)
        elif name == 'desktop_window_id': result = 7 if window_exists else 0xFFFFFFFF
        elif name == 'desktop_dialog_render': component_calls.append('render')
        elif name == 'desktop_close_window_id': component_calls.append('close-window-id')
        elif name == 'desktop_mobile_show':
            assert a == screen; component_calls.append('show-mobile')
        elif name == 'desktop_widget_draw':
            assert (a, b) == (button, ARENA + 0x68000); component_calls.append('draw-mobile-button')
        elif name == 'desktop_widget_children':
            # Native vector<shared_ptr<Widget>>, including unrelated content.
            assert b in (mobile_root, background)
            nodes = (background, ARENA + 0x65000) if b == mobile_root else (button, ARENA + 0x66000)
            put(children_buffer, nodes[0], 0, nodes[1], 0)
            put(a, children_buffer, children_buffer + 16, children_buffer + 16)
        elif name in ('desktop_widget_visible', 'desktop_widget_input'):
            visibility.append((name, a, b))
        elif name == 'widget_child':
            key = string(word(c + 8)); child_lookups.append(key)
            put(a, mobile_widgets.get(key, 0), 0)
        elif name == 'release_widget_reference': pass
        elif name == 'desktop_touch_consumption': component_calls.append('consume-tablet-input')
        elif name == 'desktop_enable_touch': component_calls.append(('enable-touch', b))
        elif name == 'mobile-hide-prologue':
            # The trampoline executes the displaced six-register push first.
            stack = uc.reg_read(UC_ARM_REG_SP)
            result_pc = word(stack + 20)
            uc.reg_write(UC_ARM_REG_SP, stack + 24)
            component_calls.append('hide-mobile')
            uc.reg_write(UC_ARM_REG_PC, result_pc); return
        elif name == '_ZN15DialogComponent10InputEventEP16DialogInputEvent': pass
        elif name == '_ZN13DialogManager9GetWindowEi': result = window
        elif name == '_ZN12DialogWindow12GetComponentEi':
            result = ARENA + (0x1E000 if b == 11 else 0x1E100)
        elif name == '_ZN9ScrollBar18ChangeCurrentValueEi':
            dragged.append((a, b if b < 0x80000000 else b - 0x100000000))
        elif name == '_ZN9Interface14ClearSelectionEv': calls.append('clear-selection')
        elif name in ('_ZN9Interface10SelectModeEibb', 'desktop_select_mode'):
            assert (a, c, uc.reg_read(UC_ARM_REG_R3)) == (APP + 0x5D8, 1, 0)
            if b == 12: calls.append('research-mode')
            elif b == 0: component_calls.append('restore-mode')
            else: raise AssertionError(b)
        elif name == '_ZN13RichTextPopup10ClosePopupEv': calls.append('close-tooltip')
        elif name in ('_Znwj', '_Znaj'):
            result, heap = heap, heap + ((a + 15) & ~15)
        elif name == '_ZN12DialogWindowC2Ev':
            arm.mem_write(a, b'\0' * 0x70)
        elif name == '_ZN14ResearchSystem24NumResearchItemsExtendedEv': result = research_count
        elif name == '_ZN14ResearchWindowC1Ev':
            # Run the constructor rather than simulating its state.
            uc.reg_write(UC_ARM_REG_PC, BASE + by_name[name]); return
        elif name == '_ZN11SoundSystem12TriggerEventEPKcS1_':
            calls.append(('sound', string(b), string(c)))
            result = 123
        elif name == '_ZN13DialogManager14RegisterWindowEP12DialogWindowS1_':
            assert c == 0 and word(b + 0x88) == research_count
            assert word(b + 0x7C) == 0x3F800000 and uc.mem_read(b + 0x70, 1) == b'\0'
            assert all(word(word(b + 0x80) + i * 4) == 0xFFFFFFFF for i in range(research_count))
            windows.append(b); calls.append('register-window')
        elif name == '_ZN12DialogWindow8MaximiseEv':
            assert a == windows[-1]; calls.append('maximize')
        elif name == '_ZN12DialogWindow10CentraliseEv':
            assert a == windows[-1]; calls.append('center')
        elif name == '__stack_chk_fail': raise AssertionError('Stack protector failed')
        elif name in ('_ZdaPv', '_ZdlPv'): pass
        elif name.startswith('_Z11AppDebugOut'): pass
        else: raise AssertionError('Unexpected import: '+name)
        uc.reg_write(UC_ARM_REG_R0, result)
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))

    for address in imports:
        arm.hook_add(UC_HOOK_CODE, intercept, begin=address, end=address)
    put(BASE + by_name['g_app'], APP)
    put(APP + 0xE0, WORLD)
    assert word(BASE + DESKTOP_RESEARCH_OPEN_HOOK) != branch(DESKTOP_RESEARCH_OPEN_HOOK, DESKTOP_RESEARCH_OPEN)
    put(TAB + 0x1C, screen)
    put(screen + 8, mobile_root)
    put(APP + 0x768, ARENA + 0x67000)
    put(ARENA + 0x67000 + 0x38, ARENA + 0x68000)
    entry = BASE + by_name['_ZN23BureaucracyTabPanelItem24TryShowBureaucracyScreenEv']
    for unlocked in (False, True):
        calls.clear(); windows.clear()
        arm.reg_write(UC_ARM_REG_R0, TAB)
        arm.reg_write(UC_ARM_REG_SP, STACK)
        arm.reg_write(UC_ARM_REG_LR, STOP)
        arm.emu_start(entry, STOP, count=100000)
        assert arm.reg_read(UC_ARM_REG_PC) == STOP and arm.reg_read(UC_ARM_REG_SP) == STACK
        assert len(windows) == int(unlocked)
        if unlocked:
            assert calls[:3] == ['clear-selection', 'research-mode', 'close-tooltip']
            assert calls[-3:] == ['register-window', 'maximize', 'center']
            assert child_lookups == ['Background', 'CloseButton']
            assert component_calls == ['show-mobile']
            assert visibility == [(kind, node, 0) for node in (ARENA+0x65000, ARENA+0x66000)
                                  for kind in ('desktop_widget_visible', 'desktop_widget_input')]
            assert word(BASE + DESKTOP_RESEARCH_CONTROLS_STATE) == screen
            assert word(BASE + DESKTOP_RESEARCH_CONTROLS_STATE + 4) == button
        else: assert not calls

    def bits(value): return unpack('<I', pack('<f', value))[0]

    canvas, window = ARENA + 0x16000, ARENA + 0x17000
    unset = -2147483648
    scenarios = [
        ((1300, 750), 1.0, [(580, 60, unset, unset), (1900, 1200, unset, unset)]),
        ((700, 900), 0.5, [(1000, 600, 2400, 2800), (2500, 1000, unset, 2000)]),
        ((1300, 750), 0.75, [(580, 60, 2000, 2500)]),
        ((700, 900), 1.0, []),
    ]
    for archive in mod_archives:
        records = [record for kind, record in definitions(archive, 'data/research.txt')
                   if kind == 'Research' and record.get('Name')]
        assert records, f'Missing research definitions in {archive}'
        points = [(int(record['X']), int(record['Y']),
                   int(record.get('NonWideX', unset)), int(record.get('NonWideY', unset)))
                  for record in records]
        for viewport in ((1300, 750), (700, 900)):
            scenarios.append((viewport, 1.0, points))
        # RenderCanvas reads the effective item cost (including overrides)
        # and passes its negation to PriceToString.
        pointer = ARENA + 0x50000
        for record in records:
            cost = int(record.get('Cost', 0))
            put(pointer + 0x28, cost & 0xffffffff)
            arm.reg_write(UC_ARM_REG_R10, pointer)
            arm.emu_start(BASE + 0x81D680, BASE + 0x81D690, count=4)
            assert arm.reg_read(UC_ARM_REG_R1) == (-cost & 0xffffffff), record['Name']

    for (vw, vh), scale, points in scenarios:
        items.clear(); sizes.clear()
        snapshots = {}
        for id_, coords in enumerate(points, 1):
            pointer = ARENA + 0x50000 + id_ * 0x100
            arm.mem_write(pointer + 0x34, pack('<4i', *coords))
            items[id_] = pointer
            snapshots[pointer] = bytes(arm.mem_read(pointer, 0x50))
        put(canvas + 0x18, bits(vw), bits(vh))
        put(window + 0x7C, bits(scale))
        original_width, original_height = 1300 * scale, 750 * scale
        expected_width, expected_height = original_width, original_height
        for x, y, nx, ny in points:
            if vw / vh < 1.5:
                x = nx if nx != unset else x
                y = ny if ny != unset else y
            expected_width = max(expected_width, (x + 120) * scale)
            expected_height = max(expected_height, (y + 140) * scale)
        for register, value in ((UC_ARM_REG_R0, canvas), (UC_ARM_REG_R1, bits(original_width)),
                                (UC_ARM_REG_R2, bits(original_height)), (UC_ARM_REG_R5, window),
                                (UC_ARM_REG_SP, STACK)):
            arm.reg_write(register, value)
        arm.emu_start(BASE + DESKTOP_RESEARCH_CANVAS_HOOK, BASE + DESKTOP_RESEARCH_CANVAS_HOOK + 4, count=100000)
        assert arm.reg_read(UC_ARM_REG_PC) == BASE + DESKTOP_RESEARCH_CANVAS_HOOK + 4
        assert arm.reg_read(UC_ARM_REG_SP) == STACK
        assert sizes == [(canvas, expected_width, expected_height)]
        assert all(bytes(arm.mem_read(p, 0x50)) == raw for p, raw in snapshots.items())

    event, component, component_name = ARENA + 0x19000, ARENA + 0x1A000, ARENA + 0x1B000
    put(component + 0x28, 1, 11, component_name)
    arm.mem_write(component_name, b'CloseScreen\0')
    put(event, component, bits(0), bits(0))

    def run_hook(at, *args, linked=True):
        for register, value in zip((UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3), args):
            arm.reg_write(register, value)
        arm.reg_write(UC_ARM_REG_SP, STACK)
        arm.reg_write(UC_ARM_REG_LR, STOP)
        end = BASE + at + 4 if linked else STOP
        arm.emu_start(BASE + at, end, count=100000)
        assert arm.reg_read(UC_ARM_REG_PC) == end and arm.reg_read(UC_ARM_REG_SP) == STACK

    component_calls.clear()
    run_hook(DESKTOP_RESEARCH_COMPONENT_HOOK, window, event)
    assert unpack('<4f', arm.mem_read(component+0x10, 16)) == (-10000, -10000, 0, 0)
    assert not component_calls  # No manual painting or separate hit rectangle.
    arm.mem_write(component_name, b'Canvas\0')
    run_hook(DESKTOP_RESEARCH_COMPONENT_HOOK, window, event)
    assert component_calls == ['original']

    for widget_enabled, manager_exists, window_exists, expected in (
            (True, False, False, True), (False, False, False, False),
            (False, True, False, False), (False, True, True, True), (True, True, True, True)):
        put(BASE + by_name['g_dialogManager'], ARENA+0x1C000 if manager_exists else 0)
        run_hook(DESKTOP_RESEARCH_UPDATE_HOOK, ARENA+0x1D000)
        assert arm.reg_read(UC_ARM_REG_R0) == int(expected)
    for hook in DESKTOP_RESEARCH_TOUCH_HOOKS:
        for window_exists in (False, True):
            component_calls.clear()
            run_hook(hook, APP)
            assert component_calls == ([] if window_exists else ['consume-tablet-input'])
    for window_exists in (False, True):
        for enabled in (False, True):
            component_calls.clear()
            run_hook(DESKTOP_RESEARCH_ENABLE_TOUCH_HOOK, ARENA+0x69000, int(enabled))
            assert component_calls == [('enable-touch', int(window_exists or enabled))]
    for hook in DESKTOP_RESEARCH_RENDER_HOOKS:
        window_exists = True
        component_calls.clear()
        run_hook(hook, ARENA+0x1C000)
        assert component_calls == ['render', 'draw-mobile-button']
    component_calls.clear()
    run_hook(DESKTOP_RESEARCH_HIDE_HOOK, screen, linked=False)
    assert component_calls == ['close-tooltip', 'close-window-id', 'restore-mode', 'hide-mobile']
    assert not word(BASE+DESKTOP_RESEARCH_CONTROLS_STATE) and not word(BASE+DESKTOP_RESEARCH_CONTROLS_STATE+4)
    # The desktop input handler can also initiate a close while the tablet
    # control is attached. Each side of the UI must be closed exactly once.
    put(BASE + DESKTOP_RESEARCH_CONTROLS_STATE, screen, button)
    component_calls.clear()
    run_hook(DESKTOP_RESEARCH_CLOSE_HOOK, ARENA+0x1C000, 7)
    assert component_calls == ['close-tooltip', 'close-window-id', 'restore-mode', 'hide-mobile']
    assert not word(BASE+DESKTOP_RESEARCH_CONTROLS_STATE) and not word(BASE+DESKTOP_RESEARCH_CONTROLS_STATE+4)

    # Layout overrides can omit or rename either tablet widget. Open each
    # layout and verify the legacy close control retains its draw and hit area.
    for missing in ('Background', 'CloseButton'):
        saved_widget = mobile_widgets.pop(missing)
        window_exists = False
        calls.clear(); component_calls.clear(); visibility.clear()
        run_hook(entry - BASE, TAB, linked=False)
        assert 'register-window' in calls and not component_calls and not visibility
        assert not word(BASE + DESKTOP_RESEARCH_CONTROLS_STATE + 4)
        arm.mem_write(component_name, b'CloseScreen\0')
        bounds = pack('<4f', 1600, 32, 72, 40)
        arm.mem_write(component + 0x10, bounds)
        run_hook(DESKTOP_RESEARCH_COMPONENT_HOOK, window, event)
        assert component_calls == ['original'] and arm.mem_read(component + 0x10, 16) == bounds
        run_hook(DESKTOP_RESEARCH_CLOSE_HOOK, ARENA+0x1C000, 7)
        assert component_calls[1:] == ['close-tooltip', 'close-window-id', 'restore-mode']
        mobile_widgets[missing] = saved_widget

    # Test the two translation paths using the same escaped paragraph separator
    # as the stock tablet Warden tooltip, mixed glyph widths and short storage.
    for hook in DESKTOP_RESEARCH_TOOLTIP_HOOKS:
        for value, rows in (
            ('中文说明ABCD下一项\\ n \\ n第二段', ['中文说明', 'ABCD下一', '项', '', '第二段']),
            ('Latin only', ['Latin only']),
            ('A\\nB', ['A', 'B']),
            ('甲', ['甲']),
        ):
            string_at, data_at = ARENA+0x6C000, ARENA+0x6D000
            raw = value.encode('utf-32-le')
            if len(value) == 1:
                put(string_at, 2, ord(value), 0)
            else:
                arm.mem_write(data_at, raw + bytes(4))
                put(string_at, 1, len(value), data_at)
            tooltip_rows.clear()
            run_hook(hook, ARENA+0x6E000, string_at, 2, 48)
            assert [line for _, line in tooltip_rows] == rows, tooltip_rows
            if value == 'Latin only':
                assert tooltip_rows == [('original_popup_lines', value)]

    display, popup = ARENA + 0x6F000, ARENA + 0x70000
    put(BASE + by_name['g_windowManager'], display)
    put(display + 0x14, 1000, 600)
    put(BASE + DESKTOP_RESEARCH_CONTROLS_STATE, screen, button)
    for bounds, expected in (
        ((670, 420, 300, 180), (670, 335)),  # Bottom-right: clear original control.
        ((300, 425, 300, 175), (300, 415)),  # At bottom, clear border only.
        ((830, 55, 140, 545), (670, 45)),    # Tall popup: move left of button.
        ((20, 25, 130, 110), (20, 25)),     # Already fully visible.
    ):
        put(popup+8, *(bits(v) for v in bounds))
        arm.reg_write(UC_ARM_REG_R10, popup)
        arm.mem_write(STACK+0xa8, b'\x2a')
        run_hook(DESKTOP_RESEARCH_TOOLTIP_POSITION_HOOK)
        assert unpack('<2f', arm.mem_read(popup+8, 8)) == expected
        assert arm.reg_read(UC_ARM_REG_R0) == 42  # Displaced cleanup load.
    put(BASE + DESKTOP_RESEARCH_CONTROLS_STATE, 0, 0)

    # Execute the original desktop Canvas touch-drag handler with both axes.
    input_manager = ARENA + 0x1F000
    put(BASE + by_name['g_inputManager'], input_manager)
    put(canvas + 8, 7)
    put(canvas + 0x60, 11, 12)
    put(event, 7)
    for dx, dy in ((30, -20), (-8, 15)):
        dragged.clear()
        put(BASE + by_name['g_multiTouch'] + 0x2C, dx & 0xFFFFFFFF, dy & 0xFFFFFFFF)
        arm.reg_write(UC_ARM_REG_R0, canvas)
        arm.reg_write(UC_ARM_REG_R1, event)
        arm.reg_write(UC_ARM_REG_SP, STACK)
        arm.reg_write(UC_ARM_REG_LR, STOP)
        arm.emu_start(BASE + by_name['_ZN6Canvas10InputEventEP16DialogInputEvent'], STOP, count=100000)
        assert arm.reg_read(UC_ARM_REG_PC) == STOP and arm.reg_read(UC_ARM_REG_SP) == STACK
        assert dragged == [(ARENA + 0x1E000, -dx), (ARENA + 0x1E100, -dy)]
    with ZipFile(obb) as archive:
        blueprint = archive.read('data/dialogs/research-window.txt')
        assert b'BEGIN Canvas' in blueprint and b'CloseScreen' in blueprint
        assert 'data/orgchart_blank.png' in archive.namelist()
        panels = archive.read('data/tablet/TextureAtlasses/TextureAtlasses.panels.spritebank')
        assert b'Name ButtonExit \tx 759 \ty 1694 \tw 122 \th 121' in panels
    print('Desktop research preserves native entry, constructor, canvas extents and dragging. '
          'The original tablet CloseButton remains in its original parent and handles its own '
          'drawing and input. The desktop X has no hidden hit region. Tablet input consumption '
          'no longer deletes research canvas events, and closing restores both UI and map mode.')


if __name__ == '__main__':
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('apk'); parser.add_argument('obb')
    parser.add_argument('mod_archives', nargs='*', help='Mod ZIPs containing desktop research definitions')
    args = parser.parse_args()
    verify(args.apk, args.obb, args.mod_archives)
