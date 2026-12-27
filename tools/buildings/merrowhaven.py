"""The harbour town Merrowhaven, the market town that comes with StoryNPCs. Writes its blocks and animals into the mod:
    python3 tools/buildings/merrowhaven.py
Its people, quests, boards, events and conversations are written by hand in the same folder,
data/storynpcs/zones/market_town. Their positions count from the north-west corner of the ground, like the
coordinates here.
"""
import json, math, os, sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blocks import EAST, NORTH, SOUTH, STEP, WEST, circle, string
from homes import (bakery, guild_house, house, house_small, inn, shop, stall, stall2, stall3, tier_house1, tier_house2,
                   tier_house3)
from village import Village, animal, dice, field, herd_file, keep, light_up, noise, save, scarecrow
from works import gate, guard_tower, lighthouse, ship, wall

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/data/storynpcs/zones/market_town')
WIDTH, HEIGHT, LENGTH = 176, 46, 104
GROUND = 6          # the grass; the lake is five blocks deep
FLOOR = GROUND + 1  # where a person's feet are
SQUARE = 80, 52
GATE = 108          # the town ends behind it
COURT = 152, 24     # the court of the toll house
WRECK = 160, 90


def lake(x, z):
    """Below 1 is water; the smaller, the deeper."""
    return math.hypot((x - 27) / 22, (z - 63) / 32) + (noise(x, z, 9, 5) - 0.5) * 0.22


class Merrowhaven(Village):
    def __init__(self):
        super().__init__(WIDTH, HEIGHT, LENGTH, GROUND)

    def hill(self, x, z):
        """The town, the road, the toll house and the glade of the wagon are level; around them are hills."""
        def rise(distance, width):
            return max(0.0, min(1.0, distance / width))
        edge = rise(min(WIDTH - 1 - x, z, LENGTH - 1 - z), 9)
        road = rise(abs(z - 52) - 4, 7)
        court = rise(math.hypot(x - COURT[0], z - COURT[1]) - 18, 7)
        north = rise(math.hypot(x - 152, max(0, z - 24)) - 5, 7) if z > 24 else 1
        glade = rise(math.hypot(x - WRECK[0], z - WRECK[1]) - 8, 7)
        trail = rise(abs(x - trail_at(z)) - 3, 6) if z > 52 else 1
        return round(7 * edge * road * court * north * glade * trail * rise(x - GATE - 13, 9)
                     * (0.35 + 0.65 * noise(x, z, 13, 5)))

    def is_wild(self, x, z):
        return x > GATE + 14

    def holding(self, x, y, z, kind, facing, settings):
        """A board that stands on the ground; the front looks to facing."""
        self.set(x, y, z, 'storynpcs:' + kind, facing=facing, standing=True)
        self.hold[x, y, z] = 'storynpcs:' + kind, [string('Settings', json.dumps(settings, separators=(',', ':')))]


def trail_at(z):
    """Where the trail from the road to the wagon runs."""
    return 150 + (z - 52) / 38 * 10 + 4 * math.sin((z - 52) / 38 * math.pi * 2)


# ---- the water ----

def water(v):
    for x in range(2, 58):
        for z in range(24, 101):
            far = lake(x, z)
            if far < 1:
                depth = max(1, min(5, round((1 - far) * 16)))
                v.fill(x, GROUND - depth, z, x, GROUND - depth, z,
                       'sand' if depth < 4 else ('gravel', 'clay', 'sand', 'gravel')[dice(x, z, 13, 4)])
                v.fill(x, GROUND - depth + 1, z, x, GROUND, z, 'water', level=0)
                if depth > 2 and dice(x, z, 17, 5) == 0:
                    v.set(x, GROUND - depth + 1, z, 'seagrass')
                v.kept_free.add((x, z))
            elif far < 1.09:
                v.set(x, GROUND, z, 'sand')
                if x < 40 and dice(x, z, 15, 5) == 0:
                    v.fill(x, FLOOR, z, x, FLOOR + dice(x, z, 16, 2), z, 'sugar_cane', age=0)
                v.kept_free.add((x, z))


