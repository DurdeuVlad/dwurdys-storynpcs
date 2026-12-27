"""The mining town Karrowmoor that comes with StoryNPCs. Writes its blocks and animals into the mod:
    python3 tools/buildings/karrowmoor.py
Its two dungeons are made by karrowmoor_deep.py. Its people, quests, board and conversations are written by hand in the
same folder, data/storynpcs/zones/mining_town. Their positions count from the north-west corner of the ground, like the
coordinates here.
"""
import math, os, sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blocks import EAST, NORTH, SOUTH, STEP, WEST, circle
from homes import house, house_small, inn, shop, stall2, tier_house1, tier_house2
from village import Village, animal, dice, field, herd_file, keep, light_up, noise, save
from works import guard_tower

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/data/storynpcs/zones/mining_town')
WIDTH, HEIGHT, LENGTH = 144, 50, 128
GROUND = 3
FLOOR = GROUND + 1  # where a person's feet are
SQUARE = 72, 66
MINE = 72           # the middle of the way into the hill
CLIFF = 46          # where the hill begins, seen from the town
ROCK = ('stone', 'stone', 'andesite', 'stone', 'cobblestone', 'stone', 'andesite', 'mossy_cobblestone')
PAVING = ('cobbled_deepslate', 'cobblestone', 'gravel', 'cobblestone', 'andesite', 'tuff')


class Karrowmoor(Village):
    def __init__(self):
        super().__init__(WIDTH, HEIGHT, LENGTH, GROUND)

    def hill(self, x, z):
        """One great crag in the north, steep towards the town; the moor in front of it is level."""
        def rise(distance, width):
            t = max(0.0, min(1.0, distance / width))
            return t * t * (3 - 2 * t)
        side = rise(min(x, WIDTH - 1 - x) - 3, 34)
        back = rise(z - 1, 20)
        front = max(0.0, min(1.0, (CLIFF + 1 - z - 5 * noise(x, z, 6, 3) * (abs(x - MINE) > 9)) / 6))
        crag = 25 * side * back * front * (0.62 + 0.5 * noise(x, z, 11, 5))
        return round(crag)

    def is_wild(self, x, z):
        return z < CLIFF or x < 14 or x > WIDTH - 15 or z > LENGTH - 12 and abs(x - MINE) > 9

    def land(self):
        super().land()
        for (x, z), top in self.top.items():
            if top <= GROUND + 1:
                continue
            low = min(self.top.get((x + dx, z + dz), top) for dx in (-1, 0, 1) for dz in (-1, 0, 1))
            for y in range(GROUND, top + 1):
                steep = top - low > 1
                if y < top - 1 or steep:
                    self.set(x, y, z, ROCK[dice(x + y * 3, z + y, 51, len(ROCK))])
        # Heather and bare earth.
        for (x, z), top in self.top.items():
            if self.name(x, top, z) == 'grass_block' and noise(x, z, 9, 14) > 0.66:
                self.set(x, top, z, ('podzol', 'coarse_dirt', 'grass_block')[dice(x, z, 52, 3)],
                         **({} if dice(x, z, 52, 3) == 1 else {'snowy': False}))


def paving(v, x0, z0, x1, z1):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            v.set(x, GROUND, z, PAVING[dice(x, z, 7, len(PAVING))])
            v.kept_free.add((x, z))


