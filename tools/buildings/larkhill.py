"""The village Larkhill, the starter village that comes with StoryNPCs. Writes its blocks and animals into the mod:
    python3 tools/buildings/larkhill.py
Its people, quests and conversations are written by hand in the same folder, data/storynpcs/zones/starter_village.
Their positions count from the north-west corner of the ground, like the coordinates here.
"""
import gzip, math, os, re, struct, sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blocks import AXIS, Building, EAST, NORTH, RIGHT, SOUTH, STEP, WEST, circle, compound, string, tag
from homes import bakery, house, house_small, inn, shop, stall, stall2, tier_house1, tier_house2, tier_house3
from works import barn, chapel, guard_tower, mill

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/data/storynpcs/zones/starter_village')
WIDTH, HEIGHT, LENGTH = 152, 34, 96
GROUND = 3          # the grass; below it are three layers of earth
FLOOR = GROUND + 1  # where a person's feet are
PLAZA = 48, 46
PLANTS = {'dandelion', 'poppy', 'cornflower', 'oxeye_daisy', 'azure_bluet', 'fern'}


def noise(x, z, size, seed):
    """Smooth hills from 0 to 1, always the same."""
    def corner(i, j):
        n = (i * 374761393 + j * 668265263 + seed * 144269) & 0xffffffff
        n = (n ^ n >> 13) * 1274126177 & 0xffffffff
        return (n ^ n >> 16) % 1000 / 999
    fx, fz = x / size, z / size
    i, j = math.floor(fx), math.floor(fz)
    u, v = (t * t * (3 - 2 * t) for t in (fx - i, fz - j))
    return ((corner(i, j) * (1 - u) + corner(i + 1, j) * u) * (1 - v)
            + (corner(i, j + 1) * (1 - u) + corner(i + 1, j + 1) * u) * v)


def dice(x, z, seed, sides):
    n = (x * 73856093 ^ z * 19349663 ^ seed * 83492791) & 0x7fffffff
    return (n ^ n >> 11) * 48271 % 2147483647 % sides