def quay(v):
    """A stone edge along the town, a pier out to the ship, and what waits to be loaded."""
    stones = ('stone_bricks', 'cobblestone', 'andesite', 'stone_bricks', 'polished_andesite', 'mossy_stone_bricks')
    for x in range(44, 54):
        for z in range(42, 85):
            v.fill(x, 1, z, x, GROUND - 1, z, 'cobblestone')
            v.set(x, GROUND, z, stones[dice(x, z, 7, len(stones))])
            v.set(x, FLOOR, z, None)
            v.kept_free.add((x, z))
    for z in range(42, 85, 6):
        v.set(44, FLOOR, z, 'stripped_dark_oak_log', axis='y')
    # The pier. The ship lies along its end.
    for x in range(29, 44):
        for z in range(72, 76):
            v.set(x, GROUND, z, 'spruce_planks')
    for x in range(29, 32):
        for z in range(76, 87):
            v.set(x, GROUND, z, 'spruce_planks')
    for x, z in ((43, 72), (43, 75), (37, 72), (37, 75), (32, 72), (32, 76), (32, 81), (32, 86), (29, 86)):
        v.fill(x, 1, z, x, FLOOR, z, 'spruce_log', axis='y')
    for x, z in ((37, 72), (32, 81), (43, 75), (29, 86)):
        v.set(x, FLOOR + 1, z, 'lantern', hanging=False)
    # A small pier to fish from.
    for x in range(34, 44):
        for z in (54, 55):
            v.set(x, GROUND, z, 'spruce_planks')
    for x, z in ((34, 53), (34, 56), (39, 56)):
        v.fill(x, 1, z, x, FLOOR, z, 'spruce_log', axis='y')
    v.set(34, FLOOR + 1, 53, 'lantern', hanging=False)
    v.set(39, FLOOR, 54, 'barrel', facing='up')
    # The harbour bell in its frame, at the head of the pier.
    v.fill(46, FLOOR, 69, 46, FLOOR + 2, 69, 'spruce_fence')
    v.fill(48, FLOOR, 69, 48, FLOOR + 2, 69, 'spruce_fence')
    v.fill(46, FLOOR + 3, 69, 48, FLOOR + 3, 69, 'stripped_spruce_log', axis='x')
    v.set(47, FLOOR + 2, 69, 'bell', facing=NORTH, attachment='ceiling', powered=False)
    # Goods.
    for x, z, dy, what, props in (
            (46, 78, 0, 'barrel', dict(facing='up')), (47, 78, 0, 'barrel', dict(facing='up')),
            (46, 79, 0, 'barrel', dict(facing=EAST)), (46, 78, 1, 'barrel', dict(facing='up')),
            (47, 80, 0, 'hay_block', dict(axis='z')), (46, 81, 0, 'white_wool', {}), (46, 82, 0, 'blue_wool', {}),
            (46, 81, 1, 'red_wool', {}), (52, 82, 0, 'barrel', dict(facing='up')), (52, 83, 0, 'barrel', dict(facing='up')),
            (46, 48, 0, 'barrel', dict(facing='up')), (46, 49, 0, 'barrel', dict(facing='up')),
            (46, 49, 1, 'barrel', dict(facing=EAST)), (47, 49, 0, 'melon', {}), (46, 50, 0, 'melon', {}),
            (46, 45, 0, 'hay_block', dict(axis='x')), (46, 44, 0, 'hay_block', dict(axis='x')),
            (46, 44, 1, 'hay_block', dict(axis='z')), (31, 85, 0, 'barrel', dict(facing='up')),
            (31, 84, 0, 'barrel', dict(facing=WEST))):
        v.set(x, FLOOR + dy, z, what, **props)
    # A crane with a load of barrels.
    v.fill(45, FLOOR, 61, 45, FLOOR + 5, 61, 'stripped_dark_oak_log', axis='y')
    v.set(45, FLOOR, 61, 'cobblestone')
    v.fill(40, FLOOR + 6, 61, 47, FLOOR + 6, 61, 'stripped_spruce_log', axis='x')
    v.set(46, FLOOR + 5, 61, 'spruce_stairs', facing=WEST, half='top')
    v.set(44, FLOOR + 5, 61, 'spruce_stairs', facing=EAST, half='top')
    v.fill(41, FLOOR + 3, 61, 41, FLOOR + 5, 61, 'spruce_fence')
    v.fill(40, FLOOR + 2, 61, 42, FLOOR + 2, 61, 'barrel', facing='up')
    v.set(47, FLOOR + 5, 61, 'cobblestone_wall')