def square(v):
    cx, cz = SQUARE
    for x, z in circle(cx, cz, 13):
        ring = math.hypot(x - cx, z - cz)
        v.set(x, GROUND, z, 'polished_deepslate' if 11.4 < ring < 12.4 or 4.6 < ring < 5.6 else PAVING[dice(x, z, 7, len(PAVING))])
        v.kept_free.add((x, z))
    # The town's sign: an anvil as high as a house, on a step of stone.
    for x, z in circle(cx, cz, 4):
        v.set(x, FLOOR, z, 'polished_deepslate')
    for x, z in circle(cx, cz, 4):
        if any((x + dx, z + dz) not in circle(cx, cz, 4) for dx, dz in STEP.values()):
            v.set(x, FLOOR, z, 'polished_deepslate_slab', type='bottom')
    metal = 'polished_blackstone'
    v.fill(cx - 2, FLOOR + 1, cz - 1, cx + 2, FLOOR + 1, cz + 1, metal)
    v.set(cx - 3, FLOOR + 1, cz, metal + '_stairs', facing=EAST)
    v.set(cx + 3, FLOOR + 1, cz, metal + '_stairs', facing=WEST)
    v.fill(cx - 1, FLOOR + 2, cz, cx + 1, FLOOR + 3, cz, metal)
    v.fill(cx - 2, FLOOR + 3, cz, cx - 2, FLOOR + 3, cz, metal + '_stairs', facing=EAST, half='top')
    v.fill(cx + 2, FLOOR + 3, cz, cx + 2, FLOOR + 3, cz, metal + '_stairs', facing=WEST, half='top')
    v.fill(cx - 3, FLOOR + 4, cz - 1, cx + 2, FLOOR + 5, cz + 1, metal)
    v.fill(cx + 3, FLOOR + 5, cz - 1, cx + 3, FLOOR + 5, cz + 1, metal)
    v.fill(cx + 3, FLOOR + 4, cz, cx + 3, FLOOR + 4, cz, metal + '_stairs', facing=WEST, half='top')
    v.set(cx + 4, FLOOR + 5, cz, metal + '_stairs', facing=WEST, half='top')
    v.fill(cx - 4, FLOOR + 5, cz, cx - 4, FLOOR + 5, cz, metal + '_stairs', facing=EAST, half='top')
    # A hammer lies on it.
    v.fill(cx - 1, FLOOR + 6, cz, cx + 2, FLOOR + 6, cz, 'stripped_dark_oak_log', axis='x')
    v.fill(cx - 2, FLOOR + 6, cz - 1, cx - 2, FLOOR + 6, cz + 1, 'iron_block')
    for x, z in ((cx - 9, cz + 9), (cx + 9, cz + 9), (cx - 9, cz - 9), (cx + 9, cz - 9)):
        v.lamp_post(x, z, 'dark_oak')
    for x, z, facing in ((cx - 4, cz + 9, NORTH), (cx - 3, cz + 9, NORTH), (cx + 3, cz + 9, NORTH), (cx + 4, cz + 9, NORTH)):
        v.set(x, FLOOR, z, 'dark_oak_stairs', facing=SOUTH)


