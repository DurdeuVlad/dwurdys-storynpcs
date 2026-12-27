"""The village Sorrelwick that comes with StoryNPCs. Writes its blocks, its animals and its two looks into the mod:
    python3 tools/buildings/sorrelwick.py
In the world it is spring. The look "winter" is made out of the same village: leaves fall, water freezes, snow lies on
everything the sky can see. The look "parting" is the spring of those who let Linnea go. Its people, quests and
conversations are written by hand in the same folder, data/storynpcs/zones/frozen_village. Their positions count from
the north-west corner of the ground, like the coordinates here.
"""
import copy, math, os, re, sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blocks import EAST, NORTH, SOUTH, STEP, WEST, circle
from homes import house, house_small, inn, shop, stall, stall2, tier_house1, tier_house2, tier_house3
from village import Village, animal, dice, field, herd_file, keep, light_up, look, noise, save, scarecrow
from works import barn

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/data/storynpcs/zones/frozen_village')
LOOKS = os.path.join(OUT, 'definitions/sites/sorrelwick/village')
WIDTH, HEIGHT, LENGTH = 128, 46, 128
GROUND = 3
FLOOR = GROUND + 1  # where a person's feet are
SQUARE = 64, 70
TOWER = 64, 48
POND = 24, 28
RING = 102, 22      # where winter sits
HIGH = 4            # how much higher than the village that is
PAVING = ('stone_bricks', 'cobblestone', 'andesite', 'stone_bricks', 'gravel', 'polished_andesite', 'mossy_cobblestone')
WAY = ('dirt_path', 'dirt_path', 'gravel', 'dirt_path', 'coarse_dirt')
TROD = {'dirt_path', 'gravel', 'coarse_dirt', 'andesite', 'polished_andesite', 'cobblestone', 'mossy_cobblestone',
        'stone_bricks'}
FLOWERS = {'dandelion', 'poppy', 'cornflower', 'oxeye_daisy', 'azure_bluet', 'fern', 'pink_petals', 'red_tulip',
           'orange_tulip', 'pink_tulip', 'white_tulip', 'lily_of_the_valley', 'lily_pad', 'sugar_cane', 'wheat', 'carrots',
           'potatoes', 'beetroots', 'allium'}
# What snow does not stay on, or what it would look wrong on.
BARE = re.compile(r'(_fence|_fence_gate|_wall|_pane|lantern|torch|_door|_trapdoor|_banner|campfire|ladder|_sign|bell|light'
                  r'|iron_bars|chain|candle|rail|_carpet|air|snow|water|_button|_head|_skull|_bed|quest_board|ranking_board'
                  r'|quest_location|carved_pumpkin|cauldron|lectern|grindstone|anvil|stonecutter|flower_pot|potted_.*)$')


class Sorrelwick(Village):
    def __init__(self):
        super().__init__(WIDTH, HEIGHT, LENGTH, GROUND)
        self.trees = []

    def hill(self, x, z):
        """The rise with the ring of stones; the rest is level."""
        far = math.hypot(x - RING[0], z - RING[1])
        t = max(0.0, min(1.0, (21 - far) / 8))
        return round(HIGH * t * t * (3 - 2 * t))

    def is_wild(self, x, z):
        return z < 13 or x < 11 or x > WIDTH - 12 or z > LENGTH - 11 and abs(x - 64) > 9 \
            or x > 78 and z < 44 and math.hypot(x - RING[0], z - RING[1]) > 16

    def tree(self, x, z, kind, height=5):
        self.trees.append((x, z, kind, height))
        super().tree(x, z, kind, height)

    def blossom(self, x, z, height=5, wide=3):
        """A cherry tree with a round crown, and petals below it."""
        self.trees.append((x, z, 'cherry', height + 1))
        y = self.feet(x, z)
        for dx in range(-wide, wide + 1):
            for dy in range(-2, 3):
                for dz in range(-wide, wide + 1):
                    r = (dx * dx + dz * dz) / (wide + 0.3) ** 2 + dy * dy / 5.5
                    if r < 0.8 or r < 1 and dice(x + dx, z + dz + dy, 31, 3):
                        self.add(x + dx, y + height + dy, z + dz, 'cherry_leaves', persistent=True)
        self.set(x, y - 1, z, 'dirt')
        self.fill(x, y, z, x, y + height, z, 'cherry_log', axis='y')
        for px, pz in circle(x, z, wide + 1):
            if (px, pz) in self.top and self.name(px, self.top[px, pz], pz) == 'grass_block' and dice(px, pz, 32, 3) \
                    and self.name(px, self.feet(px, pz), pz) == 'air':
                self.set(px, self.feet(px, pz), pz, 'pink_petals', facing=(NORTH, EAST, SOUTH, WEST)[dice(px, pz, 33, 4)],
                         flower_amount=1 + dice(px, pz, 34, 4))
        keep(self, x - 1, z - 1, x + 1, z + 1)


