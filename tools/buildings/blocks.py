"""A box of blocks to design a building in, and the .schematic file that comes out of it.

Coordinates: x goes east, y up, z south. The front of every building looks north (z = 0), towards
the builder, who starts at the corner 0, 0, 0. Layer 0 lies on the ground.
"""
import gzip, re, struct

NORTH, SOUTH, WEST, EAST = 'north', 'south', 'west', 'east'
STEP = {NORTH: (0, -1), SOUTH: (0, 1), WEST: (-1, 0), EAST: (1, 0)}
BACK = {NORTH: SOUTH, SOUTH: NORTH, WEST: EAST, EAST: WEST}
LEFT = {NORTH: WEST, WEST: SOUTH, SOUTH: EAST, EAST: NORTH}
RIGHT = {v: k for k, v in LEFT.items()}
AXIS = {NORTH: 'z', SOUTH: 'z', WEST: 'x', EAST: 'x'}

# The names that Minecraft 1.20.1, 1.21.1 and 26.1.2 all know (so no chain, no short grass, no copper bulbs).
DATA_VERSION = 3465  # 1.20.1

NOT_FULL = re.compile(r'(_stairs|_slab|_fence|_fence_gate|_pane|_wall|_door|_trapdoor|torch|lantern|_carpet|ladder'
                      r'|campfire|_bed|flower_pot|potted_.*|_plate|_button|candle|lectern|iron_bars|chest|bell'
                      r'|cauldron|_banner|stonecutter|grindstone|brewing_stand|cobweb|end_rod|lightning_rod|cake'
                      r'|enchanting_table|decorated_pot|azalea)$')
NEVER_JOINED = re.compile(r'(_leaves|pumpkin|melon|jack_o_lantern)$')


def block(text, **props):
    """'oak_stairs[facing=north]' or block('oak_stairs', facing='north')."""
    if '[' in text:
        text, rest = text[:-1].split('[')
        props = {**dict(p.split('=') for p in rest.split(',')), **props}
    if text.endswith('_stairs'):
        props.setdefault('half', 'bottom')
    return text, tuple(sorted((k, str(v).lower()) for k, v in props.items()))