def mine(v):
    """The way into the hill, held by timber, to the gate that is only opened for those who know what they do."""
    inside = 26
    for z in range(inside, CLIFF + 5):
        for x in range(MINE - 5, MINE + 6):
            if v.name(x, FLOOR, z) == 'air' and z > CLIFF - 3:
                v.set(x, GROUND, z, PAVING[dice(x, z, 7, len(PAVING))])
                v.kept_free.add((x, z))
                continue
            wide = 4
            if abs(x - MINE) > wide:
                continue
            v.set(x, GROUND, z, PAVING[dice(x, z, 7, len(PAVING))])
            for y in range(FLOOR, FLOOR + 6):
                v.set(x, y, z, None)
            for y in range(FLOOR + 6, v.size[1]):
                if y <= v.top[x, z] and v.name(x, y, z) == 'air':
                    v.set(x, y, z, 'stone')
            v.kept_free.add((x, z))
    # Walls and a roof of rock where the hill is too low for them.
    for z in range(inside - 1, CLIFF):
        for x in (MINE - 6, MINE - 5, MINE + 5, MINE + 6):
            v.fill(x, FLOOR, z, x, FLOOR + 6, z, 'stone')
            v.mix(x, FLOOR, z, x, FLOOR + 6, z, 'stone', [(30, 'andesite'), (20, 'cobblestone'), (8, 'coal_ore'), (6, 'iron_ore')])
        for x in range(MINE - 5, MINE + 6):
            v.fill(x, FLOOR + 6, z, x, FLOOR + 7, z, 'stone')
    # Its face: a frame of dressed stone with the name of the town in iron.
    z = CLIFF
    for x in (MINE - 6, MINE - 5, MINE + 5, MINE + 6):
        v.fill(x, FLOOR, z, x, FLOOR + 7, z, 'deepslate_bricks')
        v.set(x, FLOOR + 8, z, 'deepslate_brick_slab', type='bottom')
    v.fill(MINE - 4, FLOOR + 6, z, MINE + 4, FLOOR + 8, z, 'deepslate_bricks')
    v.fill(MINE - 4, FLOOR + 9, z, MINE + 4, FLOOR + 9, z, 'deepslate_brick_slab', type='bottom')
    v.set(MINE - 4, FLOOR + 5, z, 'deepslate_brick_stairs', facing=WEST, half='top')
    v.set(MINE + 4, FLOOR + 5, z, 'deepslate_brick_stairs', facing=EAST, half='top')
    v.fill(MINE - 1, FLOOR + 7, z, MINE + 1, FLOOR + 7, z, 'iron_block')
    for x in (MINE - 5, MINE + 5):
        v.set(x, FLOOR + 5, z + 1, 'gray_wall_banner', facing=SOUTH)
        v.set(x, FLOOR, z + 1, 'polished_blackstone_wall')
        v.set(x, FLOOR + 1, z + 1, 'lantern', hanging=False)
    # Timber every five steps.
    for z in range(CLIFF - 3, inside + 2, -5):
        for x in (MINE - 4, MINE + 4):
            v.fill(x, FLOOR, z, x, FLOOR + 4, z, 'stripped_spruce_log', axis='y')
        v.fill(MINE - 4, FLOOR + 5, z, MINE + 4, FLOOR + 5, z, 'spruce_log', axis='x')
        v.lamp(MINE - 3, FLOOR + 4, z)
        v.lamp(MINE + 3, FLOOR + 4, z)
    # The gate: bars, a beam across them, and the dark behind.
    z = inside
    v.fill(MINE - 4, FLOOR, z - 2, MINE + 4, FLOOR + 5, z - 2, 'black_concrete')
    v.fill(MINE - 5, FLOOR, z - 1, MINE + 5, FLOOR + 6, z - 1, 'stone')
    v.fill(MINE - 4, FLOOR, z - 1, MINE + 4, FLOOR + 5, z - 1, None)
    v.fill(MINE - 4, FLOOR, z, MINE + 4, FLOOR + 5, z, 'iron_bars')
    for x in (MINE - 4, MINE, MINE + 4):
        v.fill(x, FLOOR, z, x, FLOOR + 5, z, 'polished_blackstone_bricks')
    v.fill(MINE - 3, FLOOR + 2, z + 1, MINE + 3, FLOOR + 2, z + 1, 'stripped_dark_oak_log', axis='x')
    for x in (MINE - 3, MINE + 3):
        v.set(x, FLOOR, z + 2, 'polished_blackstone_wall')
        v.set(x, FLOOR + 1, z + 2, 'soul_lantern', hanging=False)
    # Rails out of the gate and to the sorting shed.
    for z in range(inside + 3, CLIFF + 8):
        v.set(MINE + 2, FLOOR, z, 'rail', shape='north_south', waterlogged=False)
    v.set(MINE + 2, FLOOR, CLIFF + 8, 'rail', shape='north_east', waterlogged=False)
    for x in range(MINE + 3, MINE + 13):
        v.set(x, FLOOR, CLIFF + 8, 'rail', shape='east_west', waterlogged=False)
        v.set(x, GROUND, CLIFF + 8, 'gravel')
        v.kept_free.add((x, CLIFF + 8))
    # What waits for a hand: tools and lamps.
    for x, z, dy, what, props in ((MINE - 4, 41, 0, 'barrel', dict(facing='up')), (MINE - 4, 40, 0, 'barrel', dict(facing=EAST)),
                                  (MINE - 4, 41, 1, 'lantern', dict(hanging=False)), (MINE + 4, 34, 0, 'coal_block', {}),
                                  (MINE + 4, 35, 0, 'raw_iron_block', {}), (MINE - 4, 31, 0, 'crafting_table', {}),
                                  (MINE - 4, 30, 0, 'barrel', dict(facing='up'))):
        v.set(x, FLOOR + dy, z, what, **props)