def paving(v, x0, z0, x1, z1):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            v.set(x, GROUND, z, PAVING[dice(x, z, 7, len(PAVING))])
            v.kept_free.add((x, z))


def square(v):
    """Round, with a sundial in the middle that nobody can read while the clouds stay."""
    cx, cz = SQUARE
    for x, z in circle(cx, cz, 13):
        ring = math.hypot(x - cx, z - cz)
        v.set(x, GROUND, z, 'smooth_stone' if 11.4 < ring < 12.4 or 5.6 < ring < 6.6 else PAVING[dice(x, z, 7, len(PAVING))])
        v.kept_free.add((x, z))
    # Twelve hours around it, the one of noon in the north.
    for hour in range(12):
        turn = math.radians(hour * 30)
        x, z = round(cx + 9 * math.sin(turn)), round(cz - 9 * math.cos(turn))
        v.set(x, GROUND, z, 'gold_block' if hour == 0 else 'polished_deepslate')
    for x, z in circle(cx, cz, 4):
        edge = any((x + dx, z + dz) not in circle(cx, cz, 4) for dx, dz in STEP.values())
        if edge:
            v.set(x, FLOOR, z, 'stone_brick_slab', type='bottom')
        else:
            v.set(x, GROUND, z, 'grass_block', snowy=False)
            v.set(x, FLOOR, z, ('dandelion', 'cornflower', 'oxeye_daisy', 'poppy', 'azure_bluet')[dice(x, z, 41, 5)])
    v.fill(cx - 1, FLOOR, cz - 1, cx + 1, FLOOR, cz + 1, 'polished_andesite')
    # The hand leans to the north, as it has to for the shadow to tell the time.
    v.set(cx, FLOOR + 1, cz + 1, 'polished_deepslate_stairs', facing=NORTH)
    v.set(cx, FLOOR + 1, cz, 'polished_deepslate')
    v.set(cx, FLOOR + 1, cz - 1, 'polished_deepslate')
    v.set(cx, FLOOR + 2, cz, 'polished_deepslate_stairs', facing=NORTH)
    v.set(cx, FLOOR + 2, cz - 1, 'polished_deepslate')
    v.set(cx, FLOOR + 3, cz - 1, 'polished_deepslate_stairs', facing=NORTH)
    for x, z in ((cx - 9, cz + 8), (cx + 9, cz + 8), (cx - 9, cz - 8), (cx + 9, cz - 8)):
        v.lamp_post(x, z)
    for x in (cx - 5, cx - 4, cx + 4, cx + 5):
        v.set(x, FLOOR, cz + 10, 'spruce_stairs', facing=SOUTH)