# ---- the town ----

def square(v):
    cx, cz = SQUARE
    stones = ('stone_bricks', 'cobblestone', 'andesite', 'stone_bricks', 'cracked_stone_bricks', 'polished_andesite',
              'cobblestone', 'mossy_cobblestone')
    for x, z in circle(cx, cz, 13):
        ring = math.hypot(x - cx, z - cz)
        ray = ring > 4 and min(abs(x - cx), abs(z - cz)) == 0
        v.set(x, GROUND, z, 'polished_andesite' if 10.5 < ring < 11.5 or 3.5 < ring < 4.5 or ray
              else stones[dice(x, z, 7, len(stones))])
        v.kept_free.add((x, z))
    # The basin of the winter fire: a ring of stone around embers that never go out.
    for x, z in circle(cx, cz, 2):
        rim = (x + 1, z) not in circle(cx, cz, 2) or (x - 1, z) not in circle(cx, cz, 2) \
            or (x, z + 1) not in circle(cx, cz, 2) or (x, z - 1) not in circle(cx, cz, 2)
        v.set(x, GROUND, z, 'stone_bricks')
        if rim:
            v.set(x, FLOOR, z, 'stone_brick_slab', type='bottom')
    for x, z in ((cx - 1, cz), (cx + 1, cz), (cx, cz - 1), (cx, cz + 1)):
        v.set(x, FLOOR, z, 'spruce_log', axis='x' if z == cz else 'z')
    v.set(cx, FLOOR, cz, 'hay_block', axis='y')
    v.set(cx, FLOOR + 1, cz, 'campfire', facing=NORTH, lit=True, signal_fire=True)
    for x, z in ((cx - 9, cz - 9), (cx + 13, cz - 6), (cx - 9, cz + 9), (cx + 9, cz + 9)):
        banner_post(v, x, z)
    for x, z, facing in ((cx - 5, cz + 6, NORTH), (cx - 4, cz + 6, NORTH), (cx + 4, cz + 6, NORTH), (cx + 5, cz + 6, NORTH)):
        v.set(x, FLOOR, z, 'spruce_stairs', facing=SOUTH)


def banner_post(v, x, z):
    """A lamp post with the colors of the town."""
    v.lamp_post(x, z)
    y = v.feet(x, z)
    v.set(x, y + 3, z, 'spruce_planks')
    v.set(x, y + 4, z, 'lantern', hanging=False)
    for out, (dx, dz) in STEP.items():
        v.set(x + dx, y + 3, z + dz, ('blue' if dx else 'white') + '_wall_banner', facing=out)


def houses(v):
    """Each front door looks at the nearest way."""
    at = {}
    at['hall'] = v.stamp(guild_house(), 63, 4, 2)
    at['inn'] = v.stamp(inn(), 50, 70, 0)
    at['bakery'] = v.stamp(bakery(), 55, 37, 1)
    at['shop'] = v.stamp(shop(), 94, 60, 3)
    at['house'] = v.stamp(house(), 38, 6, 2)
    at['garden'] = v.stamp(tier_house2(), 84, 80, 1)
    at['cottage'] = v.stamp(house_small(), 96, 81, 0)
    at['row'] = v.stamp(tier_house1(), 62, 90, 1)
    at['lighthouse'] = v.stamp(lighthouse(), 6, 7, 2)
    at['ship'] = v.stamp(ship(), 16, 50, 2, y=GROUND - 4)
    at['gate'] = v.stamp(gate(), GATE, 38, 1)
    v.stamp(wall(), GATE + 3, 23, 1)
    v.stamp(wall(), GATE + 3, 67, 1)
    at['north_tower'] = v.stamp(guard_tower(), GATE, 10, 3)
    at['south_tower'] = v.stamp(guard_tower(), GATE, 82, 3)
    at['fish'] = v.stamp(stall(), 48, 62, 3)
    v.stamp(stall2(), 68, 56, 1)
    at['fair'] = v.stamp(stall3(), 87, 59, 3)
    v.stamp(stall(), 68, 43, 1)
    return at


