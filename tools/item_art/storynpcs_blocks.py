"""StoryNPCs block textures (original pixel art) and their models. Regenerate with:
    python3 tools/item_art/storynpcs_blocks.py
"""
import json, os, sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from px import S

TILES = {}
def tile(f): TILES[f.__name__] = f; return f

def plate(icon, key, x, y):
    """The blocks for authors: a dark plate in a purple frame with gold corners, and a sign of what it does."""
    s = S()
    s.rect(0, 0, 15, 15, 'purple')
    s.rect(2, 2, 13, 13, 'black')
    for cx in (0, 15):
        for cy in (0, 15): s.c(cx, cy, ('gold', 3))
    for i in range(1, 15):
        s.c(i, 0, ('purple', 3)); s.c(0, i, ('purple', 3)); s.c(i, 15, ('purple', 1)); s.c(15, i, ('purple', 1))
    for j, row in enumerate(icon):
        for i, c in enumerate(row):
            if c != '.': s.c(x + i, y + j, key[c])
    return s.render(outline=False)

DETECTOR = ['...aaaa...', '.aabbbbaa.', 'abbbccbbba', 'abbccccbba', 'abbbccbbba', '.aabbbbaa.', '...aaaa...']
@tile
def redstone_block():
    return plate(DETECTOR, {'a': ('steel', 3), 'b': ('steel', 4), 'c': ('red', 1)}, 3, 5)
@tile
def redstone_block_on():
    return plate(DETECTOR, {'a': ('red', 3), 'b': ('white', 4), 'c': ('red', 4)}, 3, 5)
@tile
def border():
    return plate(['...rrrr...', '.rrwwwwrr.', '.rwwwwrrr.', 'rwwwwrrwwr', 'rwwwrrwwwr', 'rwwrrwwwwr', 'rwrrwwwwwr',
                  '.rrrwwwwr.', '.rrwwwwrr.', '...rrrr...'], {'r': ('red', 3), 'w': ('white', 3)}, 3, 3)
@tile
def quest_location():
    return plate(['.gggg.', 'gGGGgg', 'gGkkgg', 'gGkkgg', 'gggggg', '.gggg.', '..gg..', '..gg..', '......', '.pppp.'],
                 {'g': ('gold', 2), 'G': ('gold', 4), 'k': ('black', 0), 'p': ('purple', 3)}, 5, 3)
@tile
def copy_block():
    return plate(['...bbbbbbb', '...b.....b', '...b.....b', 'wwwwwww..b', 'wCCCCCw..b', 'wCCCCCw..b', 'wCCCCCbbbb',
                  'wCCCCCw...', 'wCCCCCw...', 'wwwwwww...'],
                 {'b': ('cyan', 2), 'w': ('cyan', 4), 'C': ('cyan', 1)}, 3, 3)
@tile
def builder_block():
    return plate(['....rr....', '...rrrr...', '..rrrrrr..', '.rrrrrrrr.', 'rrrrrrrrrr', '.wwwwwwww.', '.wkkwwddw.',
                  '.wkkwwddw.', '.wwwwwddw.', '.wwwwwddw.'],
                 {'r': ('red', 3), 'w': ('paper', 3), 'k': ('cyan', 3), 'd': ('wood', 1)}, 3, 3)
@tile
def scripted_block():
    return plate(['..g....G..', '.g.....G..', 'g.....G..g', '.g....G.g.', '..g..G.g..', '.....G....'],
                 {'g': ('green', 4), 'G': ('gold', 3)}, 3, 5)

# ---- carpentry bench ----

def planks(mat='wood'):
    s = S()
    s.rect(0, 0, 15, 15, mat)
    for y in range(16):
        for x in range(16):
            row, inner = y // 4, y % 4
            shade = 3 if inner == 0 else 1 if inner == 3 else 2
            if inner in (1, 2) and (x * 7 + row * 5 + inner * 3) % 11 == 0: shade = 1
            if inner != 3 and x == (3 + row * 7) % 16: shade = 1
            s.c(x, y, (mat, shade))
    return s

@tile
def carpentry_bench_top():
    s = planks()
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)): s.c(x, y, ('dwood', 2))
    for y in range(2, 14):                    # four by four places
        for x in range(2, 14):
            s.c(x, y, ('wood', 3) if (x - 2) % 3 != 2 and (y - 2) % 3 != 2 else ('dwood', 1))
    return s.render(outline=False)

def bench_side():
    s = planks()
    for x in range(16):
        s.c(x, 0, ('wood', 4)); s.c(x, 1, ('wood', 3)); s.c(x, 2, ('dwood', 1))
    for y in range(3, 16):
        for x in (0, 1, 14, 15): s.c(x, y, ('dwood', 3 if x in (0, 14) else 1))
    return s