def bell_tower(v):
    """Stone up to the clock, open timber around the bell. A ladder goes all the way up."""
    cx, cz = TOWER
    x0, x1, z0, z1 = cx - 4, cx + 4, cz - 4, cz + 4
    loft = FLOOR + 14  # the feet of whoever rings
    paving(v, x0 - 1, z0 - 1, x1 + 1, z1 + 8)
    v.fill(x0, GROUND, z0, x1, GROUND, z1, 'spruce_planks')
    v.ring(x0, z0, x1, z1, FLOOR, loft - 2, 'stone_bricks')
    v.mix(x0, FLOOR, z0, x1, loft - 2, z1, 'stone_bricks', [(14, 'cracked_stone_bricks'), (12, 'andesite'), (8, 'mossy_stone_bricks')])
    v.frame(x0, z0, x1, z1, FLOOR, loft - 2, 'spruce_log', beams=False)
    for x in (x0 - 1, x1 + 1):
        for z in (z0, z1):
            v.fill(x, FLOOR, z, x, FLOOR + 2, z, 'cobblestone')
            v.set(x, FLOOR + 3, z, 'cobblestone_stairs', facing=EAST if x < cx else WEST)
    v.fill(x0 + 1, FLOOR, z0 + 1, x1 - 1, loft - 2, z1 - 1, None)
    v.fill(cx, FLOOR, z1, cx, FLOOR + 1, z1, None)
    v.door(cx, FLOOR, z1, NORTH, 'spruce')
    v.set(cx, FLOOR + 2, z1 + 1, 'spruce_slab', type='top')
    for x in (cx - 1, cx + 1):
        v.set(x, FLOOR + 2, z1 + 1, 'spruce_slab', type='top')
    # Light on every floor, slits in the walls.
    for y in (FLOOR + 5, FLOOR + 10):
        for x, z in ((x0, cz), (x1, cz), (cx, z0)):
            v.set(x, y, z, 'glass_pane')
        v.fill(x0 + 1, y - 1, z0 + 1, x1 - 1, y - 1, z1 - 1, 'spruce_planks')
        v.fill(cx - 1, y - 1, cz, cx + 1, y - 1, cz + 1, None)
        for x, z in ((cx - 2, cz), (cx + 2, cz)):
            v.lamp(x, y - 2, z)
    # The clock looks at the square.
    for x, y in circle(cx, loft - 6, 3):
        r = math.hypot(x - cx, y - (loft - 6))
        v.set(x, y, z1, 'smooth_quartz' if r < 2.5 else 'polished_deepslate')
        if 2.5 <= r:
            v.set(x, y, z1, 'polished_deepslate')
    v.fill(cx, loft - 6, z1, cx, loft - 4, z1, 'dark_oak_planks')
    v.set(cx + 1, loft - 6, z1, 'dark_oak_planks')
    # The belfry.
    v.fill(x0 - 1, loft - 1, z0 - 1, x1 + 1, loft - 1, z1 + 1, 'spruce_planks')
    v.ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1, loft - 1, loft - 1, 'stripped_spruce_log', axis='x')
    v.fill(x0 - 1, loft - 1, z0, x0 - 1, loft - 1, z1, 'stripped_spruce_log', axis='z')
    v.fill(x1 + 1, loft - 1, z0, x1 + 1, loft - 1, z1, 'stripped_spruce_log', axis='z')
    v.ring(x0, z0, x1, z1, loft, loft, 'spruce_fence')
    v.frame(x0, z0, x1, z1, loft, loft + 4, 'spruce_log')
    v.hip(x0, z0, x1, z1, loft + 5, 'deepslate_tile', eave=1, steep=1)
    v.fill(x0 + 1, loft + 4, cz, x1 - 1, loft + 4, cz, 'stripped_dark_oak_log', axis='x')
    v.set(cx, loft + 3, cz, 'stripped_dark_oak_log', axis='y')
    v.set(cx, loft + 2, cz, 'bell', attachment='ceiling', facing=NORTH, powered=False)
    for x in (cx - 3, cx + 3):
        v.lamp(x, loft + 3, cz)
    # The ladder on the wall in the north.
    v.fill(cx + 3, FLOOR, z0 + 1, cx + 3, loft - 1, z0 + 1, 'ladder', facing=SOUTH)
    v.set(cx - 3, FLOOR, z0 + 1, 'barrel', facing='up')
    v.set(cx - 3, FLOOR, z0 + 2, 'spruce_stairs', facing=WEST)
    keep(v, x0 - 2, z0 - 2, x1 + 2, z1 + 9)


def pond(v):
    """Two blocks deep at the shore, three in the middle. The jetty is where it happened."""
    cx, cz = POND
    for x, z in circle(cx, cz, 13):
        r = math.hypot((x - cx) / 12, (z - cz) / 10) + 0.18 * noise(x, z, 5, 17)
        if r < 1:
            deep = 3 if r < 0.8 else 2
            v.fill(x, GROUND - deep + 1, z, x, GROUND, z, 'water', level=0)
            v.set(x, GROUND - deep, z, 'clay' if dice(x, z, 42, 3) else 'gravel')
            v.kept_free.add((x, z))
            if r > 0.6 and not dice(x, z, 43, 9):
                v.set(x, FLOOR, z, 'lily_pad')
        elif r < 1.16:
            v.set(x, GROUND, z, 'sand' if dice(x, z, 44, 3) == 0 else 'grass_block', **({} if dice(x, z, 44, 3) == 0 else {'snowy': False}))
    for x in range(cx + 5, cx + 14):
        for z in (cz, cz + 1):
            v.set(x, GROUND, z, 'spruce_planks')
            v.set(x, FLOOR, z, None)
            v.kept_free.add((x, z))
    for x in (cx + 5, cx + 9):
        v.set(x, GROUND, cz - 1, 'stripped_spruce_log', axis='y')
        v.set(x, FLOOR, cz - 1, 'spruce_fence')
        v.set(x, FLOOR + 1, cz - 1, 'lantern', hanging=False)
    for x, z in ((14, 40), (16, 41), (33, 38), (12, 21)):
        for n in range(3):
            if v.name(x + n, GROUND, z) == 'grass_block':
                v.set(x + n, FLOOR, z, 'fern')
    # A bench that looks over the water. Where Linnea did not come home, her stone stands here.
    v.set(38, FLOOR, 24, 'spruce_stairs', facing=EAST)
    v.set(38, FLOOR, 25, 'spruce_stairs', facing=EAST)
    keep(v, 36, 23, 40, 32)