def smithy(v):
    """An open workshop beside the road to the gate."""
    x0, z0 = 97, 40
    v.fill(x0, GROUND, z0, x0 + 8, GROUND, z0 + 6, 'cobblestone')
    for x in (x0, x0 + 8):
        for z in (z0, z0 + 6):
            v.fill(x, FLOOR, z, x, FLOOR + 3, z, 'dark_oak_log', axis='y')
    v.gable(x0, z0, x0 + 8, z0 + 6, FLOOR + 4, 'x', 'deepslate_tile', 'spruce_planks', 'dark_oak', eave=1, end=1, thick=False)
    v.fill(x0 + 1, FLOOR, z0, x0 + 7, FLOOR + 1, z0, 'bricks')
    v.fill(x0 + 3, FLOOR, z0, x0 + 5, FLOOR + 3, z0, 'bricks')
    for x in (x0 + 3, x0 + 4, x0 + 5):
        v.set(x, FLOOR, z0 + 1, 'blast_furnace', facing=SOUTH, lit=True)
    v.set(x0 + 3, FLOOR, z0 + 4, 'anvil', facing=EAST)
    v.set(x0 + 6, FLOOR, z0 + 4, 'grindstone', face='floor', facing=SOUTH)
    v.set(x0 + 7, FLOOR, z0 + 2, 'water_cauldron', level=3)
    v.set(x0 + 1, FLOOR, z0 + 1, 'barrel', facing='up')
    v.set(x0 + 1, FLOOR, z0 + 2, 'smithing_table')
    v.set(x0 + 7, FLOOR, z0 + 1, 'barrel', facing=SOUTH)
    v.fill(x0 + 1, FLOOR + 5, z0 + 3, x0 + 7, FLOOR + 5, z0 + 3, 'dark_oak_log', axis='x')
    v.set(x0 + 4, FLOOR + 4, z0 + 3, 'dark_oak_fence')
    v.set(x0 + 4, FLOOR + 3, z0 + 3, 'lantern', hanging=True)
    keep(v, x0 - 1, z0 - 1, x0 + 9, z0 + 7)


def cooper(v):
    """Barrels in every state, under a roof beside the inn."""
    x0, z0 = 87, 67
    v.fill(x0, GROUND, z0, x0 + 5, GROUND, z0 + 6, 'spruce_planks')
    for x in (x0, x0 + 5):
        for z in (z0, z0 + 6):
            v.fill(x, FLOOR, z, x, FLOOR + 2, z, 'stripped_spruce_log', axis='y')
    v.hip(x0, z0, x0 + 5, z0 + 6, FLOOR + 3, 'spruce', eave=1)
    for z, dy, facing in ((z0 + 1, 0, 'up'), (z0 + 2, 0, 'up'), (z0 + 3, 0, WEST), (z0 + 1, 1, WEST), (z0 + 2, 1, 'up')):
        v.set(x0 + 5, FLOOR + dy, z, 'barrel', facing=facing)
    v.set(x0 + 5, FLOOR, z0 + 5, 'crafting_table')
    v.set(x0 + 2, FLOOR, z0 + 6, 'stonecutter', facing=SOUTH)
    for x in (x0 + 3, x0 + 4):
        v.set(x, FLOOR, z0 + 6, 'spruce_log', axis='x')
    v.set(x0 + 3, FLOOR + 1, z0 + 6, 'stripped_spruce_log', axis='x')
    v.set(x0 + 2, FLOOR + 3, z0 + 3, 'spruce_planks')
    v.set(x0 + 2, FLOOR + 2, z0 + 3, 'lantern', hanging=True)
    keep(v, x0 - 1, z0 - 1, x0 + 6, z0 + 7)