class Building:
    def __init__(self, width, height, length):
        self.size = width, height, length
        self.cells = {}

    def set(self, x, y, z, what, **props):
        w, h, l = self.size
        if not (0 <= x < w and 0 <= y < h and 0 <= z < l):
            raise ValueError(f'{what} at {x}, {y}, {z} is outside of {self.size}')
        if what is None:
            self.cells.pop((x, y, z), None)
        else:
            self.cells[x, y, z] = block(what, **props)

    def add(self, x, y, z, what, **props):
        """Only where nothing is yet."""
        if (x, y, z) not in self.cells:
            self.set(x, y, z, what, **props)

    def name(self, x, y, z):
        return self.cells.get((x, y, z), ('air', ()))[0]

    def fill(self, x0, y0, z0, x1, y1, z1, what, **props):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, what, **props)

    def ring(self, x0, z0, x1, z1, y0, y1, what, **props):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    if x in (x0, x1) or z in (z0, z1):
                        self.set(x, y, z, what, **props)

    def mix(self, x0, y0, z0, x1, y1, z1, old, news):
        """Weathers a wall: some of the blocks become others, always the same ones."""
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    if self.name(x, y, z) == old:
                        n = (x * 7349 + y * 9151 + z * 6043 + x * z * 31 + y * x * 17) % 100
                        for share, new in news:
                            if n < share:
                                self.set(x, y, z, new)
                                break
                            n -= share

    # ---- parts of a house ----

    def frame(self, x0, z0, x1, z1, y0, y1, log, beams=True):
        """Posts in the corners and beams around the top."""
        for x in (x0, x1):
            for z in (z0, z1):
                self.fill(x, y0, z, x, y1, z, log, axis='y')
        if beams:
            for z in (z0, z1):
                self.fill(x0 + 1, y1, z, x1 - 1, y1, z, log, axis='x')
            for x in (x0, x1):
                self.fill(x, y1, z0 + 1, x, y1, z1 - 1, log, axis='z')

    def door(self, x, y, z, inward, wood, hinge='left'):
        for half, dy in (('lower', 0), ('upper', 1)):
            self.set(x, y + dy, z, wood + '_door', facing=inward, half=half, hinge=hinge, open=False, powered=False)

    def double_door(self, x, y, z, inward, wood):
        """x, z is the left one, seen from outside."""
        dx, dz = STEP[RIGHT[inward]]
        self.door(x, y, z, inward, wood, 'left')
        self.door(x + dx, y, z + dz, inward, wood, 'right')

    def window(self, x, y, z, out, width=1, height=2, glass='glass_pane', shutters=None, planter=None):
        """x, z is the end with the lowest coordinates."""
        dx, dz = STEP[out]
        ax, az = (1, 0) if dz else (0, 1)
        for i in range(width):
            for j in range(height):
                self.set(x + ax * i, y + j, z + az * i, glass)
            if planter:
                self.set(x + ax * i + dx, y - 1, z + az * i + dz, planter, persistent=True)
        if shutters:
            for i in (-1, width):
                for j in range(height):
                    self.set(x + ax * i + dx, y + j, z + az * i + dz, shutters + '_trapdoor',
                             facing=out, half='bottom', open=True)

    def bed(self, x, y, z, head, color):
        dx, dz = STEP[head]
        self.set(x, y, z, color + '_bed', facing=head, part='foot')
        self.set(x + dx, y, z + dz, color + '_bed', facing=head, part='head')

    def table(self, x, y, z, wood='spruce', top='brown_carpet'):
        self.set(x, y, z, wood + '_fence')
        self.set(x, y + 1, z, top)

    def lamp(self, x, y, z):
        """A lantern that hangs from the block above."""
        self.set(x, y, z, 'lantern', hanging=True)

    def torch(self, x, y, z, out):
        self.set(x, y, z, 'wall_torch', facing=out)

    def ladder(self, x, z, y0, y1, out):
        self.fill(x, y0, z, x, y1, z, 'ladder', facing=out)

    def steps(self, x0, z0, x1, z1, y, mat, up):
        self.fill(x0, y, z0, x1, y, z1, mat + '_stairs', facing=up, half='bottom')

    def chimney(self, x, z, y0, y1, mat='bricks', lid='spruce'):
        """Smokes. The lid is a frame of trapdoors around the fire."""
        self.fill(x, y0, z, x, y1, z, mat)
        self.set(x, y1 + 1, z, 'campfire', facing=NORTH, lit=True, signal_fire=False)
        for out, (dx, dz) in STEP.items():
            self.set(x + dx, y1 + 1, z + dz, lid + '_trapdoor', facing=out, half='bottom', open=True)

    # ---- roofs ----

    def gable(self, x0, z0, x1, z1, y, ridge, roof, wall, trim=None, eave=1, end=1, thick=True):
        """A roof over the walls x0..x1, z0..z1, whose lowest row above the walls is at y; ridge is 'x' or 'z'."""
        trim = trim or roof
        along0, along1, across0, across1 = (x0, x1, z0, z1) if ridge == 'x' else (z0, z1, x0, x1)
        up, down = (SOUTH, NORTH) if ridge == 'x' else (EAST, WEST)

        def put(a, h, c, what, **props):
            self.set(*((a, h, c) if ridge == 'x' else (c, h, a)), what, **props)

        low, high, h = across0 - eave, across1 + eave, y - eave
        while low <= high:
            for a in range(along0 - end, along1 + end + 1):
                mat = trim if a in (along0 - end, along1 + end) else roof
                if low == high:
                    put(a, h, low, mat + '_slab', type='bottom')
                else:
                    put(a, h, low, mat + '_stairs', facing=up, half='bottom')
                    put(a, h, high, mat + '_stairs', facing=down, half='bottom')
                    if thick and mat == trim and end and high - low > 2:
                        put(a, h, low + 1, mat + '_stairs', facing=down, half='top')
                        put(a, h, high - 1, mat + '_stairs', facing=up, half='top')
            for c in range(low + 1, high):
                if across0 <= c <= across1:
                    for a in (along0, along1):
                        if h >= y:
                            put(a, h, c, wall)
            low, high, h = low + 1, high - 1, h + 1
        return h - 1

    def hip(self, x0, z0, x1, z1, y, roof, cap=None, eave=1, steep=0):
        """A roof that rises from all four sides; steep adds rows of full blocks between the steps."""
        x0, z0, x1, z1, h = x0 - eave, z0 - eave, x1 + eave, z1 + eave, y - eave
        first = True
        while x0 <= x1 and z0 <= z1:
            if x1 - x0 < 1 or z1 - z0 < 1:
                self.fill(x0, h, z0, x1, h, z1, roof + '_slab', type='bottom')
                h += 1
                break
            self.fill(x0, h, z0, x1, h, z0, roof + '_stairs', facing=SOUTH, half='bottom')
            self.fill(x0, h, z1, x1, h, z1, roof + '_stairs', facing=NORTH, half='bottom')
            self.fill(x0, h, z0 + 1, x0, h, z1 - 1, roof + '_stairs', facing=EAST, half='bottom')
            self.fill(x1, h, z0 + 1, x1, h, z1 - 1, roof + '_stairs', facing=WEST, half='bottom')
            x0, z0, x1, z1, h = x0 + 1, z0 + 1, x1 - 1, z1 - 1, h + 1
            if steep and not first and x0 <= x1 and z0 <= z1:
                full = cap or FULL.get(roof, roof)
                for _ in range(steep):
                    self.ring(x0, z0, x1, z1, h, h, full)
                    h += 1
            first = False
        return h - 1

    def awning(self, x0, x1, y, z, colors, depth=2):
        for x in range(x0, x1 + 1):
            for d in range(depth):
                self.set(x, y, z - d, colors[(x - x0) % len(colors)] + '_wool')

    # ---- round things ----

    def disk(self, cx, cz, r, y, what, rim_only=False, **props):
        for x, z in circle(cx, cz, r):
            if not rim_only or any((x + dx, z + dz) not in circle(cx, cz, r) for dx, dz in STEP.values()):
                self.set(x, y, z, what, **props)

    def tube(self, cx, cz, r, y0, y1, what, **props):
        for y in range(y0, y1 + 1):
            self.disk(cx, cz, r, y, what, True, **props)

    # ---- the file ----

    def finish(self):
        """Joins fences, panes and walls to their neighbors and turns stairs around corners, as the game does."""
        done = dict(self.cells)
        for pos, (name, props) in self.cells.items():
            p = dict(props)
            if name.endswith('_stairs'):
                p['shape'] = self._stairs_shape(pos, p)
            elif re.search(r'(_fence|_pane|iron_bars)$', name):
                for side in STEP:
                    p[side] = str(self._joins(pos, name, side)).lower()
            done[pos] = name, tuple(sorted(p.items()))
        self.cells = done
        tops = sorted((q for q in done if done[q][0].endswith('_wall')), key=lambda q: -q[1])
        for pos in tops:
            name, props = self.cells[pos]
            self.cells[pos] = name, tuple(sorted(self._wall(pos, name).items()))
        return self

    def _at(self, pos, side):
        dx, dz = STEP[side]
        return self.cells.get((pos[0] + dx, pos[1], pos[2] + dz), ('air', ()))

    def _stairs_shape(self, pos, p):
        facing, half = p['facing'], p['half']

        def free(side):
            name, q = self._at(pos, side)
            q = dict(q)
            return not (name.endswith('_stairs') and q['facing'] == facing and q['half'] == half)

        for side, kind in ((facing, 'outer'), (BACK[facing], 'inner')):
            name, q = self._at(pos, side)
            q = dict(q)
            if name.endswith('_stairs') and q['half'] == half and AXIS[q['facing']] != AXIS[facing]:
                if free(BACK[q['facing']] if kind == 'outer' else q['facing']):
                    return kind + ('_left' if q['facing'] == LEFT[facing] else '_right')
        return 'straight'

    def _sturdy(self, pos, side):
        """Whether the neighbor on that side shows a full face to this block."""
        name, props = self._at(pos, side)
        p = dict(props)
        if name == 'air' or NEVER_JOINED.search(name):
            return False
        if name.endswith('_stairs'):
            shape = self._stairs_shape((pos[0] + STEP[side][0], pos[1], pos[2] + STEP[side][1]), p)
            faces = {p['facing']} if not shape.startswith('outer') else set()
            if shape.startswith('inner'):
                faces.add(LEFT[p['facing']] if shape.endswith('left') else RIGHT[p['facing']])
            return BACK[side] in faces
        if name.endswith('_slab'):
            return p.get('type') == 'double'
        return not NOT_FULL.search(name)

    def _joins(self, pos, name, side):
        other, props = self._at(pos, side)
        p = dict(props)
        if other.endswith('_fence_gate') and not name.endswith('_pane') and name != 'iron_bars':
            return AXIS[p['facing']] != AXIS[side]
        if name.endswith('_fence'):
            if other.endswith('_fence'):
                return (name == 'nether_brick_fence') == (other == 'nether_brick_fence')
        elif re.search(r'(_pane|iron_bars|_wall)$', other):
            return True
        return self._sturdy(pos, side)

    def _wall(self, pos, name):
        x, y, z = pos
        above, props = self.cells.get((x, y + 1, z), ('air', ()))
        up = dict(props)
        full = above != 'air' and not NOT_FULL.search(above) or up.get('half') == 'bottom' and above.endswith('_stairs') \
            or up.get('type') in ('bottom', 'double')
        p = {}
        for side in STEP:
            covered = full or above.endswith('_wall') and up.get(side) != 'none'
            p[side] = ('tall' if covered else 'low') if self._joins(pos, name, side) else 'none'
        none = {s: p[s] == 'none' for s in STEP}
        if above.endswith('_wall') and up.get('up') == 'true':
            post = True
        elif all(none.values()) or none[NORTH] != none[SOUTH] or none[EAST] != none[WEST]:
            post = True
        elif p[NORTH] == p[SOUTH] == 'tall' or p[EAST] == p[WEST] == 'tall':
            post = False
        else:
            post = full or above in ('lantern', 'torch') or above.endswith('_fence')
        return {**p, 'up': str(post).lower()}

    def to_bytes(self, title):
        w, h, l = self.size
        names = ['minecraft:air'] + sorted({text(c) for c in self.cells.values()})
        index = {n: i for i, n in enumerate(names)}
        data = bytearray()
        for y in range(h):
            for z in range(l):
                for x in range(w):
                    c = self.cells.get((x, y, z))
                    n = index[text(c)] if c else 0
                    while n > 127:
                        data.append(n & 127 | 128)
                        n >>= 7
                    data.append(n)
        nbt = compound('', [
            tag(3, 'Version', struct.pack('>i', 2)), tag(3, 'DataVersion', struct.pack('>i', DATA_VERSION)),
            compound('Metadata', [string('Name', title), string('Author', 'StoryNPCs')]),
            tag(2, 'Width', struct.pack('>h', w)), tag(2, 'Height', struct.pack('>h', h)),
            tag(2, 'Length', struct.pack('>h', l)), tag(11, 'Offset', struct.pack('>iiii', 3, 0, 0, 0)),
            tag(3, 'PaletteMax', struct.pack('>i', len(names))),
            compound('Palette', [tag(3, n, struct.pack('>i', i)) for n, i in index.items()]),
            tag(7, 'BlockData', struct.pack('>i', len(data)) + bytes(data)),
            tag(9, 'BlockEntities', struct.pack('>bi', 10, 0))])
        return gzip.compress(nbt, 9, mtime=0)