def ring(v):
    """Nine stones on the rise, and the seat of the winter that stayed."""
    cx, cz = RING
    top = GROUND + HIGH
    for x, z in circle(cx, cz, 12):
        far = math.hypot(x - cx, z - cz)
        v.top[x, z] = top
        v.fill(x, 0, z, x, top - 1, z, 'dirt')
        v.set(x, top, z, ('packed_ice', 'snow_block', 'snow_block', 'blue_ice', 'snow_block')[dice(x, z, 45, 5)] if far > 4.4
              else 'packed_ice' if far > 3.4 else 'snow_block')
        v.kept_free.add((x, z))
    for n in range(9):
        turn = math.radians(n * 40 + 200)   # the gap is in the south-west, where the way comes up
        if n == 0:
            continue
        x, z = round(cx + 13.4 * math.sin(turn)), round(cz - 13.4 * math.cos(turn))
        tall = 4 + dice(n, 3, 46, 3)
        for dx, dz in ((0, 0), (1, 0), (0, 1)):
            foot = v.top[x + dx, z + dz]
            for y in range(foot, foot + tall + 1 - (dx + dz)):
                v.set(x + dx, y, z + dz, ('cobbled_deepslate', 'deepslate', 'packed_ice', 'cobbled_deepslate', 'tuff')[dice(x + dx + y, z + dz, 47, 5)],
                      **({}))
            v.kept_free.add((x + dx, z + dz))
    # The seat: ice that grew into a high back.
    for dx, tall in ((-2, 2), (-1, 4), (0, 6), (1, 5), (2, 3)):
        v.fill(cx + dx, top + 1, cz - 10, cx + dx, top + tall, cz - 10, 'blue_ice' if dx % 2 else 'packed_ice')
    v.fill(cx - 1, top + 1, cz - 9, cx + 1, top + 1, cz - 9, 'packed_ice')
    v.set(cx, top + 1, cz - 8, 'quartz_stairs', facing=NORTH)
    for x in (cx - 3, cx + 3):
        v.set(x, top + 1, cz - 8, 'polished_blackstone_wall')
        v.set(x, top + 2, cz - 8, 'soul_lantern', hanging=False)


def gate(v):
    for x in (58, 70):
        v.fill(x - 1, FLOOR, 113, x + 1, FLOOR + 1, 115, 'cobblestone')
        v.fill(x, FLOOR + 2, 114, x, FLOOR + 6, 114, 'spruce_log', axis='y')
        for out, (dx, dz) in STEP.items():
            v.set(x + dx, FLOOR + 2, 114 + dz, 'cobblestone_stairs',
                  facing={NORTH: SOUTH, SOUTH: NORTH, EAST: WEST, WEST: EAST}[out])
    v.fill(57, FLOOR + 7, 114, 71, FLOOR + 7, 114, 'stripped_spruce_log', axis='x')
    v.gable(58, 114, 70, 114, FLOOR + 8, 'x', 'spruce', 'spruce_planks', 'dark_oak')
    # The sign of the village: a flower.
    for x, y, what in ((64, 6, 'yellow_wool'), (63, 6, 'white_wool'), (65, 6, 'white_wool'), (64, 5, 'white_wool')):
        v.set(x, FLOOR + y, 114, what)
    for x in (61, 67):
        v.lamp(x, FLOOR + 6, 114)
    for x0, x1 in ((42, 56), (72, 86)):
        for x in range(x0, x1 + 1):
            v.set(x, FLOOR, 114, 'cobblestone_wall')
            v.kept_free.add((x, 114))
    keep(v, 56, 111, 72, 117)