def headframe(v):
    """The winding tower over the old shaft: four slanting legs and a wheel that everybody sees from the moor."""
    cx, cz = 91, 51
    for i in range(13):
        d = 5 - i * 3 // 12
        for sx in (-1, 1):
            for sz in (-1, 1):
                v.set(cx + sx * d, FLOOR + i, cz + sz * min(d, 4), 'spruce_log', axis='y')
    for y, d in ((FLOOR + 4, 4), (FLOOR + 9, 3)):
        for sz in (-1, 1):
            v.fill(cx - d + 1, y, cz + sz * d, cx + d - 1, y, cz + sz * d, 'stripped_spruce_log', axis='x')
        for sx in (-1, 1):
            v.fill(cx + sx * d, y, cz - d + 1, cx + sx * d, y, cz + d - 1, 'stripped_spruce_log', axis='z')
    v.fill(cx - 3, FLOOR + 13, cz - 3, cx + 3, FLOOR + 13, cz + 3, 'dark_oak_slab', type='bottom')
    for x in (cx - 1, cx + 1):
        v.fill(x, FLOOR + 14, cz, x, FLOOR + 17, cz, 'spruce_fence')
    for y in range(-3, 4):
        for z in range(-3, 4):
            r = math.hypot(y, z)
            if 2.4 < r < 3.5:
                v.set(cx, FLOOR + 17 + y, cz + z, 'polished_blackstone')
            elif r < 0.5:
                v.set(cx, FLOOR + 17, cz, 'iron_block')
            elif y == 0 or z == 0:
                v.set(cx, FLOOR + 17 + y, cz + z, 'dark_oak_fence')
    v.set(cx, FLOOR + 13, cz, None)
    v.fill(cx, FLOOR + 4, cz, cx, FLOOR + 13, cz, 'iron_bars')
    # The bucket hangs over a shaft that is closed with planks.
    v.fill(cx - 1, FLOOR + 2, cz - 1, cx + 1, FLOOR + 3, cz + 1, 'barrel', facing='up')
    v.fill(cx - 2, GROUND, cz - 2, cx + 2, GROUND, cz + 2, 'dark_oak_planks')
    for x in range(cx - 3, cx + 4):
        for z in (cz - 3, cz + 3):
            v.set(x, FLOOR, z, 'spruce_fence')
    for z in range(cz - 2, cz + 3):
        for x in (cx - 3, cx + 3):
            v.set(x, FLOOR, z, 'spruce_fence')
    keep(v, cx - 7, cz - 7, cx + 7, cz + 6)