def boards(v):
    """Tasks on the one side of the town hall, names on the other."""
    v.holding(72, FLOOR, 37, 'quest_board', SOUTH, {'board': 'merrowhaven:town_work'})
    v.holding(74, FLOOR, 37, 'quest_board', SOUTH, {'board': 'merrowhaven:town_work'})
    v.holding(106, FLOOR, 56, 'quest_board', NORTH, {'board': 'merrowhaven:bounties'})
    for x, settings in ((87, dict(by='QUESTS', period='WEEK', title='Busiest this week', titleColor=0x7FD1FF)),
                        (91, dict(by='NPC_DEFEATS', target='merrowhaven:vask', title='Victories over Vask')),
                        (95, dict(by='TITLES', title='Most titles', titleColor=0x9CE27A))):
        v.holding(x, FLOOR, 37, 'ranking_board', SOUTH, {**settings, 'lines': 5, 'size': 'LARGE', 'lit': True})
        for i in (-1, 0, 1):
            v.fill(x + i, FLOOR, 36, x + i, FLOOR + 1, 36, 'oak_leaves', persistent=True)
    for x in range(85, 98):
        for z in (37, 38, 39):
            v.set(x, GROUND, z, ('stone_bricks', 'andesite', 'cobblestone')[dice(x, z, 41, 3)])
    keep(v, 70, 35, 77, 40)
    keep(v, 85, 35, 98, 40)
    v.lamp_post(70, 37)
    v.lamp_post(99, 38)


def ways(v):
    cx, cz = SQUARE
    town = ('cobblestone', 'gravel', 'dirt_path', 'gravel', 'andesite', 'dirt_path')
    v.path([(80, 103), (80, 64)], 5)
    v.path([(92, 52), (109, 52)], 5, town)
    v.path([(120, 52), (175, 52)], 4)
    v.path([(68, 52), (53, 52)], 4, town)              # to the quay
    v.path([(80, 40), (80, 28)], 4, town)              # to the hall
    v.path([(75, 41), (73, 38)], 3, town)
    v.path([(68, 62), (63, 69)], 3)                    # to the inn
    v.path([(58, 34), (54, 40), (54, 52)], 3)
    v.path([(48, 26), (52, 33), (58, 34), (72, 38)], 3)   # the northern lane
    v.path([(48, 28), (30, 26), (18, 26), (16, 24)], 3)   # to the lighthouse
    v.path([(92, 58), (94, 64)], 2)
    v.path([(80, 78), (86, 78), (101, 78), (101, 81)], 3)   # the southern lane
    v.path([(80, 93), (73, 93)], 2)
    v.path([(106, 52), (106, 46)], 2)
    v.path([(101, 50), (101, 46)], 3)
    v.path([(105, 34), (106, 20), (107, 16)], 2)
    v.path([(106, 48), (105, 34)], 2)
    # Outside: north to the toll house, south to the wagon.
    v.path([(152, 50), (152, 38)], 4)
    trail = [(round(trail_at(z)), z) for z in range(54, 91, 4)]
    v.path(trail, 3)


def gardens(v):
    field(v, 86, 92, 103, 100, (('wheat', 7), ('carrots', 7)), (86, 95, WEST))
    scarecrow(v, 95, 94)
    v.fence(43, 88, 53, 96, 'oak', (53, 91, EAST))
    keep(v, 42, 87, 54, 97)
    v.set(44, FLOOR, 89, 'hay_block', axis='x')
    v.path([(54, 91), (58, 90), (62, 92)], 2)
    for x in list(range(65, 78)) + list(range(83, 85)):
        if v.name(x, FLOOR, 34) == 'air' and v.name(x, GROUND, 34) == 'grass_block':
            v.set(x, FLOOR, 34, ('red_tulip', 'oxeye_daisy', 'pink_tulip', 'cornflower')[x % 4])