def houses(v):
    at = {}
    at['inn'] = v.stamp(inn(), 30, 57, 1)
    at['clocks'] = v.stamp(shop(), 80, 62, 3)
    at['reeve'] = v.stamp(house(), 38, 30, 2)
    at['herbs'] = v.stamp(house_small(), 36, 96, 0)
    at['vell'] = v.stamp(tier_house2(), 14, 46, 0)
    at['hunter'] = v.stamp(tier_house1(), 80, 45, 2)
    at['row'] = v.stamp(tier_house3(), 100, 58, 0)
    at['farm'] = v.stamp(tier_house2(), 80, 86, 3)
    at['barn'] = v.stamp(barn(), 96, 100, 0)
    at['fruit'] = v.stamp(stall(), 52, 77, 1)
    at['lamps'] = v.stamp(stall2(), 72, 77, 3)
    return at


def way_stones(v):
    """Three stones older than the village. What is cut into them can still be read."""
    for name, x, z in (('sorrelwick_stone_garden', 16, 108), ('sorrelwick_stone_lane', 118, 54), ('sorrelwick_stone_pond', 9, 60)):
        for px, pz in circle(x, z, 2):
            v.set(px, GROUND, pz, ('mossy_cobblestone', 'gravel', 'cobblestone')[dice(px, pz, 48, 3)])
            v.set(px, FLOOR, pz, None)
        v.fill(x, FLOOR, z, x, FLOOR + 2, z, 'deepslate')
        v.set(x, FLOOR + 1, z, 'chiseled_deepslate')
        v.set(x, FLOOR + 3, z, 'cobbled_deepslate_slab', type='bottom')
        v.set(x + 1, FLOOR, z, 'cobbled_deepslate_stairs', facing=WEST)
        v.set(x - 1, FLOOR, z, 'cobbled_deepslate_stairs', facing=EAST)
        v.quest_location(name, x, FLOOR, z - 1, 4)
        keep(v, x - 3, z - 3, x + 3, z + 3)


def boards(v):
    for x in (57, 59):
        v.holding(x, FLOOR, 58, 'quest_board', SOUTH, {'board': 'sorrelwick:village_work'})
    v.holding(71, FLOOR, 58, 'ranking_board', SOUTH, {'by': 'NPC_DEFEATS', 'target': 'sorrelwick:isbrand', 'title': 'Beat the winter',
                                                      'titleColor': 0x9FD8FF, 'lines': 5, 'size': 'LARGE', 'lit': True})
    for x in (70, 71, 72):
        v.fill(x, FLOOR, 57, x, FLOOR + 2, 57, 'spruce_planks')
    v.fill(69, FLOOR + 3, 57, 73, FLOOR + 3, 57, 'dark_oak_slab', type='bottom')
    for x in (69, 73):
        v.fill(x, FLOOR, 57, x, FLOOR + 2, 57, 'spruce_log', axis='y')
    keep(v, 55, 55, 74, 60)


def ways(v):
    v.path([(64, 127), (64, 82)], 5, WAY)
    v.path([(64, 60), (64, 56)], 7, WAY)
    v.path([(53, 70), (46, 70)], 5, WAY)                       # the inn
    v.path([(76, 69), (82, 69)], 4, WAY)                       # the clockmaker
    v.path([(56, 61), (50, 56), (47, 47), (47, 42)], 3, WAY)   # the reeve
    v.path([(50, 55), (30, 55), (20, 43), (20, 48)], 3, WAY)   # the pond
    v.path([(30, 55), (28, 46), (34, 40), (37, 29)], 3, WAY)
    v.path([(64, 92), (41, 93), (41, 97)], 3, WAY)             # the herbalist
    v.path([(41, 94), (28, 100), (17, 105)], 2, WAY)           # the stone behind the garden
    v.path([(20, 48), (13, 56), (10, 58)], 2, WAY)             # the stone past the pond
    v.path([(74, 62), (77, 56), (107, 56), (107, 60)], 3, WAY) # the lane
    v.path([(107, 56), (116, 56)], 2, WAY)                     # the stone in the lane
    v.path([(64, 98), (80, 98), (95, 98), (106, 98)], 3, WAY)  # farm and barn
    v.path([(78, 98), (77, 93), (80, 92)], 2, WAY)
    v.path([(77, 56), (77, 44), (88, 37)], 3, WAY)             # up to the ring
    v.path([(88, 37), (93, 32)], 3, WAY)