def forge(v):
    """Where Haldor and Ulla work: a long hall of dark stone, open to the square, with a furnace as high as a tower."""
    x0, x1, z0, z1 = 92, 113, 60, 74
    mid = (z0 + z1) // 2
    paving(v, x0 - 3, z0 - 1, x1, z1 + 1)
    v.fill(x0, GROUND, z0, x1, GROUND, z1, 'polished_deepslate')
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR + 6, 'deepslate_bricks')
    v.mix(x0, FLOOR, z0, x1, FLOOR + 6, z1, 'deepslate_bricks', [(18, 'cracked_deepslate_bricks'), (15, 'cobbled_deepslate')])
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR, 'polished_deepslate')
    v.fill(x0 + 1, FLOOR, z0 + 1, x1 - 1, FLOOR + 6, z1 - 1, None)
    for x in (x0, x0 + 7, x0 + 14, x1):
        for z in (z0, z1):
            v.fill(x, FLOOR, z, x, FLOOR + 6, z, 'dark_oak_log', axis='y')
            v.fill(x, FLOOR, z + (1 if z == z1 else -1), x, FLOOR + 2, z + (1 if z == z1 else -1), 'cobbled_deepslate')
            v.set(x, FLOOR + 3, z + (1 if z == z1 else -1), 'cobbled_deepslate_stairs', facing=NORTH if z == z1 else SOUTH)
    for x in (x0 + 3, x0 + 10, x0 + 17):
        for z in (z0, z1):
            v.fill(x, FLOOR + 2, z, x + 1, FLOOR + 4, z, 'iron_bars')
    # Three wide openings to the square.
    for a, b in ((z0 + 1, z0 + 3), (mid - 2, mid + 2), (z1 - 3, z1 - 1)):
        v.fill(x0, FLOOR, a, x0, FLOOR + 4, b, None)
        v.set(x0, FLOOR + 4, a, 'deepslate_brick_stairs', facing=NORTH, half='top')
        v.set(x0, FLOOR + 4, b, 'deepslate_brick_stairs', facing=SOUTH, half='top')
    v.gable(x0, z0, x1, z1, FLOOR + 7, 'x', 'deepslate_tile', 'deepslate_bricks', 'dark_oak')
    for x in range(x0 + 4, x1 - 3, 5):
        v.fill(x, FLOOR + 7, z0 + 1, x, FLOOR + 7, z1 - 1, 'dark_oak_log', axis='z')
        for z in (z0 + 4, z1 - 4):
            v.lamp(x, FLOOR + 6, z)
    v.set(x0 - 1, FLOOR + 6, mid, 'gray_wall_banner', facing=WEST)
    # The furnace at the far end, and its chimney. What glows is magma behind bars: it sets nothing on fire.
    f0, f1 = x1 - 4, x1 + 2
    v.fill(f0, FLOOR, mid - 3, f1, FLOOR + 8, mid + 3, 'polished_blackstone_bricks')
    v.mix(f0, FLOOR, mid - 3, f1, FLOOR + 8, mid + 3, 'polished_blackstone_bricks', [(25, 'cracked_polished_blackstone_bricks')])
    v.fill(f0 + 1, FLOOR + 9, mid - 2, f1 - 1, FLOOR + 17, mid + 2, 'bricks')
    v.mix(f0 + 1, FLOOR + 9, mid - 2, f1 - 1, FLOOR + 17, mid + 2, 'bricks', [(20, 'cracked_polished_blackstone_bricks')])
    v.ring(f0 + 1, mid - 2, f1 - 1, mid + 2, FLOOR + 18, FLOOR + 18, 'polished_blackstone_bricks')
    v.fill(f0 + 2, FLOOR + 18, mid - 1, f1 - 2, FLOOR + 18, mid + 1, 'campfire', facing=NORTH, lit=True, signal_fire=False)
    v.fill(f0 + 2, FLOOR + 17, mid - 1, f1 - 2, FLOOR + 17, mid + 1, 'hay_block', axis='y')
    v.fill(f0, FLOOR + 1, mid - 1, f0, FLOOR + 3, mid + 1, 'iron_bars')
    v.fill(f0 + 1, FLOOR + 1, mid - 1, f0 + 1, FLOOR + 3, mid + 1, 'magma_block')
    v.set(f0 + 1, FLOOR + 2, mid, 'shroomlight')
    v.set(f0, FLOOR + 4, mid, 'chiseled_polished_blackstone')
    for z in (mid - 3, mid + 3):
        v.set(f0 - 1, FLOOR, z, 'blast_furnace', facing=WEST, lit=True)
        v.set(f0 - 1, FLOOR + 1, z, 'polished_blackstone_brick_slab', type='bottom')
    # Two workplaces: Ulla's in front for everybody, Haldor's at the fire.
    for x, z, dy, what, props in (
            (x0 + 4, z0 + 4, 0, 'anvil', dict(facing=NORTH)), (x0 + 2, z0 + 1, 0, 'smithing_table', {}),
            (x0 + 4, z0 + 1, 0, 'barrel', dict(facing='up')), (x0 + 5, z0 + 1, 0, 'barrel', dict(facing=SOUTH)),
            (x0 + 6, z0 + 1, 0, 'grindstone', dict(face='floor', facing=SOUTH)),
            (x0 + 8, z0 + 1, 0, 'raw_iron_block', {}), (x0 + 9, z0 + 1, 0, 'raw_iron_block', {}),
            (x0 + 8, z0 + 1, 1, 'raw_iron_block', {}), (x0 + 11, z0 + 1, 0, 'coal_block', {}),
            (x0 + 12, z0 + 1, 0, 'coal_block', {}), (x0 + 12, z0 + 1, 1, 'coal_block', {}),
            (x1 - 9, mid - 1, 0, 'anvil', dict(facing=NORTH)), (x1 - 6, mid + 4, 0, 'water_cauldron', dict(level=3)),
            (x1 - 8, z1 - 1, 0, 'smithing_table', {}), (x1 - 7, z1 - 1, 0, 'barrel', dict(facing=NORTH)),
            (x0 + 8, z1 - 1, 0, 'iron_block', {}), (x0 + 9, z1 - 1, 0, 'gold_block', {}), (x0 + 10, z1 - 1, 0, 'iron_block', {}),
            (x0 + 9, z1 - 1, 1, 'iron_block', {}), (x0 + 3, z1 - 1, 0, 'barrel', dict(facing='up')),
            (x0 + 4, z1 - 1, 0, 'dark_oak_planks', {}), (x0 + 5, z1 - 1, 0, 'dark_oak_planks', {})):
        v.set(x, FLOOR + dy, z, what, **props)
    keep(v, x0 - 4, z0 - 2, x1 + 4, z1 + 2)


def slag(v):
    """What the furnace leaves behind."""
    for cx, cz, r, high in ((123, 66, 5, 4), (126, 74, 4, 3), (121, 56, 3, 2)):
        for x, z in circle(cx, cz, r):
            tall = round(high * (1 - (math.hypot(x - cx, z - cz) / (r + 0.6)) ** 2) + noise(x, z, 3, 4) - 0.5)
            for y in range(max(0, tall)):
                v.set(x, FLOOR + y, z, ('cobbled_deepslate', 'basalt', 'gravel', 'blackstone', 'tuff')[dice(x + y, z, 53, 5)])
            v.kept_free.add((x, z))