def road(v):
    """What a traveller sees on the way to the toll house."""
    for x in (126, 138, 146, 164):
        v.lamp_post(x, 49)
    # The bar of the toll, broken by the last cart that did not stop.
    for z in (48, 56):
        v.fill(141, FLOOR, z, 141, FLOOR + 3, z, 'dark_oak_log', axis='y')
        v.set(141, FLOOR + 4, z, 'skeleton_skull', rotation=4)
        v.set(140, FLOOR + 2, z, 'black_wall_banner', facing=WEST)
        v.kept_free |= {(141, z), (140, z)}
    v.fill(141, FLOOR + 1, 49, 141, FLOOR + 1, 50, 'spruce_fence')
    v.fill(141, FLOOR, 54, 141, FLOOR, 55, 'spruce_fence')
    # A signpost of wool colors would say nothing; a small heap of paid tolls does.
    v.set(143, FLOOR, 57, 'barrel', facing='up')
    v.set(144, FLOOR, 57, 'barrel', facing=WEST)
    v.set(143, FLOOR, 58, 'hay_block', axis='x')
    keep(v, 140, 47, 145, 59)


def toll_house(v):
    """A court of old stones between broken walls, with the house at its north side. The court is the arena."""
    cx, cz = COURT
    keep(v, cx - 19, 3, cx + 19, cz + 17)
    stones = ('cobblestone', 'gravel', 'mossy_cobblestone', 'coarse_dirt', 'stone_bricks', 'cracked_stone_bricks')
    for x, z in circle(cx, cz, 14):
        v.set(x, GROUND, z, stones[dice(x, z, 31, len(stones))] if math.hypot(x - cx, z - cz) < 12 or dice(x, z, 2, 2)
              else 'grass_block')
    edge = circle(cx, cz, 15)
    for x, z in sorted(edge):
        if all((x + dx, z + dz) in edge for dx, dz in STEP.values()) or z > cz and abs(x - cx) < 4:
            continue
        if z <= 11 and abs(x - cx) <= 7:
            continue  # here the house closes the court
        y, high = v.feet(x, z), 2 + dice(x // 2, z // 2, 32, 4)
        v.set(x, y - 1, z, 'cobblestone')
        v.fill(x, y, z, x, y + high - 1, z, 'stone_bricks')
        v.mix(x, y, z, x, y + high - 1, z, 'stone_bricks', [(25, 'mossy_stone_bricks'), (20, 'cracked_stone_bricks'),
                                                           (15, 'cobblestone')])
        if dice(x, z, 34, 3) == 0:
            v.set(x, y + high, z, 'stone_brick_slab', type='bottom')
    for x in (cx - 4, cx + 4):
        z = cz + 14
        v.fill(x, FLOOR, z, x, FLOOR + 5, z, 'polished_andesite')
        v.set(x, FLOOR + 6, z, 'lantern', hanging=False)
        v.set(x, FLOOR + 4, z + 1, 'black_wall_banner', facing=SOUTH)
    # The house: one hall, open to the court, with everything the road has paid.
    x0, z0, x1, z1 = cx - 7, 4, cx + 7, 11
    v.fill(x0, GROUND, z0, x1, GROUND, z1, 'dark_oak_planks')
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR + 4, 'stone_bricks')
    v.mix(x0, FLOOR, z0, x1, FLOOR + 4, z1, 'stone_bricks', [(20, 'mossy_stone_bricks'), (15, 'cracked_stone_bricks'),
                                                            (15, 'cobblestone')])
    v.frame(x0, z0, x1, z1, FLOOR, FLOOR + 4, 'dark_oak_log')
    v.fill(cx - 3, FLOOR, z1, cx + 3, FLOOR + 3, z1, None)
    v.fill(cx - 3, FLOOR + 3, z1, cx - 3, FLOOR + 3, z1, 'dark_oak_stairs', facing=WEST, half='top')
    v.fill(cx + 3, FLOOR + 3, z1, cx + 3, FLOOR + 3, z1, 'dark_oak_stairs', facing=EAST, half='top')
    v.gable(x0, z0, x1, z1, FLOOR + 5, 'x', 'deepslate_tile', 'spruce_planks', 'dark_oak')
    for x, z in ((x0, 7), (x1, 7)):
        v.fill(x, FLOOR + 1, z, x, FLOOR + 2, z + 1, 'iron_bars')
    v.fill(cx - 1, FLOOR, z0 + 2, cx + 1, FLOOR, z1, 'black_carpet')
    v.fill(cx - 1, FLOOR, z0 + 1, cx + 1, FLOOR, z0 + 1, 'polished_andesite')
    v.set(cx, FLOOR + 1, z0 + 1, 'dark_oak_stairs', facing=NORTH)
    for x in (cx - 1, cx + 1):
        v.set(x, FLOOR + 1, z0 + 1, 'lantern', hanging=False)
    v.set(cx, FLOOR + 3, z0 + 1, 'black_wall_banner', facing=SOUTH)
    for x, z, dy, what, props in (
            (x0 + 1, z0 + 1, 0, 'barrel', dict(facing='up')), (x0 + 2, z0 + 1, 0, 'barrel', dict(facing='up')),
            (x0 + 1, z0 + 2, 0, 'barrel', dict(facing=EAST)), (x0 + 1, z0 + 1, 1, 'barrel', dict(facing='up')),
            (x1 - 1, z0 + 1, 0, 'gold_block', {}), (x1 - 2, z0 + 1, 0, 'barrel', dict(facing='up')),
            (x1 - 1, z0 + 2, 0, 'emerald_block', {}), (x1 - 1, z0 + 1, 1, 'gold_block', {}),
            (x1 - 1, z1 - 1, 0, 'hay_block', dict(axis='x')), (x0 + 1, z1 - 1, 0, 'red_wool', {}),
            (x0 + 1, z1 - 2, 0, 'white_wool', {}), (x0 + 1, z1 - 1, 1, 'blue_wool', {})):
        v.set(x, FLOOR + dy, z, what, **props)
    v.fill(cx - 4, FLOOR + 5, z0 + 1, cx - 4, FLOOR + 5, z1 - 1, 'dark_oak_log', axis='z')
    v.fill(cx + 4, FLOOR + 5, z0 + 1, cx + 4, FLOOR + 5, z1 - 1, 'dark_oak_log', axis='z')
    for x in (cx - 4, cx + 4):
        for z in (z0 + 2, z0 + 5):
            v.lamp(x, FLOOR + 4, z)
    for x in (cx - 3, cx + 3):
        v.set(x, FLOOR, z0 + 1, 'polished_blackstone_wall')
        v.set(x, FLOOR + 1, z0 + 1, 'soul_lantern', hanging=False)
    # Fires at the four sides leave the middle free for a fight.
    for x, z in ((cx - 10, cz - 6), (cx + 10, cz - 6), (cx - 10, cz + 7), (cx + 10, cz + 7)):
        v.set(x, FLOOR, z, 'cobblestone_wall')
        v.set(x, FLOOR + 1, z, 'campfire', facing=NORTH, lit=True, signal_fire=False)


