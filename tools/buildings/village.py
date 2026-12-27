"""What the villages that come with StoryNPCs are made with: land, ways, trees, fields, lamps and the zone's two files."""
import gzip, json, math, os, re, struct
from blocks import Building, EAST, RIGHT, SOUTH, WEST, circle, compound, string, tag, text

PLANTS = {'dandelion', 'poppy', 'cornflower', 'oxeye_daisy', 'azure_bluet', 'fern', 'pink_petals', 'snow'}
VANILLA = 'minecraft:'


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

    def __init__(self, width, height, length, ground):
        super().__init__(width, height, length)
        self.ground = ground      # the grass; below it are layers of earth
        self.floor = ground + 1   # where a person's feet are
        self.hold = {}        # what is in a block, by its place
        self.kept_free = set()  # columns where nothing may grow
        self.top = {}
        self.stands = []      # where an animal stands and needs room

    # ---- land ----

    def land(self):
        for x in range(self.size[0]):
            for z in range(self.size[2]):
                top = self.ground + self.hill(x, z)
                self.top[x, z] = top
                self.fill(x, 0, z, x, top - 1, z, 'dirt')
                self.set(x, top, z, 'grass_block', snowy=False)

    def hill(self, x, z):
        """How much higher than the ground the land is here."""
        return 0

    def is_wild(self, x, z):
        """Whether woods grow here; elsewhere a tree stands alone."""
        return False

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

    def stamp(self, building, x0, z0, turns=0, y=None):
        """Puts a building down, turned clockwise. Returns where a place inside of it has come to."""
        w, _, l = building.size
        y = self.floor if y is None else y
        width, height, length = self.size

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
            assert at[0] < width and at[2] < length and at[1] < height, (name, at)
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
        for x in range(3, self.size[0] - 3):
            for z in range(3, self.size[2] - 3):
                wild = self.is_wild(x, z)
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
                self.set(x, top + 1, z, 'fern' if self.is_wild(x, z) or dice(x, z, 12, 3) else flowers[int(noise(x, z, 11, 2) * 4.99)])

    def lamp_post(self, x, z, wood='spruce'):
        y = self.feet(x, z)
        self.set(x, y, z, 'cobblestone_wall')
        self.fill(x, y + 1, z, x, y + 2, z, wood + '_fence')
        self.set(x, y + 3, z, 'lantern', hanging=False)
        self.kept_free.add((x, z))

    def hedge(self, x0, z0, x1, z1):
        self.fill(x0, self.floor, z0, x1, self.floor, z1, 'oak_leaves', persistent=True)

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

    def holding(self, x, y, z, kind, facing, settings):
        """A board that stands on the ground; the front looks to facing."""
        self.set(x, y, z, 'storynpcs:' + kind, facing=facing, standing=True)
        self.hold[x, y, z] = 'storynpcs:' + kind, [string('Settings', json.dumps(settings, separators=(',', ':')))]

    def to_bytes(self, title):
        raw = gzip.decompress(super().to_bytes(title))
        # The blocks of the mod are not Minecraft's. Their names get shorter, so their lengths have to follow.
        for name in sorted({text(c) for c in self.cells.values() if c[0].startswith('storynpcs:')}):
            raw = raw.replace(struct.pack('>h', len(name)) + name.encode(),
                              struct.pack('>h', len(name) - len(VANILLA)) + name[len(VANILLA):].encode())
        nothing = tag(9, 'BlockEntities', struct.pack('>bi', 10, 0))
        assert raw.count(nothing) == 1
        held = b''.join(b''.join([tag(11, 'Pos', struct.pack('>iiii', 3, *pos)), string('Id', kind), *data]) + b'\0'
                        for pos, (kind, data) in sorted(self.hold.items()))
        return gzip.compress(raw.replace(nothing, tag(9, 'BlockEntities', struct.pack('>bi', 10, len(self.hold)) + held)),
                             9, mtime=0)


def keep(v, x0, z0, x1, z1):
    v.kept_free |= {(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)}