def auction_hall(v):
    """Benches in front of a stage, under a roof of green copper that everybody finds."""
    x0, x1, z0, z1 = 28, 50, 58, 74
    mid = (z0 + z1) // 2
    paving(v, x1 + 1, z0 + 2, x1 + 3, z1 - 2)
    v.fill(x0, GROUND, z0, x1, GROUND, z1, 'dark_oak_planks')
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR + 5, 'white_terracotta')
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR, 'stone_bricks')
    v.fill(x0 + 1, FLOOR, z0 + 1, x1 - 1, FLOOR + 5, z1 - 1, None)
    for x in range(x0, x1 + 1, 11):
        for z in (z0, z1):
            v.fill(x, FLOOR, z, x, FLOOR + 5, z, 'dark_oak_log', axis='y')
    for z in (z0, z1):
        v.fill(x0 + 1, FLOOR + 5, z, x1 - 1, FLOOR + 5, z, 'stripped_dark_oak_log', axis='x')
        for x in (x0 + 3, x0 + 7, x0 + 14, x0 + 18):
            v.fill(x, FLOOR + 1, z, x + 1, FLOOR + 3, z, 'glass_pane')
    for x in (x0, x1):
        v.fill(x, FLOOR + 5, z0 + 1, x, FLOOR + 5, z1 - 1, 'stripped_dark_oak_log', axis='z')
    # An arcade towards the square.
    for a, b in ((z0 + 2, z0 + 4), (mid - 2, mid + 2), (z1 - 4, z1 - 2)):
        v.fill(x1, FLOOR, a, x1, FLOOR + 4, b, None)
        v.set(x1, FLOOR + 4, a, 'dark_oak_stairs', facing=NORTH, half='top')
        v.set(x1, FLOOR + 4, b, 'dark_oak_stairs', facing=SOUTH, half='top')
    for z in (mid - 3, mid + 3):
        v.set(x1 + 1, FLOOR + 3, z, 'yellow_wall_banner', facing=EAST)
    v.hip(x0, z0, x1, z1, FLOOR + 6, 'waxed_oxidized_cut_copper', cap='waxed_oxidized_cut_copper', eave=1)
    # The stage with the desk of the auctioneer, and what is on offer today.
    v.fill(x0 + 1, FLOOR, z0 + 3, x0 + 5, FLOOR, z1 - 3, 'spruce_planks')
    v.fill(x0 + 6, FLOOR, z0 + 3, x0 + 6, FLOOR, z1 - 3, 'spruce_stairs', facing=WEST)
    v.set(x0 + 5, FLOOR + 1, mid - 1, 'lectern', facing=EAST, has_book=False, powered=False)
    for z, thing, props in ((z0 + 4, 'gold_block', {}), (z0 + 6, 'amethyst_block', {}), (z1 - 6, 'decorated_pot', dict(facing=EAST)),
                            (z1 - 4, 'lapis_block', {})):
        v.set(x0 + 1, FLOOR + 1, z, 'polished_andesite')
        v.set(x0 + 1, FLOOR + 2, z, thing, **props)
    v.fill(x0 + 1, FLOOR + 4, mid - 2, x0 + 1, FLOOR + 5, mid + 2, 'yellow_wool')
    v.fill(x0 + 1, FLOOR + 4, mid - 1, x0 + 1, FLOOR + 5, mid + 1, 'green_wool')
    for x in (x0 + 9, x0 + 12, x0 + 15, x0 + 18):
        v.fill(x, FLOOR, z0 + 3, x, FLOOR, mid - 2, 'spruce_stairs', facing=EAST)
        v.fill(x, FLOOR, mid + 2, x, FLOOR, z1 - 3, 'spruce_stairs', facing=EAST)
    v.fill(x0 + 7, FLOOR, mid, x1, FLOOR, mid, 'green_carpet')
    for x in (x0 + 4, x0 + 11, x0 + 18):
        v.fill(x, FLOOR + 6, z0 + 1, x, FLOOR + 6, z1 - 1, 'dark_oak_log', axis='z')
        for z in (mid - 4, mid + 4):
            v.lamp(x, FLOOR + 5, z)
    keep(v, x0 - 2, z0 - 2, x1 + 3, z1 + 2)