def wreck(v):
    """Osric's wagon: one wheel in the ditch, the cloth torn, melons in the grass."""
    cx, cz = WRECK
    keep(v, cx - 7, cz - 6, cx + 7, cz + 6)
    x0, z0 = cx + 1, cz + 1
    v.fill(x0, FLOOR, z0, x0 + 4, FLOOR, z0 + 2, 'spruce_slab', type='top')
    for x, z, facing in ((x0, z0 - 1, NORTH), (x0 + 4, z0 - 1, NORTH), (x0, z0 + 3, SOUTH)):
        v.set(x, FLOOR, z, 'dark_oak_trapdoor', facing=facing, half='bottom', open=True)
    v.set(x0 + 5, FLOOR, z0 + 5 - 1, 'dark_oak_trapdoor', facing=SOUTH, half='bottom', open=False)
    for x in (x0, x0 + 2, x0 + 4):
        for z in (z0, z0 + 2):
            v.set(x, FLOOR + 1, z, 'spruce_fence')
    for x in range(x0, x0 + 5):
        for z in range(z0, z0 + 3):
            if (x, z) not in ((x0 + 3, z0 + 1), (x0 + 4, z0), (x0 + 3, z0)):
                v.set(x, FLOOR + 2, z, 'white_wool' if x % 2 else 'light_blue_wool')
    v.set(x0 + 1, FLOOR + 1, z0 + 1, 'barrel', facing='up')
    v.set(x0 + 3, FLOOR + 1, z0 + 1, 'hay_block', axis='z')
    v.fill(x0 - 3, FLOOR, z0 + 1, x0 - 1, FLOOR, z0 + 1, 'stripped_spruce_log', axis='x')
    for x, z, what, props in ((cx - 4, cz + 3, 'melon', {}), (cx - 2, cz + 5, 'melon', {}), (cx + 3, cz - 2, 'pumpkin', {}),
                              (cx - 5, cz, 'barrel', dict(facing=EAST)), (cx + 6, cz - 1, 'barrel', dict(facing='up'))):
        v.set(x, FLOOR, z, what, **props)
    v.set(cx - 3, FLOOR, cz - 3, 'campfire', facing=NORTH, lit=True, signal_fire=False)