def details(v, at):
    for x, z in ((60, 86), (68, 94), (60, 102), (68, 109), (68, 120), (60, 120), (48, 53), (40, 53), (44, 91), (76, 60), (92, 54),
                 (104, 54), (84, 96), (92, 96), (35, 34), (74, 45), (24, 52), (50, 91), (112, 54)):
        if v.name(x, FLOOR, z) == 'air' and (x, z) not in v.kept_free:
            v.lamp_post(x, z)
    field(v, 98, 72, 119, 82, (('wheat', 7), ('carrots', 7), ('wheat', 5)), (98, 75, WEST))
    field(v, 98, 86, 119, 94, (('potatoes', 7), ('beetroots', 3)), (98, 91, WEST))
    scarecrow(v, 109, 74)
    v.path([(96, 98), (96, 74), (97, 75)], 2, WAY)
    # Yrsa's beds of herbs and flowers.
    for x in range(34, 48):
        for z in (110, 111, 113, 114):
            v.set(x, GROUND, z, 'grass_block', snowy=False)
            if dice(x, z, 61, 6):
                v.set(x, FLOOR, z, ('red_tulip', 'orange_tulip', 'pink_tulip', 'white_tulip', 'allium', 'lily_of_the_valley')[(x - 34) // 3 % 6])
    keep(v, 33, 108, 48, 115)
    # Sheep that nobody told about the winter.
    v.fence(88, 104, 94, 116, 'spruce', (91, 104, NORTH))
    keep(v, 87, 103, 95, 117)
    v.path([(91, 99), (91, 103)], 2, WAY)
    v.set(93, FLOOR, 115, 'hay_block', axis='x')
    # Beside the clockmaker's bench: a clock that stands still. A bed for two in the house by the pond is there already.
    for x, z in ((58, 82), (70, 82), (52, 64), (76, 76), (50, 100), (78, 104), (30, 88), (40, 21), (10, 34), (34, 45), (54, 96),
                 (74, 112), (22, 88), (90, 78), (52, 107)):
        if all((px, pz) not in v.kept_free for px, pz in circle(x, z, 1)):
            v.blossom(x, z, 5 + dice(x, z, 62, 2), 3)


def animals(v, at):
    places = [('sheep', 90, 108), ('sheep', 92, 112), ('sheep', 90, 114), ('chicken', 92, 106)]
    v.stands += [(x, FLOOR, z) for _, x, z in places]
    gx, gy, gz = at['inn'](21, 1, 11)
    v.stands.append((gx, gy, gz))
    return herd_file([animal('cat', gx + 0.5, gy, gz + 0.5), *(animal(kind, x + 0.5, FLOOR, z + 0.5) for kind, x, z in places)])


# ---- winter ----

def in_acre(x, z):
    """Where winter stays whatever happens: the rise with the ring and the woods around it."""
    return math.hypot((x - RING[0]) / 25, (z - RING[1]) / 21.5) + 0.22 * noise(x, z, 6, 23) < 1.02


def in_winter(x, z):
    """It begins at the gate and ends at the last fence, with an edge like a tide."""
    return min(x, z, WIDTH - 1 - x, LENGTH - 1 - z) > 4 + 5 * noise(x, z, 9, 24)


def freeze(v, where):
    """Turns the columns that where names into winter."""
    width, height, length = v.size
    crowns = re.compile(r'(oak|birch|cherry)_leaves$')
    for (x, y, z), (name, props) in list(v.cells.items()):
        if where(x, z) and (name in FLOWERS or crowns.search(name)):
            v.set(x, y, z, None)
    for x in range(width):
        for z in range(length):
            if not where(x, z):
                continue
            y = height - 1
            while y >= 0 and v.name(x, y, z) in ('air', 'light'):
                y -= 1
            # Down through what lets the snow by.
            while y >= 0:
                name, props = v.cells.get((x, y, z), ('air', ()))
                p = dict(props)
                above = v.name(x, y + 1, z) if y + 1 < height else 'air'
                if name in ('air', 'light'):
                    y -= 1
                    continue
                if name == 'lantern':
                    v.set(x, y, z, 'soul_lantern', **p)
                if name == 'water':
                    v.set(x, y, z, 'ice')
                    if noise(x, z, 5, 74) > 0.45:
                        v.set(x, y + 1, z, 'snow', layers=1)
                    break
                if name == 'farmland':
                    v.set(x, y, z, 'dirt')
                    v.set(x, y + 1, z, 'snow', layers=1 + dice(x, z, 75, 2))
                    break
                if name == 'dirt_path':
                    v.set(x, y, z, 'coarse_dirt')
                if name.endswith('_stairs') and p.get('half') == 'bottom' and y > FLOOR + 1 and dice(x + y, z, 76, 12):
                    v.set(x, y, z, 'smooth_quartz_stairs', **p)
                    break
                if name.endswith('_slab') and p.get('type') == 'bottom' and y > FLOOR + 1:
                    v.set(x, y, z, 'smooth_quartz_slab', **p)
                    break
                if BARE.search(name) or name.endswith(('_stairs', '_slab')):
                    if name.endswith(('_fence', '_wall', '_pane', 'lantern', 'torch', '_banner', 'ladder', '_trapdoor', 'bell')):
                        y -= 1
                        # A post keeps the snow off its own foot, but not off the ground.
                        break
                    break
                if above in ('air',):
                    trod = v.name(x, y, z) in TROD
                    if trod and not dice(x, z, 77, 3):
                        break
                    deep = 1 if trod or name.endswith('_leaves') or (x, z) in v.kept_free \
                        else 1 + round(2.4 * noise(x, z, 5, 78))
                    v.set(x, y + 1, z, 'snow', layers=deep)
                    if name == 'grass_block':
                        v.set(x, y, z, 'grass_block', snowy=True)
                break
    # The wind blows it under trees and eaves too.
    for (x, z), top in v.top.items():
        if where(x, z) and v.name(x, top, z) == 'grass_block' and v.name(x, top + 1, z) == 'air':
            v.set(x, top, z, 'grass_block', snowy=True)
            v.set(x, top + 1, z, 'snow', layers=1)
    # Bare branches.
    for x, z, kind, tall in v.trees:
        if not where(x, z) or kind == 'spruce':
            continue
        y = v.feet(x, z)
        for n, (side, (dx, dz)) in enumerate(STEP.items()):
            up = y + tall - 1 - (n + dice(x, z, 71, 2)) % 3
            if v.name(x + dx, up, z + dz) != 'air' or not dice(x + n, z, 72, 5):
                continue
            v.set(x + dx, up, z + dz, kind + '_log', axis='x' if dx else 'z')
            v.add(x + 2 * dx, up, z + 2 * dz, kind + '_fence')
            v.add(x + 2 * dx, up + 1, z + 2 * dz, kind + '_fence')
            if dice(x, z + n, 73, 2):
                v.add(x + dx, up + 1, z + dz, kind + '_fence')
        v.add(x, y + tall, z, kind + '_fence')
    # Ice hangs from the eaves.
    for (x, y, z), (name, props) in list(v.cells.items()):
        if name == 'smooth_quartz_stairs' and y > FLOOR + 3 and where(x, z) and not dice(x + 3 * y, z, 79, 4) \
                and all(v.name(x, y - i, z) == 'air' for i in (1, 2, 3)) \
                and all(v.name(x + dx, y - 1, z + dz) == 'air' for dx, dz in STEP.values()):  # panes would grow together
            v.set(x, y - 1, z, ('light_blue', 'white')[dice(x, z, 80, 2)] + '_stained_glass_pane')


def winter(world):
    """The village as those see it who have not ended the winter."""
    v = copy.copy(world)
    v.cells, v.hold = dict(world.cells), {}
    stay = set(world.hold)
    freeze(v, lambda x, z: in_winter(x, z) and not in_acre(x, z))
    # The barn has not carried the snow.
    bx, _, bz = world.barn(9, 0, 8)
    fallen = []
    for x, z in circle(bx, bz, 5):
        for y in range(FLOOR + 4, HEIGHT):
            if v.name(x, y, z) not in ('air', 'light') and math.hypot(x - bx, z - bz) + 1.6 * noise(x, z, 3, 81) < 5.4:
                fallen.append((x, y, z))
                v.set(x, y, z, None)
    for x, z in circle(bx, bz, 3):
        if v.name(x, FLOOR, z) in ('air', 'light'):
            heap = 2.6 - math.hypot(x - bx, z - bz) * 0.7 + noise(x, z, 2, 82)
            for y in range(max(0, int(heap))):
                v.set(x, FLOOR + y, z, 'snow_block' if dice(x, z + y, 83, 4) else 'spruce_planks')
            y = FLOOR + max(0, int(heap))
            if v.name(x, y, z) in ('air', 'light'):
                v.set(x, y, z, 'snow', layers=1 + dice(x, z, 84, 6))
    # Below the end of the jetty, a room in the ice as long as a person.
    cx, cz = POND
    v.fill(cx - 1, 0, cz - 2, cx + 5, GROUND - 1, cz + 3, 'blue_ice')
    v.fill(cx, 0, cz - 1, cx + 4, 0, cz + 2, 'packed_ice')
    v.fill(cx, 1, cz - 1, cx + 4, 2, cz + 2, None)
    v.fill(cx - 1, GROUND, cz - 2, cx + 4, GROUND, cz + 3, 'ice')
    v.fill(cx - 1, FLOOR, cz - 2, cx + 4, FLOOR, cz + 3, None)
    for n, (x, z) in enumerate(((cx + 4, cz - 1), (cx + 1, cz - 2), (cx - 1, cz + 1), (cx + 2, cz + 3), (cx + 4, cz + 2))):
        v.set(x, FLOOR, z, 'white_candle', candles=1 + n % 3, lit=True, waterlogged=False)
    # What the wind has piled up.
    for x, z in ((54, 64), (74, 75), (58, 90), (70, 88), (59, 108), (71, 104), (52, 46), (90, 58), (44, 95), (30, 50)):
        for px, pz in circle(x, z, 1):
            if v.name(px, FLOOR, pz) in ('air', 'snow') and v.name(px, FLOOR + 1, pz) in ('air', 'light'):
                v.set(px, FLOOR, pz, 'snow', layers=3 if (px, pz) != (x, z) else 5)
    # Nothing to sell, and somebody whom Elsie made.
    for x0, z0, x1, z1 in ((52, 77, 56, 83), (72, 77, 76, 83)):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for y in (FLOOR, FLOOR + 1, FLOOR + 2):
                    if re.search(r'(melon|pumpkin|hay_block|potted_.*|lantern|composter|_trapdoor)$', v.name(x, y, z)):
                        v.set(x, y, z, None)
    for x, z in circle(55, 89, 2):
        if v.name(x, FLOOR, z) == 'snow':
            v.set(x, FLOOR, z, 'snow', layers=1)
    v.fill(53, FLOOR, 89, 53, FLOOR + 1, 89, 'snow_block')
    v.set(53, FLOOR + 2, 89, 'carved_pumpkin', facing=EAST)
    for at in stay:
        v.cells[at] = world.cells[at]
    return v


def parting(world):
    """The same spring with a stone at the pond."""
    v = copy.copy(world)
    v.cells, v.hold = dict(world.cells), {}
    for z in (24, 25):
        v.set(38, FLOOR, z, None)
    v.set(37, GROUND, 25, 'polished_andesite')
    v.set(37, FLOOR, 25, 'polished_diorite')
    v.set(37, FLOOR + 1, 25, 'chiseled_quartz_block')
    v.set(37, FLOOR + 2, 25, 'smooth_quartz_slab', type='bottom')
    for x, z, what in ((36, 24, 'white_tulip'), (36, 25, 'cornflower'), (36, 26, 'white_tulip'), (37, 24, 'lily_of_the_valley'),
                       (37, 26, 'lily_of_the_valley'), (38, 24, 'cornflower'), (38, 26, 'cornflower')):
        v.set(x, GROUND, z, 'grass_block', snowy=False)
        v.set(x, FLOOR, z, what)
    v.set(38, FLOOR, 25, 'white_candle', candles=3, lit=True, waterlogged=False)
    return v


def sorrelwick():
    v = Sorrelwick()
    v.land()
    square(v)
    bell_tower(v)
    pond(v)
    ring(v)
    boards(v)
    way_stones(v)
    at = houses(v)
    v.barn = at['barn']
    gate(v)
    ways(v)
    details(v, at)
    v.grow()
    herd = animals(v, at)
    freeze(v, in_acre)
    light_up(v, WIDTH)
    return v, herd


def main():
    v, herd = sorrelwick()
    looks = [('winter', winter(v)), ('parting', parting(v))]
    save(v, 'Sorrelwick', herd, OUT)
    os.makedirs(LOOKS, exist_ok=True)
    for key, seen in looks:
        seen.finish()
        with open(os.path.join(LOOKS, key + '.schem'), 'wb') as file:
            file.write(look(v, seen, f'Sorrelwick, {key}'))


if __name__ == '__main__':
    main()