def counting_house(v):
    """The paymaster sits behind a counter, and the gold behind bars."""
    x0, x1, z0, z1 = 50, 60, 42, 49
    for x in range(x0 - 1, x1 + 2):
        for z in range(z0 - 1, z1 + 3):
            for y in range(FLOOR, HEIGHT):
                v.set(x, y, z, None)
            v.top[x, z] = GROUND
            v.set(x, GROUND, z, PAVING[dice(x, z, 7, len(PAVING))])
            v.kept_free.add((x, z))
    v.fill(x0, GROUND, z0, x1, GROUND, z1, 'polished_andesite')
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR + 4, 'stone_bricks')
    v.frame(x0, z0, x1, z1, FLOOR, FLOOR + 4, 'dark_oak_log')
    v.fill(x0 + 1, FLOOR, z0 + 1, x1 - 1, FLOOR + 4, z1 - 1, None)
    v.fill(x0 + 2, FLOOR, z1, x1 - 2, FLOOR + 3, z1, None)
    v.fill(x0 + 2, FLOOR + 3, z1, x0 + 2, FLOOR + 3, z1, 'dark_oak_stairs', facing=WEST, half='top')
    v.fill(x1 - 2, FLOOR + 3, z1, x1 - 2, FLOOR + 3, z1, 'dark_oak_stairs', facing=EAST, half='top')
    v.hip(x0, z0, x1, z1, FLOOR + 5, 'deepslate_tile', eave=1)
    v.fill(x0 + 1, FLOOR + 5, z0 + 1, x1 - 1, FLOOR + 5, z1 - 1, 'dark_oak_planks')
    v.fill(x0 + 1, FLOOR, z0 + 3, x1 - 1, FLOOR + 4, z0 + 3, 'iron_bars')
    for x, dy, thing in ((x0 + 1, 0, 'gold_block'), (x0 + 2, 0, 'gold_block'), (x0 + 1, 1, 'gold_block'), (x1 - 1, 0, 'raw_gold_block'),
                         (x1 - 2, 0, 'emerald_block'), (x1 - 1, 1, 'gold_block'), (x0 + 5, 0, 'iron_block')):
        v.set(x, FLOOR + dy, z0 + 1, thing)
    v.fill(x0 + 3, FLOOR, z1 - 1, x0 + 4, FLOOR, z1 - 1, 'stripped_dark_oak_log', axis='x')
    v.fill(x1 - 4, FLOOR, z1 - 1, x1 - 3, FLOOR, z1 - 1, 'stripped_dark_oak_log', axis='x')
    v.set(x0 + 3, FLOOR + 1, z1 - 1, 'lantern', hanging=False)
    v.set(x1 - 3, FLOOR + 1, z1 - 1, 'lantern', hanging=False)


def boards(v):
    """Work beside the steward, names on the other side of the way to the mine."""
    for x in (63, 65):
        v.holding(x, FLOOR, 52, 'quest_board', SOUTH, {'board': 'karrowmoor:mine_work'})
    for z, settings in ((78, dict(by='DUNGEONS', title='Most dungeons', titleColor=0xFF9A5A)),
                        (82, dict(by='COINS', title='Richest in town', titleColor=0xFFD75E)),
                        (86, dict(by='NPC_DEFEATS', target='karrowmoor:last_smith', title='The Last Smith', titleColor=0x7FD1FF))):
        v.holding(63, FLOOR, z, 'ranking_board', EAST, {**settings, 'lines': 5, 'size': 'LARGE', 'lit': True})
        for i in (-1, 0, 1):
            v.fill(62, FLOOR, z + i, 62, FLOOR + 2, z + i, 'spruce_planks')
    v.fill(62, FLOOR + 3, 77, 62, FLOOR + 3, 87, 'dark_oak_slab', type='bottom')
    for z in (80, 84):
        v.fill(62, FLOOR, z, 62, FLOOR + 2, z, 'dark_oak_log', axis='y')
    paving(v, 63, 77, 65, 87)
    keep(v, 61, 75, 66, 89)
    keep(v, 61, 50, 67, 54)
    v.lamp_post(61, 52, 'dark_oak')


def houses(v):
    at = {}
    at['inn'] = v.stamp(inn(), 84, 82, 0)
    at['shop'] = v.stamp(shop(), 44, 82, 0)
    at['house'] = v.stamp(house(), 16, 82, 1)
    at['cottage'] = v.stamp(house_small(), 22, 40, 3)
    at['row'] = v.stamp(tier_house1(), 114, 42, 1)
    at['garden'] = v.stamp(tier_house2(), 114, 84, 1)
    at['tower'] = v.stamp(guard_tower(), 52, 106, 2)
    at['lamps'] = v.stamp(stall2(), 80, 77, 0)
    return at