FULL = {'spruce': 'spruce_planks', 'dark_oak': 'dark_oak_planks', 'oak': 'oak_planks', 'mangrove': 'mangrove_planks',
        'brick': 'bricks', 'stone_brick': 'stone_bricks', 'deepslate_tile': 'deepslate_tiles',
        'deepslate_brick': 'deepslate_bricks', 'cobblestone': 'cobblestone', 'dark_prismarine': 'dark_prismarine',
        'waxed_oxidized_cut_copper': 'waxed_oxidized_cut_copper', 'polished_blackstone': 'polished_blackstone',
        'mud_brick': 'mud_bricks', 'birch': 'birch_planks', 'acacia': 'acacia_planks', 'warped': 'warped_planks',
        'red_nether_brick': 'red_nether_bricks', 'sandstone': 'sandstone', 'cherry': 'cherry_planks',
        'nether_brick': 'nether_bricks'}


def circle(cx, cz, r):
    n = int(r) + 1
    return {(cx + x, cz + z) for x in range(-n, n + 1) for z in range(-n, n + 1) if x * x + z * z <= (r + 0.4) ** 2}


def text(cell):
    name, props = cell
    return 'minecraft:' + name + ('[' + ','.join(f'{k}={v}' for k, v in props) + ']' if props else '')


def tag(kind, name, payload):
    raw = name.encode()
    return struct.pack('>bh', kind, len(raw)) + raw + payload


def string(name, value):
    raw = value.encode()
    return tag(8, name, struct.pack('>h', len(raw)) + raw)


def compound(name, tags):
    return tag(10, name, b''.join(tags) + b'\0')