@tile
def carpentry_bench_side():
    s = bench_side()                          # a saw on two nails
    for x in range(3, 13):
        s.c(x, 7, ('steel', 4))
        if x < 11: s.c(x, 8, ('steel', 3))
        if x < 10: s.c(x, 9, ('steel', 2) if x % 2 else ('wood', 1))
    for (x, y) in ((10, 6), (11, 6), (12, 6), (12, 8), (11, 9), (12, 9), (10, 8)): s.c(x, y, ('dwood', 2))
    return s.render(outline=False)

@tile
def carpentry_bench_front():
    s = bench_side()                          # two drawers with brass knobs
    for x0, x1 in ((3, 7), (8, 12)):
        for y in range(4, 9):
            for x in range(x0, x1 + 1):
                edge = x in (x0, x1) or y in (4, 8)
                s.c(x, y, ('dwood', 1) if edge else ('wood', 3 if y == 5 else 2))
        s.c((x0 + x1) // 2, 6, ('brass', 4))
    for (x, y) in ((4, 10), (5, 11), (6, 12), (7, 13)): s.c(x, y, ('dwood', 1)); s.c(x + 1, y, ('dwood', 3))  # hammer
    for (x, y) in ((3, 11), (4, 11), (5, 10), (5, 9), (3, 10), (4, 9)): s.c(x, y, ('steel', 3))
    return s.render(outline=False)

@tile
def carpentry_bench_bottom(): return planks('dwood').render(outline=False)

# ---- mailbox: 8 wide, 8 high, 12 long, on a post ----

@tile
def mailbox_side():
    s = S()
    s.rect(0, 0, 15, 15, 'navy')
    for y in range(16):
        for x in range(16): s.c(x, y, ('navy', 4 if y == 0 else 1 if y in (7, 15) else 2 if y > 4 else 3))
    for y in range(8):
        for x in (3, 12): s.c(x, y, ('navy', 1))
    return s.render(outline=False)

@tile
def mailbox_front():
    s = S()
    s.rect(0, 0, 15, 15, 'navy')
    for y in range(16):
        for x in range(16): s.c(x, y, ('navy', 2))
    for i in range(4, 12):
        s.c(i, 0, ('navy', 4)); s.c(i, 7, ('navy', 0))
    for y in range(8): s.c(4, y, ('navy', 3)); s.c(11, y, ('navy', 1))
    for x in range(5, 11): s.c(x, 2, ('black', 0)); s.c(x, 3, ('navy', 4))        # slot
    for (x, y) in ((6, 5), (9, 5), (7, 6), (8, 6), (7, 5), (8, 5)): s.c(x, y, ('gold', 3))
    s.c(6, 5, ('gold', 4))
    for x in range(6, 10): s.c(x, 1, ('white', 4))   # a letter looks out
    return s.render(outline=False)

@tile
def mailbox_flag():
    s = S()
    s.rect(0, 0, 15, 15, 'red')
    for y in range(16):
        for x in range(16): s.c(x, y, ('red', 4 if y == 0 else 3 if x < 8 else 2))
    return s.render(outline=False)

# ---- boards: a front 16 wide and 14 high, on a wall or on two legs ----

@tile
def board_panel():
    s = S()                                   # dark boards that letters stand out on
    s.rect(0, 0, 15, 15, 'dwood')
    for y in range(16):
        for x in range(16): s.c(x, y, ('dwood', 0 if y % 5 == 4 else 1))
    return s.render(outline=False)

@tile
def board_frame():
    s = S()
    s.rect(0, 0, 15, 15, 'wood')
    for y in range(16):
        for x in range(16): s.c(x, y, ('wood', 3 if (x // 5 + y) % 4 == 0 else 1 if (x // 3 + y * 3) % 7 == 0 else 2))
    return s.render(outline=False)

@tile
def ranking_board_front():
    s = S()                                   # rows 1 to 14 are the front, the text comes from the game
    s.rect(0, 0, 15, 15, 'dwood')
    for y in range(16):
        for x in range(16):
            if y <= 1 or y >= 14 or x in (0, 15): s.c(x, y, ('wood', 4 if y <= 1 or x == 0 else 2))
            else: s.c(x, y, ('dwood', 0 if y % 5 == 1 else 1))
    for (x, y) in ((0, 1), (15, 1), (0, 14), (15, 14)): s.c(x, y, ('brass', 4))
    return s.render(outline=False)

def note(s, x0, y0, x1, y1, ragged, pin):
    """A sheet of paper with lines of writing, held by a pin."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1): s.c(x, y, ('paper', 1 if y == y1 else 3 if x < x1 else 2))
    for y in range(y0 + 2, y1, 2):
        for x in range(x0 + 1, x1 - (y // 2 + ragged) % 2): s.c(x, y, ('wood', 3))
    s.c((x0 + x1) // 2, y0, pin)

@tile
def quest_board_front():
    s = S()                                   # rows 1 to 14 are the front, five notes on it
    s.rect(0, 0, 15, 15, 'dwood')
    for y in range(16):
        for x in range(16):
            if y <= 1 or y >= 14 or x in (0, 15): s.c(x, y, ('wood', 4 if y <= 1 or x == 0 else 2))
            else: s.c(x, y, ('dwood', 0 if y % 5 == 1 else 1))
    for (x, y) in ((0, 1), (15, 1), (0, 14), (15, 14)): s.c(x, y, ('brass', 4))
    note(s, 2, 3, 5, 8, 0, ('red', 4))
    note(s, 7, 2, 10, 6, 1, ('gold', 4))
    note(s, 11, 4, 14, 9, 0, ('red', 4))
    note(s, 6, 8, 10, 12, 0, ('cyan', 3))
    note(s, 2, 10, 4, 13, 1, ('gold', 4))
    return s.render(outline=False)

ITEMS = {}
def item(f): ITEMS[f.__name__] = f; return f

@item
def ranking_board():
    s = S()                                   # a board with a podium
    s.rect(1, 1, 14, 13, 'wood')
    s.rect(2, 2, 13, 12, 'dwood')
    for x in range(1, 15): s.c(x, 1, ('wood', 4))
    for (x, y) in ((3, 14), (3, 15), (12, 14), (12, 15)): s.c(x, y, ('wood', 1))
    for x0, top, mat in ((3, 8, 'steel'), (6, 5, 'gold'), (10, 9, 'brass')):
        for x in range(x0, x0 + (4 if mat == 'gold' else 3)):
            for y in range(top, 12): s.c(x, y, (mat, 4 if y == top else 3 if x == x0 else 2))
    for x in (7, 8): s.c(x, 3, ('gold', 4))
    return s.render()

@item
def quest_board():
    s = S()                                   # a board with notes and a mark that stands out
    s.rect(1, 1, 14, 13, 'wood')
    s.rect(2, 2, 13, 12, 'dwood')
    for x in range(1, 15): s.c(x, 1, ('wood', 4))
    for (x, y) in ((3, 14), (3, 15), (12, 14), (12, 15)): s.c(x, y, ('wood', 1))
    s.rect(3, 3, 7, 11, 'paper')
    for x in range(3, 8): s.c(x, 11, ('paper', 1))
    for y in (4, 5, 6, 7, 9): s.c(5, y, ('red', 3))
    note(s, 9, 4, 12, 9, 0, ('cyan', 3))
    return s.render()

@item
def scripted_door():
    s = S()
    s.rect(4, 0, 11, 15, 'purple')
    s.rect(5, 1, 7, 4, 'black'); s.rect(8, 1, 10, 4, 'black')
    s.rect(5, 6, 10, 9, 'wood'); s.rect(5, 11, 10, 14, 'wood')
    s.c(9, 8, ('gold', 4)); s.c(9, 9, ('gold', 2))
    return s.render()

# ---- models ----

def cube(side, on=''): return {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'storynpcs:block/' + side + on}}

def box(frm, to, textures, uv=None):
    faces = {}
    for face in ('north', 'south', 'east', 'west', 'up', 'down'):
        texture = textures.get(face, textures['*'])
        faces[face] = {'texture': '#' + texture}
        if uv and face in uv: faces[face]['uv'] = uv[face]
    return {'from': frm, 'to': to, 'faces': faces}

FACINGS = {'north': {}, 'east': {'y': 90}, 'south': {'y': 180}, 'west': {'y': 270}}

def models():
    m, states, items = {}, {}, {}
    for name in ('border', 'quest_location', 'copy_block', 'builder_block', 'redstone_block', 'scripted_block'):
        m[name] = cube(name)
        items[name] = {'parent': 'storynpcs:block/' + name}
        states[name] = {'variants': {'': {'model': 'storynpcs:block/' + name}}}
    m['redstone_block_on'] = cube('redstone_block_on')
    states['redstone_block'] = {'variants': {'powered=false': {'model': 'storynpcs:block/redstone_block'},
                                             'powered=true': {'model': 'storynpcs:block/redstone_block_on'}}}
    # Drawn as the door that it looks like; the model is for the particles.
    m['scripted_door'] = {'textures': {'particle': 'minecraft:block/oak_door_bottom'}}
    states['scripted_door'] = {'variants': {'': {'model': 'storynpcs:block/scripted_door'}}}
    items['scripted_door'] = {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'storynpcs:item/scripted_door'}}
    t = 'storynpcs:block/carpentry_bench_'
    m['carpentry_bench'] = {'parent': 'minecraft:block/cube', 'textures': {
        'particle': t + 'front', 'north': t + 'front', 'south': t + 'front', 'east': t + 'side', 'west': t + 'side',
        'up': t + 'top', 'down': t + 'bottom'}}
    side = {'east': [2, 0, 14, 8], 'west': [2, 0, 14, 8], 'up': [2, 1, 14, 5], 'down': [2, 6, 14, 7]}
    body = box([4, 8, 2], [12, 16, 14], {'*': 'side', 'north': 'front', 'south': 'side'},
               side | {'north': [4, 0, 12, 8], 'south': [4, 0, 12, 8]})
    for face in ('up', 'down'): body['faces'][face]['rotation'] = 90
    m['mailbox'] = {'parent': 'minecraft:block/block', 'textures': {
        'particle': 'storynpcs:block/mailbox_side', 'side': 'storynpcs:block/mailbox_side',
        'front': 'storynpcs:block/mailbox_front', 'flag': 'storynpcs:block/mailbox_flag',
        'post': 'minecraft:block/stripped_spruce_log'},
        'elements': [box([6, 0, 6], [10, 8, 10], {'*': 'post'}), body,
                     box([12, 11, 9], [13, 16, 10], {'*': 'flag'}), box([12, 14, 5], [13, 16, 9], {'*': 'flag'})]}
    # Shared by all boards, which bring their "front".
    def board(name, back, extra):
        y0 = 2 if extra else 1
        full = {'north': [0, 1, 16, 15], 'south': [0, 1, 16, 15], 'east': [0, 1, 2, 15], 'west': [0, 1, 2, 15],
                'up': [0, 0, 16, 2], 'down': [0, 0, 16, 2]}
        m[name] = {'parent': 'minecraft:block/block', 'textures': {
            'particle': 'storynpcs:block/board_frame', 'wood': 'storynpcs:block/board_frame',
            'front': 'storynpcs:block/board_panel'},
            'elements': [box([0, y0, back - 2], [16, y0 + 14, back], {'*': 'wood', 'north': 'front'}, full)] + extra}
    leg = {f: [0, 0, 2, 2] for f in ('north', 'south', 'east', 'west', 'up', 'down')}
    board('board_wall', 16, [])
    board('board_standing', 9, [box([x, 0, 7], [x + 2, 2, 9], {'*': 'wood'}, leg) for x in (1, 13)])
    m['board_part'] = {'textures': {'particle': 'storynpcs:block/board_frame'}}   # the board draws itself
    states['board_part'] = {'variants': {'': {'model': 'storynpcs:block/board_part'}}}
    for name in ('ranking_board', 'quest_board'):
        for way in ('wall', 'standing'):
            m[name + '_' + way] = {'parent': 'storynpcs:block/board_' + way,
                                   'textures': {'front': 'storynpcs:block/' + name + '_front'}}
        items[name] = {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'storynpcs:item/' + name}}
        states[name] = {'variants': {'facing=' + f + ',standing=' + s: {'model': 'storynpcs:block/' + name + '_' + way} | turn
                                     for f, turn in FACINGS.items() for s, way in (('true', 'standing'), ('false', 'wall'))}}
    for name in ('carpentry_bench', 'mailbox'):
        items[name] = {'parent': 'storynpcs:block/' + name}
        states[name] = {'variants': {'facing=' + f: {'model': 'storynpcs:block/' + name} | turn
                                     for f, turn in FACINGS.items()}}
    return m, states, items

if __name__ == '__main__':
    assets = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src/main/resources/assets/storynpcs')
    def write(folder, files, save):
        os.makedirs(os.path.join(assets, folder), exist_ok=True)
        for name, content in files.items(): save(os.path.join(assets, folder, name), content)
    def as_json(path, content):
        with open(path + '.json', 'w') as f: f.write(json.dumps(content, indent=2) + '\n')
    def as_png(path, draw): draw().save(path + '.png')
    write('textures/block', TILES, as_png)
    write('textures/item', ITEMS, as_png)
    m, states, items = models()
    write('models/block', m, as_json); write('blockstates', states, as_json); write('models/item', items, as_json)