def gate(v):
    """Two posts of stone with a beam between them: whoever comes in walks under a pickaxe."""
    for x in (66, 78):
        v.fill(x - 1, FLOOR, 110, x + 1, FLOOR + 2, 112, 'cobbled_deepslate')
        v.fill(x, FLOOR + 3, 111, x, FLOOR + 7, 111, 'dark_oak_log', axis='y')
        for out, (dx, dz) in STEP.items():
            v.set(x + dx, FLOOR + 3, 111 + dz, 'cobbled_deepslate_stairs',
                  facing={NORTH: SOUTH, SOUTH: NORTH, EAST: WEST, WEST: EAST}[out])
        v.set(x, FLOOR + 5, 112, 'gray_wall_banner', facing=SOUTH)
    v.fill(65, FLOOR + 8, 111, 79, FLOOR + 8, 111, 'stripped_dark_oak_log', axis='x')
    v.fill(72, FLOOR + 5, 111, 72, FLOOR + 9, 111, 'spruce_fence')
    for x, y in ((69, 9), (70, 10), (71, 10), (72, 10), (73, 10), (74, 10), (75, 9)):
        v.set(x, FLOOR + y, 111, 'iron_block')
    for x in (68, 76):
        v.lamp(x, FLOOR + 7, 111)
    keep(v, 64, 108, 80, 114)


def ways(v):
    town = ('gravel', 'cobblestone', 'dirt_path', 'gravel', 'andesite', 'coarse_dirt')
    v.path([(72, 127), (72, 78)], 5, town)
    v.path([(72, 54), (72, 47)], 7, town)
    v.path([(84, 67), (90, 67)], 5, town)
    v.path([(60, 66), (53, 66)], 5, town)
    v.path([(64, 58), (56, 52), (56, 51)], 3, town)
    v.path([(80, 58), (86, 58), (91, 59)], 3, town)
    v.path([(72, 81), (97, 81)], 3, town)          # the inn
    v.path([(72, 92), (52, 80), (51, 82)], 3, town)
    v.path([(51, 80), (38, 80), (37, 91)], 3)      # the farm
    v.path([(54, 58), (40, 52), (34, 46)], 3)      # the cottage
    v.path([(112, 57), (112, 46)], 3)
    v.path([(92, 57), (112, 57)], 3)
    v.path([(97, 80), (112, 80), (112, 90)], 3)
    v.path([(72, 104), (58, 104)], 2)


def details(v):
    for x, z in ((69, 92), (75, 98), (69, 104), (76, 120), (68, 120), (56, 78), (100, 80), (110, 78), (40, 78), (44, 54),
                 (108, 55), (82, 56), (79, 45), (64, 47), (38, 94), (110, 92)):
        if v.name(x, FLOOR, z) == 'air':
            v.lamp_post(x, z, 'dark_oak')
    field(v, 28, 104, 47, 114, (('potatoes', 7), ('beetroots', 3), ('wheat', 7)), (47, 107, EAST))
    v.fence(92, 104, 104, 112, 'spruce', (92, 108, WEST))
    keep(v, 91, 103, 105, 113)
    v.set(103, FLOOR, 105, 'hay_block', axis='x')
    v.path([(74, 107), (90, 108)], 2)
    v.path([(50, 107), (68, 107)], 2)
    # Ore from the last shift, beside the end of the rails.
    for x, z, dy, what in ((85, 54, 0, 'raw_iron_block'), (86, 55, 0, 'raw_copper_block'), (85, 55, 0, 'coal_block'), (85, 55, 1, 'raw_iron_block')):
        v.set(x, FLOOR + dy, z, what)


def animals(v, at):
    places = [('goat', 95, 107), ('goat', 99, 110), ('sheep', 101, 107), ('chicken', 97, 109), ('chicken', 94, 110)]
    v.stands += [(x, FLOOR, z) for _, x, z in places]
    gx, gy, gz = at['inn'](21, 1, 11)
    v.stands.append((gx, gy, gz))
    return herd_file([animal('cat', gx + 0.5, gy, gz + 0.5), *(animal(kind, x + 0.5, FLOOR, z + 0.5) for kind, x, z in places)])


def karrowmoor():
    v = Karrowmoor()
    v.land()
    square(v)
    mine(v)
    counting_house(v)
    headframe(v)
    forge(v)
    slag(v)
    auction_hall(v)
    boards(v)
    at = houses(v)
    gate(v)
    ways(v)
    details(v)
    v.grow()
    light_up(v, WIDTH)
    return v, animals(v, at)


def main():
    v, herd = karrowmoor()
    save(v, 'Karrowmoor', herd, OUT)


if __name__ == '__main__':
    main()
