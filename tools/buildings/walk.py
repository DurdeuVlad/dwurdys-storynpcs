"""Checks that a player can walk to everything in a building that is there to be used."""
import re
from blocks import STEP

OPEN = re.compile(r'(_door|_carpet|_plate|torch|ladder|_fence_gate|_banner|_button)$')
TOO_HIGH = re.compile(r'(_fence|_wall|_pane|iron_bars)$')
USED = re.compile(r'(_bed|_door|barrel|chest|furnace|smoker|ladder|lectern|crafting_table|loom|_table|cutter|cauldron'
                  r'|composter|brewing_stand|grindstone)$')


def out_of_reach(b):
    w, h, l = b.size

    def free(x, y, z):
        return y >= 0 and ((x, y, z) not in b.cells or OPEN.search(b.name(x, y, z)))

    def fits(p):
        x, y, z = p
        return free(x, y, z) and free(x, y + 1, z)

    def ladder(x, y, z):
        return b.name(x, y, z) == 'ladder'

    def holds(x, y, z):
        return ladder(x, y, z) or ladder(x, y - 1, z) or not free(x, y - 1, z)

    seen, todo = set(), [(-1, 0, -1)]
    while todo:
        p = todo.pop()
        if p in seen:
            continue
        seen.add(p)
        x, y, z = p
        if ladder(x, y, z) and fits((x, y + 1, z)):
            todo.append((x, y + 1, z))
        if ladder(x, y - 1, z):
            todo.append((x, y - 1, z))
        for dx, dz in STEP.values():
            nx, nz = x + dx, z + dz
            if not (-2 <= nx <= w + 1 and -2 <= nz <= l + 1):
                continue
            if fits((nx, y, nz)):
                ny = y
                while y - ny < 3 and not holds(nx, ny, nz):
                    ny -= 1
                if holds(nx, ny, nz) and all(free(nx, k, nz) for k in range(ny, y)):
                    todo.append((nx, ny, nz))
            elif fits((nx, y + 1, nz)) and free(x, y + 2, z) and not TOO_HIGH.search(b.name(nx, y, nz)):
                todo.append((nx, y + 1, nz))
    missing = []
    for (x, y, z), (name, props) in b.cells.items():
        if USED.search(name) and ('half', 'upper') not in props:
            near = {(x + dx, y + dy, z + dz) for dx, dz in [(0, 0), *STEP.values()] for dy in (-2, -1, 0, 1)}
            if name.endswith('_door'):
                facing = STEP[dict(props)['facing']]
                ok = all((x + s * facing[0], y + dy, z + s * facing[1]) in seen for s in (0,) for dy in (0,)) and all(
                    any((x + s * facing[0], y + dy, z + s * facing[1]) in seen for dy in (-1, 0, 1)) for s in (1, -1))
            else:
                ok = near & seen
            if not ok:
                missing.append(f'{name} {x} {y} {z}')
    return missing