def field(v, x0, z0, x1, z1, crops, gate):
    """Rows along x with water in the middle row; farmland stays wet four blocks away from it."""
    v.fence(x0, z0, x1, z1, 'spruce', gate)
    middle = (z0 + z1) // 2
    for z in range(z0 + 1, z1):
        for x in range(x0 + 1, x1):
            if x in (x0 + 1, x1 - 1, gate[0]):
                v.set(x, v.ground, z, 'dirt_path')
            elif z == middle:
                v.set(x, v.ground, z, 'water', level=0)
            else:
                name, age = crops[(z - z0) * len(crops) // (z1 - z0)]
                v.set(x, v.ground, z, 'farmland', moisture=7)
                v.set(x, v.floor, z, name, age=age)
    for x in (x0 + 5, x1 - 5):
        v.set(x, v.ground, middle, 'spruce_planks')
    if gate[0] not in (x0, x1):
        v.set(gate[0], v.ground, middle, 'spruce_planks')
    keep(v, x0 - 1, z0 - 1, x1 + 1, z1 + 1)


def scarecrow(v, x, z):
    v.set(x, v.ground, z, 'dirt')
    v.fill(x, v.floor, z, x, v.floor + 1, z, 'spruce_fence')
    v.set(x - 1, v.floor + 1, z, 'spruce_fence')
    v.set(x + 1, v.floor + 1, z, 'spruce_fence')
    v.set(x, v.floor + 2, z, 'carved_pumpkin', facing=SOUTH)


SHINES = {'lantern': 15, 'torch': 14, 'wall_torch': 14, 'campfire': 15, 'blast_furnace': 13, 'furnace': 13, 'smoker': 13}
CLEAR = re.compile(r'(air|_leaves|water|lantern|torch|_fence|_fence_gate|_pane|glass|_wall|_door|_trapdoor|ladder|_carpet|_bed'
                   r'|_slab|_stairs|wheat|carrots|potatoes|beetroots|light|flower_pot|potted_.*|_banner|campfire|lily_pad'
                   r'|sugar_cane|iron_bars|barrier|candle|cauldron|bell|fern|dandelion|poppy|cornflower|_tulip|daisy|bluet|pink_petals|snow'
                   r'|lily_of_the_valley|_skull|cake)$')


def light_up(v, east):
    """No monsters inside the village at night: where no lamp shines, an invisible light goes in, faint enough to
    leave the night dark. The woods beyond get none."""
    width, height, length = v.size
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
                if 0 <= to[0] < width and 0 <= to[1] < height and 0 <= to[2] < length and light.get(to, 0) < level \
                        and CLEAR.search(v.name(*to)):
                    light[to] = level
                    todo.append(to)

    for at, (name, props) in list(v.cells.items()):
        if name in SHINES and ('lit', 'false') not in props:
            shine(*at, SHINES[name])
    for y in range(v.floor, height - 2):
        for x in range(0, east):
            for z in range(length):
                if light.get((x, y, z), 0) or v.name(x, y, z) not in ('air', *PLANTS) or v.name(x, y + 1, z) != 'air' \
                        or CLEAR.search(v.name(x, y - 1, z)) and not v.name(x, y - 1, z).endswith(('_slab', '_stairs')):
                    continue
                # A little further on it reaches more of the dark that is still to come.
                spots = [(x + d, y + 1, z + e) for d in (3, 2, 1, 0) for e in (3, 2, 1, 0, -1)]
                spot = next(p for p in spots if p[0] < east and p[2] < length and v.name(*p) == 'air'
                            and all(CLEAR.search(v.name(x + i, y + 1, z + j)) for i in range(p[0] - x + 1)
                                    for j in range(min(0, p[2] - z), max(0, p[2] - z) + 1)))
                v.set(*spot, 'light', level=8, waterlogged=False)
                shine(*spot, 8)


def animal(kind, x, y, z, *more):
    """For the entities.nbt of a zone; it stays when nobody is near."""
    return b''.join([
        tag(9, 'pos', struct.pack('>bi3d', 6, 3, x, y, z)),
        tag(9, 'blockPos', struct.pack('>bi3i', 3, 3, int(x), int(y), int(z))),
        compound('nbt', [string('id', 'minecraft:' + kind), tag(1, 'PersistenceRequired', b'\1'), *more])]) + b'\0'


def herd_file(herd):
    root = compound('', [tag(9, 'entities', struct.pack('>bi', 10, len(herd)) + b''.join(herd))])
    return gzip.compress(root, 9, mtime=0)


def look(world, seen, title):
    """The file of one look of a site: how a village is seen, where that is not simply the world."""
    only = Village(*world.size, world.ground)
    for x in range(world.size[0]):
        for y in range(world.size[1]):
            for z in range(world.size[2]):
                at = x, y, z
                if world.cells.get(at) == seen.cells.get(at):
                    only.cells[at] = 'structure_void', ()
                elif at in seen.cells:
                    only.cells[at] = seen.cells[at]
    return only.to_bytes(title)


def save(v, title, herd, folder):
    """Writes blocks.schem and entities.nbt, once it is sure that no animal stands in a wall."""
    v.finish()
    solid = [p for p in v.stands if v.name(*p) not in ('air', *PLANTS)
             or v.name(p[0], p[1] + 1, p[2]) not in ('air', 'light')]
    assert not solid, [(p, v.name(*p)) for p in solid]
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, 'blocks.schem'), 'wb') as file:
        file.write(v.to_bytes(title))
    with open(os.path.join(folder, 'entities.nbt'), 'wb') as file:
        file.write(herd)
    print(f'{v.size}, {len(v.cells)} blocks, {len({c[0] for c in v.cells.values()})} kinds')
