"""The two dungeons below Karrowmoor, the mining town that comes with StoryNPCs:
    python3 tools/buildings/karrowmoor_deep.py
writes the buildings of karrowmoor:old_shaft and karrowmoor:ember_vault. What happens in them is in their files in
data/storynpcs/zones/mining_town/definitions/dungeons. The places there are the coordinates here plus CORNER.

Only what players can see is built: hollows, and two blocks of rock around them. So a copy is there in a moment.
"""
import math, os, struct, sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blocks import EAST, NORTH, SOUTH, STEP, WEST, circle, string, tag
from village import Village, dice, noise

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                   '../../src/main/resources/data/storynpcs/zones/mining_town/definitions/dungeons/karrowmoor')
CORNER = 200, 50, 200


class Deep(Village):
    """Hollows first, then rock() around them, then what stands in them."""

    def __init__(self, width, height, length, rocks):
        super().__init__(width, height, length, 0)
        self.rocks = rocks
        self.hollow = {}  # what the rock around a place is made of, or None for the usual

    def box(self, x0, y0, z0, x1, y1, z1, walls=None):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.hollow[x, y, z] = walls

    def cave(self, cx, floor, cz, rx, high, rz, seed=1):
        """A flat floor, and a vault with rough sides."""
        for x in range(cx - rx - 2, cx + rx + 3):
            for z in range(cz - rz - 2, cz + rz + 3):
                r = math.hypot((x - cx) / rx, (z - cz) / rz) + (noise(x, z, 5, seed) - 0.5) * 0.35
                if r >= 1:
                    continue
                top = max(3, round(high * math.sqrt(1 - r * r) + (noise(x, z, 3, seed + 1) - 0.5) * 2))
                for y in range(floor, floor + top):
                    self.hollow[x, y, z] = None

    def tunnel(self, points, width, high, walls=None):
        for (x0, y0, z0), (x1, y1, z1) in zip(points, points[1:]):
            steps = max(abs(x1 - x0), abs(z1 - z0)) * 2 or 1
            for i in range(steps + 1):
                cx, y, cz = (round(a + (b - a) * i / steps) for a, b in ((x0, x1), (y0, y1), (z0, z1)))
                half = width // 2
                self.box(cx - half, y, cz - half, cx + half, y + high - 1, cz + half, walls)

    def rock(self):
        w, h, l = self.size
        for (x, y, z), walls in self.hollow.items():
            assert 1 < x < w - 2 and 1 < y < h - 2 and 1 < z < l - 2, (x, y, z)
            for dx in range(-2, 3):
                for dy in range(-2, 3):
                    for dz in range(-2, 3):
                        to = x + dx, y + dy, z + dz
                        if to in self.hollow or walls is None and to in self.cells:
                            continue
                        rocks = walls or self.rocks
                        self.set(*to, rocks[dice(to[0] + 31 * to[1], to[2] + 17 * to[1], 61, len(rocks))])

    def floor_of(self, x, z, y):
        while (x, y - 1, z) not in self.cells:
            y -= 1
        return y

    def prop(self, x, y, z, across, half=4, high=5, wood='spruce'):
        """A frame of timber that holds the roof of a tunnel; across is the axis from post to post."""
        ax, az = (1, 0) if across == 'x' else (0, 1)
        for s in (-half, half):
            self.fill(x + ax * s, y, z + az * s, x + ax * s, y + high - 2, z + az * s, 'stripped_' + wood + '_log', axis='y')
        self.fill(x - ax * half, y + high - 1, z - az * half, x + ax * half, y + high - 1, z + az * half, wood + '_log', axis=across)
        self.lamp(x + ax * (half - 1), y + high - 2, z + az * (half - 1))

    def webs(self, x0, y0, z0, x1, y1, z1, one_in, seed=71):
        """Only in corners, never in the way: a web needs rock above it or beside it."""
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    if (x, y, z) in self.hollow and (x, y, z) not in self.cells and (x, y + 1, z) in self.cells \
                            and sum((x + a, y, z + b) in self.cells for a, b in STEP.values()) and not dice(x + 7 * y, z, seed, one_in):
                        self.set(x, y, z, 'cobweb')

    def rubble(self, floor, x0, z0, x1, z1, one_in, kinds, seed=81, free=()):
        """Stones along the walls, but none at the places in 'free', where somebody stands."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if (x, z) in free:
                    continue
                if (x, floor, z) in self.hollow and (x, floor, z) not in self.cells and not dice(x, z, seed, one_in) \
                        and sum((x + a, floor + 1, z + b) in self.cells for a, b in STEP.values()):
                    self.set(x, floor, z, kinds[dice(x, z, seed + 1, len(kinds))])

    def glow(self, y, z0, z1, level, every=7):
        """Invisible lights in the open, or nobody sees what they fight. The lamps alone leave the middle of a room dark."""
        for (x, yy, z) in self.hollow:
            if yy == y and z0 <= z <= z1 and x % every == every // 2 and z % every == every // 2 and (x, y, z) not in self.cells:
                self.set(x, y, z, 'light', level=level, waterlogged=False)

    def store(self, x, y, z, facing, items):
        """A barrel with something in it. The game reads ids and counts of all versions from these two spellings."""
        self.set(x, y, z, 'barrel', facing=facing, open=False)
        rows = [b''.join([tag(1, 'Slot', bytes([slot])), string('id', item), tag(1, 'Count', bytes([count])),
                          tag(3, 'count', struct.pack('>i', count)), *more]) + b'\0'
                for slot, (item, count, *more) in enumerate(items)]
        self.hold[x, y, z] = 'minecraft:barrel', [tag(9, 'Items', struct.pack('>bi', 10, len(rows)) + b''.join(rows))]


# ---- the Old Shaft ----

# No gravel: it would fall out of the ceiling.
MINE_ROCK = ('stone', 'stone', 'andesite', 'stone', 'cobblestone', 'stone', 'tuff', 'stone', 'stone', 'andesite', 'stone',
             'stone', 'cobblestone', 'coal_ore', 'stone', 'andesite', 'iron_ore')
GRIT = ('cobblestone_slab', 'cobblestone', 'andesite_slab')


def old_shaft():
    v = Deep(80, 30, 88, MINE_ROCK)
    f = 6
    # The cage that brought the party down, the lamp room, the pump in the east, the nest in the north, Nils in the west.
    v.box(35, f, 72, 45, f + 5, 82)
    v.box(38, f + 6, 75, 42, f + 18, 79)
    v.tunnel([(40, f, 72), (40, f, 58)], 7, 5)
    v.cave(40, f, 49, 15, 9, 11, 3)
    v.tunnel([(52, f, 49), (60, f, 49)], 5, 4)
    v.cave(65, f, 49, 9, 7, 9, 5)
    v.tunnel([(40, f, 40), (40, f, 30)], 7, 5)
    v.cave(40, f, 19, 16, 12, 13, 7)
    v.tunnel([(27, f, 20), (18, f, 22)], 5, 4)
    v.cave(12, f, 22, 7, 6, 6, 9)
    v.rock()
    # The cage hangs from its rope; planks around it.
    v.fill(36, f - 1, 73, 44, f - 1, 81, 'spruce_planks')
    for x in (37, 43):
        for z in (74, 80):
            v.fill(x, f, z, x, f + 5, z, 'stripped_spruce_log', axis='y')
    v.fill(38, f - 1, 75, 42, f - 1, 79, 'dark_oak_planks')
    for x, z in ((38, 75), (42, 75), (38, 79), (42, 79)):
        v.fill(x, f, z, x, f + 3, z, 'iron_bars')
    v.fill(38, f + 4, 75, 42, f + 4, 79, 'dark_oak_slab', type='bottom')
    v.fill(40, f + 5, 77, 40, f + 18, 77, 'iron_bars')
    v.lamp(40, f + 3, 77)
    v.lamp(36, f + 5, 73)
    v.lamp(44, f + 5, 73)
    for x, z, dy, what, props in ((36, 80, 0, 'barrel', dict(facing='up')), (36, 81, 0, 'barrel', dict(facing='up')),
                                  (36, 81, 1, 'barrel', dict(facing=EAST)), (44, 81, 0, 'crafting_table', {}),
                                  (44, 80, 0, 'coal_block', {}), (44, 79, 0, 'raw_iron_block', {})):
        v.set(x, f + dy, z, what, **props)
    # Timber and rails.
    for z in (70, 65, 60):
        v.prop(40, f, z, 'x', 3)
    for z in (38, 33):
        v.prop(40, f, z, 'x', 3)
    for x in (54, 59):
        v.prop(x, f, 49, 'z', 2, 4)
    for x in (24, 19):
        v.prop(x, f, 21, 'z', 2, 4)
    for z in range(30, 74):
        if z in (41, 42):
            continue  # here the bars come down on the rails
        v.set(41, f - 1, z, 'coarse_dirt')
        v.set(41, f, z, 'rail', shape='north_south', waterlogged=False)
    # The lamp room: shelves of lamps that nobody took, two pillars, a table where they ate.
    for x, z in ((33, 46), (47, 53)):
        v.fill(x - 1, f, z - 1, x + 1, f + 9, z + 1, 'stone')
        v.mix(x - 1, f, z - 1, x + 1, f + 9, z + 1, 'stone', [(30, 'andesite'), (20, 'cobblestone')])
        v.set(x, f + 2, z + 2, 'wall_torch', facing=SOUTH)
        v.set(x, f + 2, z - 2, 'wall_torch', facing=NORTH)
    for z in (49, 50, 51):
        v.set(28, f, z, 'spruce_planks')
        v.set(28, f + 1, z, 'lantern', hanging=False)
    v.fill(35, f, 53, 37, f, 53, 'spruce_slab', type='top')
    v.set(36, f + 1, 53, 'white_candle', candles=3, lit=True, waterlogged=False)
    for x in (35, 37):
        v.set(x, f, 55, 'spruce_stairs', facing=SOUTH)
    v.store(45, f, 42, 'up', [('minecraft:torch', 8), ('minecraft:bread', 3)])
    v.store(30, f, 44, 'up', [('minecraft:raw_iron', 5), ('minecraft:coal', 6)])
    # The bars to the nest: they go up when the pump runs.
    v.fill(36, f, 41, 44, f + 9, 41, 'iron_bars')
    for x in range(36, 45):
        for y in range(f, f + 9):
            if x < 37 or x > 43 or y > f + 4:
                v.set(x, y, 41, 'cobblestone')
                v.set(x, y, 42, 'cobblestone')
    # The pump: a flooded pit, a wheel, and the lever.
    for x, z in circle(66, 49, 5):
        edge = any((x + dx, z + dz) not in circle(66, 49, 5) for dx, dz in STEP.values())
        v.set(x, f - 1, z, 'stone_bricks' if edge else 'water', **({} if edge else dict(level=0)))
        v.set(x, f - 2, z, 'mossy_cobblestone')
        v.set(x, f - 3, z, 'mossy_cobblestone')
    v.fill(66, f - 2, 49, 66, f + 3, 49, 'stripped_dark_oak_log', axis='y')
    v.fill(65, f + 2, 49, 67, f + 2, 49, 'stripped_dark_oak_log', axis='x')
    v.fill(66, f + 2, 48, 66, f + 2, 50, 'stripped_dark_oak_log', axis='z')
    for x, z in ((64, 49), (68, 49), (66, 47), (66, 51)):
        v.set(x, f + 2, z, 'barrel', facing='up')
    v.set(60, f, 45, 'polished_andesite')
    v.set(60, f + 1, 45, 'lever', face='floor', facing=NORTH, powered=False)
    v.set(60, f, 44, 'polished_andesite')
    v.set(60, f + 1, 44, 'lantern', hanging=False)
    v.set(61, f, 54, 'cobblestone_wall')
    v.set(61, f + 1, 54, 'lantern', hanging=False)
    # The nest: webs on the vault, eggs that nobody should touch.
    v.webs(20, f + 1, 4, 60, f + 14, 33, 3)
    v.webs(24, f, 38, 62, f + 10, 60, 14)
    for x, z in ((30, 11), (32, 9), (50, 12), (49, 26), (31, 27), (47, 9)):
        y = v.floor_of(x, z, f + 1)
        v.set(x, y, z, 'white_wool')
        v.set(x, y + 1, z, 'cobweb')
    for x, z in ((28, 16), (52, 19), (40, 8), (36, 28), (46, 29)):
        v.set(x, f, z, 'cobblestone_wall')
        v.set(x, f + 1, z, 'soul_lantern', hanging=False)
    # Where Nils has waited: a fire, a blanket, a barricade that does not reach far.
    v.set(12, f, 20, 'campfire', facing=NORTH, lit=True, signal_fire=False, waterlogged=False)
    v.set(9, f, 24, 'brown_carpet')
    v.set(9, f, 25, 'brown_carpet')
    v.set(15, f, 25, 'barrel', facing='up')
    v.set(14, f, 26, 'spruce_planks')
    v.set(8, f, 21, 'spruce_fence')
    v.set(8, f + 1, 21, 'lantern', hanging=False)
    v.rubble(f, 4, 4, 76, 60, 3, GRIT, free=((9, 22), (10, 22), (13, 24)))
    v.glow(f + 3, 0, 33, 13)
    v.glow(f + 3, 34, 62, 9)
    return v


# ---- the Ember Vault ----

VAULT_ROCK = ('deepslate', 'deepslate', 'blackstone', 'deepslate', 'cobbled_deepslate', 'tuff', 'deepslate', 'basalt', 'blackstone',
              'deepslate', 'magma_block', 'deepslate')
WALLS = ('deepslate_bricks',) * 6 + ('cracked_deepslate_bricks', 'deepslate_tiles', 'cracked_deepslate_bricks')
TILES = ('polished_deepslate', 'deepslate_tiles', 'polished_deepslate', 'cracked_deepslate_tiles')


def tiles(v, x0, z0, x1, z1, y, of=TILES):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            v.set(x, y, z, of[dice(x, z, 62, len(of))])


def pillar(v, x, z, y0, y1, lamp=None):
    v.fill(x, y0, z, x, y1, z, 'polished_blackstone_bricks')
    v.fill(x, y0, z, x, y0, z, 'chiseled_polished_blackstone')
    v.fill(x, y1, z, x, y1, z, 'chiseled_polished_blackstone')
    if lamp:
        dx, dz = STEP[lamp]
        v.set(x + dx, y0 + 4, z + dz, 'polished_blackstone_brick_stairs', facing={NORTH: SOUTH, SOUTH: NORTH, EAST: WEST, WEST: EAST}[lamp],
              half='top')
        v.set(x + dx, y0 + 5, z + dz, 'lantern', hanging=False)


def ember_vault():
    v = Deep(88, 46, 142, VAULT_ROCK)
    f, m = 12, 44  # the floor, and the middle from west to east
    v.box(m - 11, f, 112, m + 11, f + 9, 134, WALLS)                 # the hall of names
    v.box(m - 3, f, 105, m + 3, f + 5, 112, WALLS)
    v.box(m - 16, f, 88, m + 16, f + 6, 105, WALLS)                  # where the watch slept
    v.box(m - 3, f, 84, m + 3, f + 5, 88, WALLS)
    v.box(m - 18, f - 5, 64, m + 18, f + 12, 84, WALLS)              # the bellows
    v.box(m - 3, f, 61, m + 3, f + 6, 64, WALLS)
    v.cave(m, 4, 51, 34, 24, 13, 11)                                 # the lake of fire
    v.box(m - 9, f, 33, m + 9, f + 8, 40, WALLS)                     # before the forge
    v.box(m - 3, f, 31, m + 3, f + 6, 33, WALLS)
    for x, z in circle(m, 17, 14):                                   # the great forge
        for y in range(f, f + 16 - int(math.hypot(x - m, z - 17) / 2.6)):
            v.hollow[x, y, z] = WALLS
    v.rock()

    # -- The hall of names: pillars, a red carpet, stones with the names of the smiths.
    tiles(v, m - 11, 112, m + 11, 134, f - 1)
    for z in (115, 120, 125, 130):
        for x in (m - 7, m + 7):
            pillar(v, x, z, f, f + 9, EAST if x < m else WEST)
    v.fill(m - 1, f, 113, m + 1, f, 131, 'red_carpet')
    for z in (117, 122, 127):
        for x, face in ((m - 11, EAST), (m + 11, WEST)):
            v.fill(x, f, z, x, f + 2, z + 1, 'chiseled_deepslate')
            v.set(x, f + 3, z, 'red_candle', candles=2, lit=True, waterlogged=False)
    v.fill(m - 3, f, 134, m + 3, f + 5, 134, 'iron_bars')            # the way they came is closed
    v.fill(m - 11, f + 9, 123, m + 11, f + 9, 123, 'polished_blackstone_bricks')
    for x in (m - 3, m + 3):
        v.fill(x, f, 112, x, f + 5, 112, 'polished_blackstone_bricks')

    # -- The watch: bunks along the walls, a table, the captain's corner with the spare key.
    tiles(v, m - 16, 88, m + 16, 105, f - 1, ('cobbled_deepslate', 'deepslate_bricks', 'cobbled_deepslate', 'polished_deepslate'))
    v.fill(m - 3, f - 1, 84, m + 3, f - 1, 112, 'polished_deepslate')
    for z in (91, 94, 97, 100, 103):
        for x, head in ((m - 15, WEST), (m + 15, EAST)):
            v.bed(x + (0 if head == WEST else 0), f, z, head, 'gray')
        for x in (m - 16, m + 16):
            v.set(x, f, z + 1, 'dark_oak_planks')
            if z % 2:
                v.set(x, f + 1, z + 1, 'white_candle', candles=1, lit=True, waterlogged=False)
    for x in (m - 9, m + 9):
        for z in (92, 101):
            pillar(v, x, z, f, f + 6, SOUTH if z < 96 else NORTH)
    v.fill(m + 6, f, 96, m + 9, f, 97, 'dark_oak_slab', type='top')
    v.set(m + 7, f + 1, 96, 'lantern', hanging=False)
    for x in (m + 6, m + 9):
        v.set(x, f, 95, 'dark_oak_stairs', facing=NORTH)
        v.set(x, f, 98, 'dark_oak_stairs', facing=SOUTH)
    v.store(m - 12, f, 89, 'up', [('minecraft:tripwire_hook', 1)])
    v.store(m - 13, f, 89, 'up', [('minecraft:bread', 6), ('minecraft:torch', 12)])
    v.fill(m - 14, f, 89, m - 14, f + 1, 89, 'dark_oak_planks')
    v.set(m - 14, f + 2, 89, 'lantern', hanging=False)
    v.set(m + 13, f, 89, 'anvil', facing=NORTH)
    v.set(m + 12, f, 89, 'grindstone', face='floor', facing=SOUTH)

    # -- The vault door, with the lock beside it.
    v.fill(m - 3, f, 86, m + 3, f + 5, 86, 'iron_block')
    v.fill(m, f, 86, m, f + 5, 86, 'polished_blackstone')
    v.fill(m - 3, f + 2, 86, m + 3, f + 2, 86, 'polished_blackstone')
    v.set(m, f + 2, 86, 'gold_block')
    v.fill(m + 5, f, 88, m + 5, f, 88, 'polished_blackstone_bricks')
    v.set(m + 5, f + 1, 88, 'lodestone')
    v.set(m + 5, f + 2, 88, 'polished_blackstone_brick_slab', type='bottom')

    # -- The bellows: a round stand between two channels of fire, and two bellows as high as houses.
    # The wood of the Nether does not burn, and there is lava below it.
    y = f - 1
    tiles(v, m - 18, 64, m + 18, 84, y)
    for x in range(m - 18, m + 19):
        for z in range(64, 85):
            v.fill(x, f - 5, z, x, y - 1, z, 'cobbled_deepslate')
    for x0, x1 in ((m - 18, m - 14), (m + 14, m + 18)):
        v.fill(x0, y, 64, x1, y, 84, 'lava', level=0)
        rim = x1 + 1 if x0 < m else x0 - 1
        v.fill(rim, f, 64, rim, f, 84, 'polished_blackstone_brick_slab', type='bottom')
    for sx in (-1, 1):
        cx = m + sx * 16
        for z in range(70, 79):
            wide = 1 if z in (70, 78) else 2
            v.fill(cx - wide, f + 1, z, cx + wide, f + 1, z, 'crimson_planks')
            for i, what in enumerate(('brown_terracotta', 'orange_terracotta', 'brown_terracotta', 'orange_terracotta')):
                v.fill(cx - wide + i % 2, f + 2 + i, z, cx + wide - i % 2, f + 2 + i, z, what)
            v.fill(cx - wide, f + 6, z, cx + wide, f + 6, z, 'crimson_planks')
        v.fill(cx, f - 1, 70, cx, f, 70, 'polished_blackstone')
        v.fill(cx, f - 1, 78, cx, f, 78, 'polished_blackstone')
        v.fill(cx, f + 7, 74, cx, f + 12, 74, 'iron_bars')
    for x, z in circle(m, 74, 5):
        ring = math.hypot(x - m, z - 74)
        v.set(x, y, z, 'gold_block' if ring < 1 else 'chiseled_polished_blackstone' if ring > 4.4 else 'polished_blackstone_bricks')
    for x in (m - 9, m + 9):
        for z in (67, 81):
            pillar(v, x, z, f, f + 12, EAST if x < m else WEST)

    # -- The lake of fire, with a bridge and two ledges for those who shoot.
    for (x, yy, z), _ in list(v.hollow.items()):
        if yy in (4, 5) and 34 <= z <= 65 and (x, yy, z) not in v.cells:
            v.set(x, yy, z, 'lava', level=0)
    tiles(v, m - 3, 61, m + 3, 63, f - 1)
    for z in range(41, 61):
        for x in range(m - 2, m + 3):
            v.set(x, f - 1, z, 'deepslate_bricks' if abs(x - m) == 2 else TILES[dice(x, z, 62, 4)])
        if z % 4 == 1:
            for x in (m - 2, m + 2):
                v.set(x, f, z, 'polished_blackstone_wall')
                v.set(x, f + 1, z, 'lantern', hanging=False)
        elif not 48 <= z <= 52:
            for x in (m - 2, m + 2):
                v.set(x, f, z, 'polished_blackstone_wall')
    for z in (45, 57):
        v.fill(m - 1, 4, z, m + 1, f - 2, z + 1, 'polished_blackstone_bricks')
    for sx in (-1, 1):
        cx = m + sx * 14
        for x, z in circle(cx, 47, 2):
            v.fill(x, 4, z, x, f, z, 'blackstone')
            v.mix(x, 4, z, x, f, z, 'blackstone', [(30, 'basalt'), (15, 'gilded_blackstone')])
            v.set(x, f, z, 'polished_blackstone')

    # -- Before the forge.
    tiles(v, m - 9, 33, m + 9, 40, f - 1)
    v.fill(m - 9, f, 41, m + 9, f, 41, None)
    for x in range(m - 9, m + 10):
        if abs(x - m) > 2 and (x, f, 40) in v.hollow:
            v.set(x, f, 40, 'polished_blackstone_wall')
    for x in (m - 6, m + 6):
        pillar(v, x, 36, f, f + 8, EAST if x < m else WEST)
    v.fill(m - 3, f, 32, m + 3, f + 6, 32, 'iron_bars')
    for x in (m - 3, m, m + 3):
        v.fill(x, f, 32, x, f + 6, 32, 'polished_blackstone_bricks')

    # -- The great forge: a round floor, fire at the sides, the anvil of the last smith in the north.
    for x, z in circle(m, 17, 14):
        ring = math.hypot(x - m, z - 17)
        v.set(x, f - 1, z, 'chiseled_polished_blackstone' if 7.6 < ring < 8.6 or ring < 1.5 else
              'gilded_blackstone' if 3.6 < ring < 4.5 and dice(x, z, 63, 3) else TILES[dice(x, z, 62, 4)])
    for angle in (30, 70, 110, 150, 210, 330):
        x, z = round(m + 13 * math.cos(math.radians(angle))), round(17 + 13 * math.sin(math.radians(angle)))
        if angle in (70, 110):
            continue
        v.fill(x, f, z, x, f + 9, z, 'polished_blackstone_bricks')
        v.set(x, f + 9, z, 'shroomlight')
        v.set(x, f, z, 'chiseled_polished_blackstone')
    for sx in (-1, 1):
        for z in range(12, 23):
            x = m + sx * 14
            if (x, f, z) in v.hollow:
                v.set(x, f - 1, z, 'lava', level=0)
                v.set(x - sx, f, z, 'polished_blackstone_brick_wall')
                v.set(x, f - 2, z, 'deepslate')
                v.set(x + sx, f - 1, z, 'deepslate')
    v.fill(m - 4, f, 4, m + 4, f, 6, 'polished_blackstone_bricks')
    v.fill(m - 4, f, 7, m + 4, f, 7, 'polished_blackstone_brick_stairs', facing=NORTH)
    v.fill(m - 2, f + 1, 3, m + 2, f + 6, 4, 'polished_blackstone_bricks')
    v.fill(m - 1, f + 2, 4, m + 1, f + 4, 4, 'magma_block')
    v.fill(m, f + 3, 4, m, f + 3, 4, 'shroomlight')
    for x in (m - 3, m + 3):
        v.set(x, f + 1, 5, 'polished_blackstone_wall')
        v.set(x, f + 2, 5, 'lantern', hanging=False)
    for x, z in ((m - 9, 28), (m + 9, 28), (m - 5, 5), (m + 5, 5)):
        if (x, f, z) in v.hollow and (x, f, z) not in v.cells:
            v.set(x, f, z, 'cobblestone_wall')
            v.set(x, f + 1, z, 'lantern', hanging=False)
    v.rubble(f, m - 30, 88, m + 30, 134, 9, ('cobbled_deepslate_slab', 'polished_deepslate_slab'))
    v.glow(f + 3, 0, 40, 15, 5)
    v.glow(f + 5, 41, 61, 12)
    v.glow(f + 3, 62, 140, 14, 5)
    return v


def write(v, title, name):
    v.finish()
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, name + '.schem'), 'wb') as file:
        file.write(v.to_bytes(title))
    print(f'{name}: {v.size}, {len(v.cells)} blocks')


def main():
    write(old_shaft(), 'The Old Shaft', 'old_shaft')
    write(ember_vault(), 'The Ember Vault', 'ember_vault')


if __name__ == '__main__':
    main()