def details(v):
    for x, z in ((77, 70), (83, 76), (77, 84), (83, 92), (77, 100), (57, 34), (55, 54), (52, 44), (52, 60), (52, 72), (52, 82),
                 (36, 29), (26, 29), (95, 49), (106, 58), (103, 49), (99, 76), (92, 90), (60, 67), (106, 30), (84, 34)):
        v.lamp_post(x, z)
    # The bells of the lighthouse and of the gate, on posts that everybody can reach.
    for x, z in ((21, 27), (105, 47)):
        v.set(x, FLOOR, z, 'spruce_planks')
        v.set(x, FLOOR + 1, z, 'bell', facing=NORTH, attachment='floor', powered=False)
        v.kept_free.add((x, z))
    for x, z, kind, high in ((103, 28, 'oak', 6), (31, 17, 'oak', 7), (28, 6, 'birch', 7),
                             (58, 98, 'oak', 7), (100, 10, 'oak', 7)):
        assert (x, z) not in v.kept_free, (x, z)
        v.tree(x, z, kind, high)
        keep(v, x - 3, z - 3, x + 3, z + 3)


def animals(v, at):
    def inside(name, x, dy, z):
        gx, gy, gz = at[name](x, dy, z)
        v.stands.append((gx, gy, gz))
        return gx + 0.5, gy, gz + 0.5

    places = [('goat', 46, 90), ('goat', 49, 93), ('chicken', 45, 93), ('chicken', 48, 90), ('chicken', 51, 90)]
    v.stands += [(x, FLOOR, z) for _, x, z in places]
    return herd_file([animal('cat', *inside('inn', 21, 1, 11)),
                      *(animal(kind, x + 0.5, FLOOR, z + 0.5) for kind, x, z in places)])


def merrowhaven():
    v = Merrowhaven()
    v.land()
    water(v)
    quay(v)
    square(v)
    at = houses(v)
    smithy(v)
    cooper(v)
    boards(v)
    toll_house(v)
    wreck(v)
    road(v)
    ways(v)
    gardens(v)
    details(v)
    v.grow()
    light_up(v, GATE + 13)
    v.quest_location('merrowhaven_market', 82, FLOOR + 2, 61, 5)
    herd = animals(v, at)
    return v, at, herd


def main():
    v, at, herd = merrowhaven()
    save(v, 'Merrowhaven', herd, OUT)


if __name__ == '__main__':
    main()