class Village(Building):
    """A building of many buildings. Heights in its own methods count from the feet of the people."""

    def __init__(self):
        super().__init__(WIDTH, HEIGHT, LENGTH)
        self.hold = {}        # what is in a block, by its place
        self.kept_free = set()  # columns where nothing may grow
        self.top = {}

    # ---- land ----

    def land(self):
        for x in range(WIDTH):
            for z in range(LENGTH):
                top = GROUND + self.hill(x, z)
                self.top[x, z] = top
                self.fill(x, 0, z, x, top - 1, z, 'dirt')
                self.set(x, top, z, 'grass_block', snowy=False)

    @staticmethod
    def hill(x, z):
        """Hills around the goblin camp; the village, the road and the camp itself are level."""
        def rise(distance, width):
            return max(0.0, min(1.0, distance / width))
        edge = rise(min(WIDTH - 1 - x, z, LENGTH - 1 - z), 9)
        camp = rise(math.hypot((x - 133) / 1.05, z - 46) - 17, 6)
        road = rise(abs(z - 46) - 4, 6) if x < 133 else 1
        return round(6.5 * edge * camp * road * rise(x - 101, 12) * (0.35 + 0.65 * noise(x, z, 13, 5)))

    def feet(self, x, z):
        return self.top[x, z] + 1

    def path(self, points, width=3, blocks=('dirt_path',) * 7 + ('coarse_dirt', 'gravel')):
        """A trodden way from point to point, with uneven edges."""
        for (x0, z0), (x1, z1) in zip(points, points[1:]):
            steps = max(abs(x1 - x0), abs(z1 - z0)) * 2 or 1
            for i in range(steps + 1):
                cx, cz = x0 + (x1 - x0) * i / steps, z0 + (z1 - z0) * i / steps
                for x in range(round(cx) - 3, round(cx) + 4):
                    for z in range(round(cz) - 3, round(cz) + 4):
                        if (x, z) in self.top and math.hypot(x - cx, z - cz) <= width / 2 + (dice(x, z, 3, 3) - 1) * 0.25:
                            self.pave(x, z, blocks[dice(x, z, 1, len(blocks))])

    def pave(self, x, z, what):
        top = self.top[x, z]
        # A path under a wall would turn to earth as soon as somebody touches it.
        if self.name(x, top + 1, z) in ('air', *PLANTS) and self.name(x, top, z) in ('grass_block', 'dirt_path',
                                                                                    'coarse_dirt', 'gravel'):
            self.set(x, top, z, what)
            self.set(x, top + 1, z, None)
            self.kept_free.add((x, z))

    # ---- things ----

    def stamp(self, building, x0, z0, turns=0, y=FLOOR):
        """Puts a building down, turned clockwise. Returns where a place inside of it has come to."""
        w, _, l = building.size

        def place(x, dy, z):
            for tx, tz in [((x, z), (l - 1 - z, x), (w - 1 - x, l - 1 - z), (z, w - 1 - x))[turns]]:
                return x0 + tx, y + dy, z0 + tz

        def turned(props):
            done = {}
            for key, value in props:
                for _ in range(turns):
                    value = RIGHT.get(value, value)
                    if key == 'axis':
                        value = {'x': 'z', 'z': 'x'}.get(value, value)
                done[key] = value
            return tuple(sorted(done.items()))

        for (x, dy, z), (name, props) in building.cells.items():
            at = place(x, dy, z)
            assert at[0] < WIDTH and at[2] < LENGTH and at[1] < HEIGHT, (name, at)
            self.cells[at] = name, turned(props)
            if dy == 0:
                self.set(at[0], y - 1, at[2], 'dirt')
        for x in range(w):
            for z in range(l):
                ax, _, az = place(x, 0, z)
                self.kept_free.add((ax, az))
        return place

    def tree(self, x, z, kind, height=5):
        """Leaves that were placed never fall, so a tree stays as it is."""
        y = self.feet(x, z)
        leaves = dict(persistent=True)
        self.set(x, y - 1, z, 'dirt')
        if kind == 'spruce':
            top = y + height + 2
            for i in range(height + 1):
                r = 0 if i == 0 else 1 if i % 2 else min(2 + (i > 5), 1 + i // 2)
                for cx, cz in circle(x, z, r):
                    if abs(cx - x) != r or abs(cz - z) != r or r == 0:
                        self.add(cx, top - i, cz, 'spruce_leaves', **leaves)
            self.add(x, top + 1, z, 'spruce_leaves', **leaves)
        else:
            for dy, r in ((height - 2, 2), (height - 1, 2), (height, 1), (height + 1, 1)):
                for cx, cz in circle(x, z, r):
                    if r < 2 or abs(cx - x) + abs(cz - z) < 4 and dice(cx, cz + dy, 8, 5):
                        self.add(cx, y + dy, cz, kind + '_leaves', **leaves)
        for dy in range(height + (kind == 'spruce')):
            self.set(x, y + dy, z, kind + '_log', axis='y')

    def grow(self):
        """Trees first, then flowers in between."""
        def is_free(x, z, r):
            return all((x + dx, z + dz) in self.top and (x + dx, z + dz) not in self.kept_free
                       and self.name(x + dx, self.feet(x + dx, z + dz), z + dz) == 'air'
                       for dx in range(-r, r + 1) for dz in range(-r, r + 1))
        for x in range(3, WIDTH - 3):
            for z in range(3, LENGTH - 3):
                wild = x > 100
                chance = 12 if wild else 90
                if dice(x, z, 21, chance) or not is_free(x, z, 1 if wild else 2):
                    continue
                kind = 'spruce' if wild and dice(x, z, 4, 4) else ('oak', 'birch', 'oak')[dice(x, z, 5, 3)]
                self.tree(x, z, kind, (6 if kind == 'spruce' else 5) + dice(x, z, 6, 3))
                for dx in range(-2, 3):
                    for dz in range(-2, 3):
                        self.kept_free.add((x + dx, z + dz))
        for (x, z), top in self.top.items():
            if self.name(x, top, z) != 'grass_block' or self.name(x, top + 1, z) != 'air':
                continue
            patch = noise(x, z, 7, 9)
            if patch > 0.62 and not dice(x, z, 11, 3):
                flowers = ('oxeye_daisy', 'dandelion', 'cornflower', 'poppy', 'azure_bluet')
                self.set(x, top + 1, z, 'fern' if x > 100 or dice(x, z, 12, 3) else flowers[int(noise(x, z, 11, 2) * 4.99)])

    def lamp_post(self, x, z, wood='spruce'):
        y = self.feet(x, z)
        self.set(x, y, z, 'cobblestone_wall')
        self.fill(x, y + 1, z, x, y + 2, z, wood + '_fence')
        self.set(x, y + 3, z, 'lantern', hanging=False)
        self.kept_free.add((x, z))

    def hedge(self, x0, z0, x1, z1):
        self.fill(x0, FLOOR, z0, x1, FLOOR, z1, 'oak_leaves', persistent=True)

    def fence(self, x0, z0, x1, z1, wood='spruce', gate=None):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if x in (x0, x1) or z in (z0, z1):
                    self.set(x, self.feet(x, z), z, wood + '_fence')
        if gate:
            x, z, facing = gate
            self.set(x, self.feet(x, z), z, wood + '_fence_gate', facing=facing, open=False)

    def quest_location(self, name, x, y, z, reach):
        """An invisible block; quests ask for it as place:<name>."""
        self.set(x, y, z, 'storynpcs:quest_location')
        self.hold[x, y, z] = 'storynpcs:quest_location', [string('Settings', '{"name":"%s","range":%d}' % (name, reach))]

    def to_bytes(self, title):
        raw = gzip.decompress(super().to_bytes(title)).replace(b'minecraft:storynpcs:', b'storynpcs:')
        # The palette names are shorter now, so their lengths have to follow.
        raw = raw.replace(struct.pack('>h', len('minecraft:storynpcs:quest_location')) + b'storynpcs:quest_location',
                          struct.pack('>h', len('storynpcs:quest_location')) + b'storynpcs:quest_location')
        nothing = tag(9, 'BlockEntities', struct.pack('>bi', 10, 0))
        assert raw.count(nothing) == 1
        held = b''.join(b''.join([tag(11, 'Pos', struct.pack('>iiii', 3, *pos)), string('Id', kind), *data]) + b'\0'
                        for pos, (kind, data) in sorted(self.hold.items()))
        return gzip.compress(raw.replace(nothing, tag(9, 'BlockEntities', struct.pack('>bi', 10, len(self.hold)) + held)),
                             9, mtime=0)


# ---- the parts of the village ----

def plaza(v):
    cx, cz = PLAZA
    stones = ('stone_bricks', 'cobblestone', 'andesite', 'stone_bricks', 'cracked_stone_bricks', 'polished_andesite',
              'cobblestone', 'mossy_cobblestone')
    for x, z in circle(cx, cz, 9):
        ring = math.hypot(x - cx, z - cz)
        v.set(x, GROUND, z, 'polished_andesite' if 6.5 < ring < 7.5 else stones[dice(x, z, 7, len(stones))])
        v.kept_free.add((x, z))
    # The well: water behind a low wall, a roof on four posts and a bucket on its rope.
    v.fill(cx - 2, GROUND, cz - 2, cx + 2, GROUND, cz + 2, 'stone_bricks')
    v.ring(cx - 2, cz - 2, cx + 2, cz + 2, FLOOR, FLOOR, 'stone_brick_wall')
    v.fill(cx - 1, 1, cz - 1, cx + 1, GROUND, cz + 1, 'water', level=0)
    v.ring(cx - 1, cz - 1, cx + 1, cz + 1, FLOOR, FLOOR, 'stone_brick_slab', type='bottom')
    v.set(cx, FLOOR, cz, None)
    for x in (cx - 2, cx + 2):
        for z in (cz - 2, cz + 2):
            v.fill(x, FLOOR + 1, z, x, FLOOR + 3, z, 'spruce_fence')
    v.hip(cx - 2, cz - 2, cx + 2, cz + 2, FLOOR + 5, 'dark_oak', eave=1)
    v.fill(cx - 2, FLOOR + 4, cz, cx + 2, FLOOR + 4, cz, 'spruce_log', axis='x')
    v.set(cx, FLOOR + 3, cz, 'spruce_fence')
    v.set(cx, FLOOR + 2, cz, 'lantern', hanging=True)
    for x, z in ((cx - 7, cz - 6), (cx + 7, cz - 6), (cx - 7, cz + 6), (cx + 7, cz + 6)):
        v.lamp_post(x, z)
    # Benches that look at the well.
    for x, z, facing in ((cx - 6, cz + 2, WEST), (cx - 6, cz + 3, WEST), (cx + 6, cz - 3, EAST), (cx + 6, cz - 2, EAST)):
        v.set(x, FLOOR, z, 'spruce_stairs', facing=facing)


def houses(v):
    """Each front door looks at the nearest way."""
    at = {}
    church = chapel()
    church.set(6, 14, 5, None)  # the goblins have the bell
    at['chapel'] = v.stamp(church, 16, 39, 1)
    at['inn'] = v.stamp(inn(), 35, 16, 2)
    at['shop'] = v.stamp(shop(), 62, 26, 3)
    at['bakery'] = v.stamp(bakery(), 62, 51, 3)
    at['mill'] = v.stamp(mill(), 79, 24, 2)
    at['barn'] = v.stamp(barn(), 79, 51, 3)
    at['house'] = v.stamp(house(), 9, 14, 2)
    at['small'] = v.stamp(house_small(), 9, 59, 0)
    at['cottage'] = v.stamp(tier_house1(), 23, 59, 0)
    at['west'] = v.stamp(tier_house2(), 31, 71, 1)
    at['east'] = v.stamp(tier_house3(), 54, 71, 3)
    at['tower'] = v.stamp(guard_tower(), 100, 50, 0)
    v.stamp(stall(), 53, 60, 3)
    v.stamp(stall2(), 39, 60, 1)
    return at


def smithy(v):
    """An open workshop beside the shop: forge, anvil and grindstone under a roof."""
    x0, z0 = 63, 18
    v.fill(x0, GROUND, z0, x0 + 8, GROUND, z0 + 6, 'cobblestone')
    for x in (x0, x0 + 8):
        for z in (z0, z0 + 6):
            v.fill(x, FLOOR, z, x, FLOOR + 3, z, 'spruce_log', axis='y')
    v.gable(x0, z0, x0 + 8, z0 + 6, FLOOR + 4, 'x', 'cobblestone', 'spruce_planks', 'spruce', eave=1, end=1, thick=False)
    v.fill(x0 + 1, FLOOR, z0, x0 + 7, FLOOR, z0, 'cobblestone')
    v.fill(x0 + 3, FLOOR, z0, x0 + 5, FLOOR + 2, z0, 'bricks')
    v.set(x0 + 4, FLOOR + 1, z0 + 1, 'brick_stairs', facing=NORTH, half='top')
    v.set(x0 + 3, FLOOR, z0 + 1, 'blast_furnace', facing=SOUTH, lit=True)
    v.set(x0 + 4, FLOOR, z0 + 1, 'blast_furnace', facing=SOUTH, lit=True)
    v.set(x0 + 5, FLOOR, z0 + 1, 'blast_furnace', facing=SOUTH, lit=True)
    v.set(x0 + 3, FLOOR, z0 + 4, 'anvil', facing=EAST)
    v.set(x0 + 6, FLOOR, z0 + 4, 'grindstone', face='floor', facing=SOUTH)
    v.set(x0 + 7, FLOOR, z0 + 2, 'water_cauldron', level=3)
    v.set(x0 + 1, FLOOR, z0 + 1, 'barrel', facing='up')
    v.set(x0 + 1, FLOOR, z0 + 2, 'smithing_table')
    v.set(x0 + 7, FLOOR, z0 + 1, 'barrel', facing=SOUTH)
    v.set(x0 + 4, FLOOR + 4, z0 + 3, 'spruce_fence')
    v.fill(x0 + 1, FLOOR + 5, z0 + 3, x0 + 7, FLOOR + 5, z0 + 3, 'spruce_log', axis='x')
    v.set(x0 + 4, FLOOR + 3, z0 + 3, 'lantern', hanging=True)
    keep(v, x0 - 1, z0 - 1, x0 + 9, z0 + 7)


def keep(v, x0, z0, x1, z1):
    v.kept_free |= {(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)}


def field(v, x0, z0, x1, z1, crops, gate):
    """Rows along x with water in the middle row; farmland stays wet four blocks away from it."""
    v.fence(x0, z0, x1, z1, 'spruce', gate)
    middle = (z0 + z1) // 2
    for z in range(z0 + 1, z1):
        for x in range(x0 + 1, x1):
            if x in (x0 + 1, x1 - 1, gate[0]):
                v.set(x, GROUND, z, 'dirt_path')
            elif z == middle:
                v.set(x, GROUND, z, 'water', level=0)
            else:
                name, age = crops[(z - z0) * len(crops) // (z1 - z0)]
                v.set(x, GROUND, z, 'farmland', moisture=7)
                v.set(x, FLOOR, z, name, age=age)
    for x in (x0 + 5, x1 - 5):
        v.set(x, GROUND, middle, 'spruce_planks')
    if gate[0] not in (x0, x1):
        v.set(gate[0], GROUND, middle, 'spruce_planks')
    keep(v, x0 - 1, z0 - 1, x1 + 1, z1 + 1)


def scarecrow(v, x, z):
    v.set(x, GROUND, z, 'dirt')
    v.fill(x, FLOOR, z, x, FLOOR + 1, z, 'spruce_fence')
    v.set(x - 1, FLOOR + 1, z, 'spruce_fence')
    v.set(x + 1, FLOOR + 1, z, 'spruce_fence')
    v.set(x, FLOOR + 2, z, 'carved_pumpkin', facing=SOUTH)


def pond(v):
    """With a jetty for whoever wants to fish."""
    for x in range(3, 24):
        for z in range(74, 94):
            far = math.hypot((x - 13) / 1.15, z - 83.5) + noise(x, z, 5, 3) * 2.5
            if far < 8.5:
                depth = 3 if far < 5.5 else 2 if far < 7.5 else 1
                v.fill(x, GROUND - depth, z, x, GROUND - depth, z, 'sand' if depth < 3 else 'clay')
                v.fill(x, GROUND - depth + 1, z, x, GROUND, z, 'water', level=0)
                if dice(x, z, 14, 9) == 0 and far > 4:
                    v.set(x, FLOOR, z, 'lily_pad')
                v.kept_free.add((x, z))
            elif far < 9.6:
                v.set(x, GROUND, z, 'sand')
                if dice(x, z, 15, 4) == 0:
                    v.fill(x, FLOOR, z, x, FLOOR + dice(x, z, 16, 2), z, 'sugar_cane', age=0)
                v.kept_free.add((x, z))
    for x in range(14, 25):
        for z in (82, 83):
            v.set(x, GROUND, z, 'spruce_planks')
            v.fill(x, FLOOR, z, x, FLOOR + 1, z, None)
            v.kept_free.add((x, z))
    v.set(14, FLOOR, 83, 'barrel', facing='up')
    v.set(14, FLOOR, 82, 'spruce_fence')
    v.set(14, FLOOR + 1, 82, 'lantern', hanging=False)


def gate_posts(v):
    """The way in: two stone posts with a beam, so that a new player sees where the village begins."""
    for x in (45, 51):
        v.fill(x, FLOOR, 90, x, FLOOR + 3, 90, 'stone_bricks')
        v.set(x, FLOOR + 1, 90, 'mossy_stone_bricks')
        v.set(x, FLOOR + 4, 90, 'spruce_log', axis='x')
        side = -1 if x == 45 else 1
        for i in range(1, 6):
            v.set(x + side * i, FLOOR, 90, 'mossy_cobblestone_wall' if i % 2 else 'cobblestone_wall')
        v.kept_free |= {(x + side * i, 90) for i in range(7)}
    v.fill(46, FLOOR + 4, 90, 50, FLOOR + 4, 90, 'spruce_log', axis='x')
    v.fill(44, FLOOR + 5, 90, 52, FLOOR + 5, 90, 'spruce_slab', type='bottom')
    v.set(47, FLOOR + 3, 90, 'lantern', hanging=True)
    v.set(49, FLOOR + 3, 90, 'lantern', hanging=True)


def ways(v):
    cx, cz = PLAZA
    v.path([(48, 95), (48, 55)], 4)
    v.path([(57, 46), (98, 46), (112, 46), (121, 46)], 4)
    v.path([(39, 46), (35, 46)], 4)
    v.path([(48, 37), (48, 34)], 4)
    v.path([(57, 42), (61, 34)], 3)                   # to the shop
    v.path([(61, 36), (60, 26), (63, 22)], 3)         # and its smithy
    v.path([(57, 50), (61, 53), (61, 62)], 3)         # to the bakery
    v.path([(76, 46), (76, 40), (80, 36), (80, 29)], 3)  # to the mill
    v.path([(76, 46), (76, 62), (78, 62)], 3)         # to the barn
    v.path([(76, 62), (75, 74)], 2)
    v.path([(42, 53), (36, 56), (14, 56)], 3)         # the western lane
    v.path([(14, 56), (14, 59)], 2)
    v.path([(29, 56), (29, 59)], 2)
    v.path([(39, 43), (36, 37), (20, 35), (18, 33)], 3)  # to the big house
    v.path([(47, 76), (42, 77)], 2)
    v.path([(49, 79), (53, 79)], 2)
    v.path([(26, 82), (31, 86), (47, 87)], 2)         # to the pond
    v.path([(106, 46), (106, 50)], 2)                 # to the tower


def camp(v):
    """Tents of hides around a fire, behind pointed logs, and the chief's hut at the far end."""
    cx, cz = 133, 46
    keep(v, cx - 19, cz - 18, cx + 18, cz + 18)
    for x, z in circle(cx, cz, 15):
        v.set(x, GROUND, z, ('coarse_dirt', 'dirt_path', 'coarse_dirt', 'podzol', 'gravel')[dice(x, z, 31, 5)])
    # The palisade, with a gap where the road comes in.
    for x, z in sorted(circle(cx, cz, 16)):
        if any((x + dx, z + dz) not in circle(cx, cz, 16) for dx, dz in STEP.values()) and not (x < cx and abs(z - cz) < 4):
            y, high = v.feet(x, z), 3 + dice(x, z, 32, 2)
            v.set(x, y - 1, z, 'dirt')
            v.fill(x, y, z, x, y + high - 1, z, 'stripped_spruce_log' if dice(x, z, 33, 4) == 0 else 'spruce_log', axis='y')
            v.set(x, y + high, z, 'spruce_fence')
    for z in (cz - 4, cz + 4):
        v.fill(cx - 16, FLOOR, z, cx - 16, FLOOR + 5, z, 'dark_oak_log', axis='y')
        v.set(cx - 16, FLOOR + 6, z, 'skeleton_skull', rotation=12)
        v.set(cx - 17, FLOOR + 3, z, 'red_wall_banner', facing=WEST)
    # The fire, with logs to sit on.
    v.set(cx - 2, FLOOR, cz, 'campfire', facing=NORTH, lit=True, signal_fire=True)
    for x, z in ((cx - 3, cz), (cx - 1, cz), (cx - 2, cz - 1), (cx - 2, cz + 1)):
        v.set(x, GROUND, z, 'cobblestone')
    for x, z, axis in ((cx - 5, cz, 'z'), (cx - 5, cz + 1, 'z'), (cx - 2, cz + 3, 'x'), (cx - 1, cz + 3, 'x'),
                       (cx - 3, cz - 3, 'x'), (cx - 2, cz - 3, 'x')):
        v.set(x, FLOOR, z, 'stripped_spruce_log', axis=axis)
    for x, z, color, out in ((cx - 10, cz - 9, 'brown', SOUTH), (cx - 1, cz - 13, 'red', SOUTH),
                             (cx - 10, cz + 6, 'red', NORTH), (cx - 1, cz + 10, 'brown', NORTH)):
        tent(v, x, z, color, out)
    hut(v, cx + 7, cz - 4)
    # The frame where the bell hung, until the chief took it down to wear it.
    for z in (cz - 2, cz + 2):
        v.fill(cx + 4, FLOOR, z, cx + 4, FLOOR + 3, z, 'spruce_log', axis='y')
    v.fill(cx + 4, FLOOR + 4, cz - 2, cx + 4, FLOOR + 4, cz + 2, 'stripped_spruce_log', axis='z')
    v.set(cx + 4, FLOOR + 3, cz, 'spruce_fence')
    v.set(cx + 4, FLOOR + 2, cz, 'lantern', hanging=True)
    # What else they have carried off.
    for x, z, dy, what, props in ((cx + 1, cz + 7, 0, 'barrel', dict(facing='up')), (cx + 2, cz + 7, 0, 'barrel', dict(facing=WEST)),
                              (cx + 1, cz + 7, 1, 'barrel', dict(facing=NORTH)), (cx + 2, cz + 8, 0, 'hay_block', dict(axis='x')),
                              (cx + 1, cz - 7, 0, 'hay_block', dict(axis='y')), (cx + 2, cz - 7, 0, 'barrel', dict(facing='up')),
                              (cx + 2, cz - 8, 0, 'pumpkin', {}), (cx - 7, cz + 11, 0, 'barrel', dict(facing=EAST)),
                              (cx - 12, cz - 3, 0, 'cauldron', {})):
        v.set(x, FLOOR + dy, z, what, **props)
    for x, z in ((cx - 13, cz - 5), (cx - 13, cz + 5), (cx + 5, cz - 9), (cx + 5, cz + 9)):
        v.fill(x, FLOOR, z, x, FLOOR + 1, z, 'spruce_fence')
        v.set(x, FLOOR + 2, z, 'torch')
    # Pointed logs beside the road show whose land this is.
    for x, z in ((113, 43), (113, 50), (115, 42), (115, 51)):
        y = v.feet(x, z)
        v.fill(x, y, z, x, y + 1, z, 'spruce_fence')
        v.set(x, y + 2, z, 'skeleton_skull', rotation=(12, 11, 13)[dice(x, z, 2, 3)])
        v.kept_free.add((x, z))


def tent(v, x, z, color, out):
    """Three wide and four deep; the open side looks at the fire."""
    for i in range(4):
        zz = z + i
        v.set(x, FLOOR, zz, color + '_wool')
        v.set(x + 4, FLOOR, zz, color + '_wool')
        v.set(x, FLOOR + 1, zz, 'spruce_trapdoor', facing=WEST, half='bottom', open=True)
        v.set(x + 4, FLOOR + 1, zz, 'spruce_trapdoor', facing=EAST, half='bottom', open=True)
        v.set(x + 1, FLOOR + 1, zz, color + '_wool')
        v.set(x + 3, FLOOR + 1, zz, color + '_wool')
        v.set(x + 2, FLOOR + 2, zz, color + '_wool')
    back = z if out == SOUTH else z + 3
    v.fill(x + 1, FLOOR, back, x + 3, FLOOR, back, color + '_wool')
    v.set(x + 2, FLOOR + 1, back, color + '_wool')
    front = z + 3 if out == SOUTH else z
    v.set(x + 1, FLOOR + 1, front, None)
    v.set(x + 3, FLOOR + 1, front, None)
    v.set(x + 1, FLOOR + 1, front, 'spruce_fence')
    v.set(x + 3, FLOOR + 1, front, 'spruce_fence')
    v.fill(x + 1, FLOOR, z + 1, x + 1, FLOOR, z + 2, 'hay_block', axis='z')
    v.set(x + 2, FLOOR, z + 1 if out == SOUTH else z + 2, 'brown_carpet')


def hut(v, x0, z0):
    """The chief's, open towards the fire. 7 deep, 9 wide."""
    x1, z1 = x0 + 6, z0 + 8
    v.fill(x0, GROUND, z0, x1, GROUND, z1, 'spruce_planks')
    v.ring(x0, z0, x1, z1, FLOOR, FLOOR, 'cobblestone')
    v.ring(x0, z0, x1, z1, FLOOR + 1, FLOOR + 3, 'spruce_planks')
    v.mix(x0, FLOOR, z0, x1, FLOOR + 3, z1, 'spruce_planks', [(25, 'dark_oak_planks'), (12, 'stripped_spruce_log')])
    v.frame(x0, z0, x1, z1, FLOOR, FLOOR + 3, 'dark_oak_log')
    v.fill(x0, FLOOR, z0 + 2, x0, FLOOR + 2, z0 + 6, None)
    v.gable(x0, z0, x1, z1, FLOOR + 4, 'x', 'dark_oak', 'spruce_planks', 'spruce')
    v.fill(x0 + 1, FLOOR, z0 + 4, x1 - 2, FLOOR, z0 + 4, 'red_carpet')
    v.set(x1 - 1, FLOOR, z0 + 4, 'red_wool')
    v.set(x1 - 1, FLOOR + 1, z0 + 4, 'dark_oak_stairs', facing=EAST)
    for z in (z0 + 3, z0 + 5):
        v.set(x1 - 1, FLOOR, z, 'red_nether_brick_wall')
        v.set(x1 - 1, FLOOR + 1, z, 'skeleton_skull', rotation=4)
    v.fill(x1 - 1, FLOOR, z0 + 1, x1 - 1, FLOOR + 1, z0 + 1, 'barrel', facing=WEST)
    v.set(x1 - 2, FLOOR, z0 + 1, 'barrel', facing='up')
    v.set(x1 - 1, FLOOR, z0 + 7, 'hay_block', axis='x')
    v.set(x1 - 2, FLOOR, z0 + 7, 'hay_block', axis='x')
    v.fill(x0 + 3, FLOOR + 3, z0 + 1, x0 + 3, FLOOR + 3, z1 - 1, 'spruce_log', axis='z')
    v.lamp(x0 + 3, FLOOR + 2, z0 + 2)
    v.lamp(x0 + 3, FLOOR + 2, z0 + 6)


def details(v):
    for x, z in ((45, 58), (51, 58), (45, 70), (51, 82), (45, 84), (62, 44), (72, 49), (84, 44), (95, 49), (35, 54),
                 (20, 54), (36, 34), (62, 24), (74, 68), (110, 43)):
        v.lamp_post(x, z)
    # Hedges and flower beds in front of the inn, a garden behind the chapel.
    for x in list(range(37, 44)) + list(range(53, 60)):
        v.set(x, GROUND, 35, 'dirt')
        v.set(x, FLOOR, 35, ('red_tulip', 'oxeye_daisy', 'pink_tulip', 'cornflower')[x % 4])
    for x, z, kind, high in ((36, 60, 'oak', 6), (30, 38, 'birch', 6), (8, 40, 'oak', 7), (8, 48, 'birch', 7), (66, 72, 'oak', 6)):
        v.tree(x, z, kind, high)
        keep(v, x - 3, z - 3, x + 3, z + 3)
    # Graves in the grass north of the chapel, for those who came before.
    for x in (18, 21, 24):
        v.set(x, FLOOR, 36, 'stone_brick_wall')
        v.set(x, GROUND, 37, 'podzol')
        v.set(x, FLOOR, 37, ('white_tulip', 'lily_of_the_valley', 'azure_bluet')[x % 3])
    # Firewood and carts.
    for x, z, dy in ((74, 20, 0), (74, 21, 0), (74, 22, 0), (74, 21, 1)):
        v.set(x, FLOOR + dy, z, 'spruce_log', axis='x')
    for x, z, dy in ((97, 60, 0), (97, 61, 0), (97, 60, 1), (98, 60, 0)):
        v.set(x, FLOOR + dy, z, 'hay_block', axis='z' if x == 97 else 'y')
    keep(v, 95, 51, 99, 70)


SHINES = {'lantern': 15, 'torch': 14, 'wall_torch': 14, 'campfire': 15, 'blast_furnace': 13, 'furnace': 13, 'smoker': 13}
CLEAR = re.compile(r'(air|_leaves|water|lantern|torch|_fence|_fence_gate|_pane|glass|_wall|_door|_trapdoor|ladder|_carpet|_bed'
                   r'|_slab|_stairs|wheat|carrots|potatoes|beetroots|light|flower_pot|potted_.*|_banner|campfire|lily_pad'
                   r'|sugar_cane|iron_bars|barrier|candle|cauldron|bell|fern|dandelion|poppy|cornflower|_tulip|daisy|bluet'
                   r'|lily_of_the_valley|_skull|cake)$')


def light_up(v, east):
    """No monsters inside the village at night: where no lamp shines, an invisible light goes in, faint enough to
    leave the night dark. The woods beyond get none."""
    light = {}

    def shine(x, y, z, strength):
        todo = [(x, y, z)]
        light[x, y, z] = max(strength, light.get((x, y, z), 0))
        for at in todo:
            level = light[at] - 1
            if level < 1:
                continue
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                to = at[0] + dx, at[1] + dy, at[2] + dz
                if 0 <= to[0] < WIDTH and 0 <= to[1] < HEIGHT and 0 <= to[2] < LENGTH and light.get(to, 0) < level \
                        and CLEAR.search(v.name(*to)):
                    light[to] = level
                    todo.append(to)

    for at, (name, props) in list(v.cells.items()):
        if name in SHINES and ('lit', 'false') not in props:
            shine(*at, SHINES[name])
    for y in range(FLOOR, HEIGHT - 2):
        for x in range(0, east):
            for z in range(LENGTH):
                if light.get((x, y, z), 0) or v.name(x, y, z) not in ('air', *PLANTS) or v.name(x, y + 1, z) != 'air' \
                        or CLEAR.search(v.name(x, y - 1, z)) and not v.name(x, y - 1, z).endswith(('_slab', '_stairs')):
                    continue
                # A little further on it reaches more of the dark that is still to come.
                spots = [(x + d, y + 1, z + e) for d in (3, 2, 1, 0) for e in (3, 2, 1, 0, -1)]
                spot = next(p for p in spots if p[0] < east and p[2] < LENGTH and v.name(*p) == 'air'
                            and all(CLEAR.search(v.name(x + i, y + 1, z + j)) for i in range(p[0] - x + 1)
                                    for j in range(min(0, p[2] - z), max(0, p[2] - z) + 1)))
                v.set(*spot, 'light', level=8, waterlogged=False)
                shine(*spot, 8)


def animals(v, at):
    """Kept in by fences; the cat has the run of the inn."""
    def animal(kind, x, y, z, *more):
        return b''.join([
            tag(9, 'pos', struct.pack('>bi3d', 6, 3, x, y, z)),
            tag(9, 'blockPos', struct.pack('>bi3i', 3, 3, int(x), int(y), int(z))),
            compound('nbt', [string('id', 'minecraft:' + kind), tag(1, 'PersistenceRequired', b'\1'), *more])]) + b'\0'

    def inside(name, x, dy, z):
        gx, gy, gz = at[name](x, dy, z)
        v.stands.append((gx, gy, gz))
        return gx + 0.5, gy, gz + 0.5

    herd = [animal('cow', *inside('barn', 17, 0, 7)), animal('cow', *inside('barn', 18, 0, 9)),
            animal('cow', *inside('barn', 17, 0, 10)), animal('horse', *inside('barn', 12, 1, 6)),
            animal('cat', *inside('inn', 21, 1, 11)),
            *(animal('sheep', x + 0.5, FLOOR, z + 0.5) for x, z in ((69, 81), (72, 84), (68, 86))),
            *(animal('chicken', x + 0.5, FLOOR, z + 0.5) for x, z in ((12, 72), (15, 71), (17, 72)))]
    v.stands += [(69, FLOOR, 81), (72, FLOOR, 84), (68, FLOOR, 86), (12, FLOOR, 72), (15, FLOOR, 71), (17, FLOOR, 72)]
    root = compound('', [tag(9, 'entities', struct.pack('>bi', 10, len(herd)) + b''.join(herd))])
    return gzip.compress(root, 9, mtime=0)


def larkhill():
    v = Village()
    v.stands = []
    v.land()
    plaza(v)
    at = houses(v)
    smithy(v)
    field(v, 79, 3, 98, 19, (('wheat', 7),), (88, 19, SOUTH))
    scarecrow(v, 90, 7)
    field(v, 78, 74, 98, 90, (('carrots', 7), ('potatoes', 7), ('beetroots', 3)), (78, 78, WEST))
    v.fence(66, 78, 75, 89, 'oak', (75, 82, EAST))
    v.set(67, FLOOR, 79, 'hay_block', axis='x')
    v.set(74, FLOOR, 88, 'water_cauldron', level=3)
    keep(v, 65, 77, 76, 90)
    v.fence(9, 70, 20, 73, 'oak')
    keep(v, 8, 69, 21, 74)
    pond(v)
    gate_posts(v)
    camp(v)
    ways(v)
    v.path([(81, 36), (88, 37), (97, 36), (99, 22), (88, 21)], 2)
    details(v)
    v.grow()
    light_up(v, 113)
    x, y, z = at['tower'](6, 17, 7)
    v.quest_location('larkhill_watchtower', x, y, z, 4)
    v.quest_location('larkhill_goblin_camp', 131, FLOOR + 3, 46, 12)
    herd = animals(v, at)
    return v, at, herd


def main():
    v, at, herd = larkhill()
    v.finish()
    solid = [p for p in v.stands if v.name(*p) not in ('air', *PLANTS) or v.name(p[0], p[1] + 1, p[2]) != 'air']
    assert not solid, [(p, v.name(*p)) for p in solid]
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, 'blocks.schem'), 'wb') as file:
        file.write(v.to_bytes('Larkhill'))
    with open(os.path.join(OUT, 'entities.nbt'), 'wb') as file:
        file.write(herd)
    print(f'{v.size}, {len(v.cells)} blocks, {len({c[0] for c in v.cells.values()})} kinds')


if __name__ == '__main__':
    main()
