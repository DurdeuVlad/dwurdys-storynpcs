"""Houses, shops and the rooms people meet in."""
from blocks import Building, NORTH, SOUTH, WEST, EAST

LEAVES = 'flowering_azalea_leaves'


def body(b, x0, z0, x1, z1, y0, y1, wall, log, base='cobblestone', floor='spruce_planks'):
    """Floor at y0 - 1, walls from y0 to y1 with posts in the corners and beams on top."""
    b.fill(x0, y0 - 1, z0, x1, y0 - 1, z1, base)
    b.fill(x0 + 1, y0 - 1, z0 + 1, x1 - 1, y0 - 1, z1 - 1, floor)
    b.ring(x0, z0, x1, z1, y0, y1, wall)
    if log:
        b.frame(x0, z0, x1, z1, y0, y1, log)


def house_small():
    b = Building(11, 9, 11)
    body(b, 2, 2, 8, 8, 1, 4, 'white_terracotta', 'stripped_spruce_log')
    b.ring(2, 2, 8, 8, 1, 1, 'cobblestone')
    b.gable(2, 2, 8, 8, 5, 'z', 'spruce', 'spruce_planks', 'dark_oak')
    b.door(5, 1, 2, SOUTH, 'spruce')
    b.steps(5, 1, 5, 1, 0, 'cobblestone', SOUTH)
    for x in (3, 7):
        b.window(x, 2, 2, NORTH, 1, 2, planter=LEAVES)
    b.window(2, 2, 4, WEST, 3, 2, shutters='spruce')
    b.window(8, 2, 4, EAST, 2, 2, shutters='spruce')
    b.window(4, 2, 8, SOUTH, 2, 2, shutters='spruce')
    b.set(5, 6, 2, 'glass_pane')
    b.set(5, 6, 8, 'glass_pane')
    b.chimney(7, 7, 1, 7)
    b.set(7, 1, 7, 'furnace', facing=NORTH, lit=True)
    b.bed(3, 1, 6, SOUTH, 'red')
    b.table(7, 1, 4)
    b.set(7, 1, 5, 'spruce_stairs', facing=SOUTH)
    b.set(3, 1, 3, 'barrel', facing='up')
    b.set(6, 1, 7, 'crafting_table')
    b.set(4, 1, 5, 'red_carpet')
    b.set(5, 1, 5, 'red_carpet')
    b.set(5, 4, 5, 'stripped_spruce_log', axis='x')
    b.fill(3, 4, 5, 7, 4, 5, 'stripped_spruce_log', axis='x')
    b.lamp(5, 3, 5)
    return b


def tier_house1():
    """The first of three houses for a family that is doing better and better."""
    b = Building(13, 9, 8)
    body(b, 2, 2, 8, 6, 1, 3, 'packed_mud', 'oak_log', 'coarse_dirt', 'packed_mud')
    b.gable(2, 2, 8, 6, 4, 'x', 'mud_brick', 'packed_mud', 'oak')
    b.mix(0, 0, 0, 12, 8, 7, 'packed_mud', [(18, 'mud_bricks')])
    b.door(4, 1, 2, SOUTH, 'oak')
    b.steps(4, 1, 4, 1, 0, 'mud_brick', SOUTH)
    b.window(6, 2, 2, NORTH, 1, 1, 'oak_fence')
    b.window(2, 2, 4, WEST, 1, 1, 'oak_fence')
    b.window(8, 2, 4, EAST, 1, 1, 'oak_fence')
    b.bed(7, 1, 4, SOUTH, 'brown')
    b.set(3, 1, 5, 'campfire', facing=NORTH, lit=True)
    b.set(3, 1, 4, 'barrel', facing='up')
    b.set(5, 1, 5, 'crafting_table')
    b.torch(4, 3, 5, NORTH)
    # The yard: a pile of wood and a patch of pumpkins behind a fence.
    b.fill(10, 0, 5, 12, 0, 6, 'oak_log', axis='z')
    b.fill(10, 1, 5, 11, 1, 6, 'oak_log', axis='z')
    b.set(10, 0, 2, 'pumpkin')
    b.set(11, 0, 1, 'hay_block', axis='y')
    b.set(11, 1, 1, 'pumpkin')
    b.set(12, 0, 2, 'melon')
    b.set(9, 0, 6, 'composter')
    return b


def tier_house2():
    b = Building(14, 15, 11)
    body(b, 2, 3, 10, 8, 1, 4, 'cobblestone', 'oak_log', 'cobblestone', 'oak_planks')
    b.mix(0, 0, 0, 13, 4, 10, 'cobblestone', [(20, 'stone'), (15, 'mossy_cobblestone')])
    # The upper floor leans out over the door.
    b.fill(2, 5, 2, 10, 5, 8, 'oak_planks')
    b.ring(2, 2, 10, 8, 5, 8, 'birch_planks')
    b.frame(2, 2, 10, 8, 5, 8, 'stripped_oak_log')
    b.fill(3, 5, 2, 9, 5, 2, 'stripped_oak_log', axis='x')
    b.fill(6, 6, 2, 6, 7, 2, 'stripped_oak_log', axis='y')
    b.gable(2, 2, 10, 8, 9, 'x', 'spruce', 'birch_planks', 'dark_oak')
    b.door(6, 1, 3, SOUTH, 'oak')
    b.steps(6, 2, 6, 2, 0, 'cobblestone', SOUTH)
    for x in (2, 10):
        b.fill(x, 0, 2, x, 0, 2, 'cobblestone')
        b.fill(x, 1, 2, x, 4, 2, 'oak_fence')
    for x in (3, 8):
        b.window(x, 2, 3, NORTH, 2, 2)
        b.window(x + (x == 3), 6, 2, NORTH, 1, 2, shutters=None, planter=LEAVES)
    for x, out in ((2, WEST), (10, EAST)):
        b.window(x, 2, 5, out, 2, 2, shutters='oak')
        b.window(x, 6, 4, out, 3, 2, shutters='oak')
        b.set(x, 10, 5, 'glass_pane')
    b.window(5, 2, 8, SOUTH, 3, 2, shutters='oak')
    b.window(5, 6, 8, SOUTH, 3, 2, shutters='oak')
    b.chimney(9, 7, 1, 11)
    b.set(9, 1, 7, 'furnace', facing=NORTH, lit=True)
    b.ladder(3, 7, 1, 5, NORTH)
    b.set(3, 1, 4, 'crafting_table')
    b.set(9, 1, 4, 'barrel', facing='up')
    b.table(6, 1, 6, 'oak', 'white_carpet')
    b.set(5, 1, 6, 'oak_stairs', facing=WEST)
    b.set(7, 1, 6, 'oak_stairs', facing=EAST)
    b.bed(8, 6, 4, EAST, 'green')
    b.bed(8, 6, 6, EAST, 'green')
    b.fill(5, 6, 4, 6, 6, 6, 'green_carpet')
    b.set(3, 6, 4, 'bookshelf')
    b.lamp(6, 4, 5)
    b.fill(6, 8, 3, 6, 8, 7, 'stripped_oak_log', axis='z')
    b.lamp(6, 7, 5)
    return b


def tier_house3():
    b = Building(15, 15, 10)
    body(b, 2, 3, 12, 8, 1, 4, 'bricks', None, 'stone_bricks', 'dark_oak_planks')
    b.ring(2, 3, 12, 8, 1, 1, 'stone_bricks')
    for x in (2, 7, 12):
        for z in (3, 8):
            b.fill(x, 1, z, x, 8, z, 'stone_bricks')
    b.fill(2, 5, 3, 12, 5, 8, 'dark_oak_planks')
    b.ring(2, 3, 12, 8, 5, 5, 'polished_andesite')
    b.ring(2, 3, 12, 8, 6, 8, 'bricks')
    for x in (2, 12):
        for z in (3, 8):
            b.fill(x, 6, z, x, 8, z, 'stone_bricks')
    b.hip(2, 3, 12, 8, 9, 'deepslate_tile')
    # A porch with a balcony on top.
    b.fill(5, 0, 1, 9, 0, 2, 'stone_bricks')
    b.steps(6, 0, 8, 0, 0, 'stone_brick', SOUTH)
    for x in (5, 9):
        b.fill(x, 1, 1, x, 4, 1, 'polished_andesite')
    b.fill(5, 5, 1, 9, 5, 2, 'polished_andesite')
    b.fill(5, 6, 1, 9, 6, 1, 'dark_oak_fence')
    for x in (5, 9):
        b.set(x, 6, 2, 'dark_oak_fence')
    b.lamp(7, 4, 1)
    b.door(7, 1, 3, SOUTH, 'dark_oak')
    b.door(7, 6, 3, SOUTH, 'dark_oak')
    for x in (4, 10):
        for y in (2, 6 + 1):
            b.window(x - (x == 4), y, 3, NORTH, 2, 2 - (y == 7) * 0)
    for x in (4, 9):
        b.window(x, 2, 8, SOUTH, 2, 2)
        b.window(x, 7, 8, SOUTH, 2, 2 - 1)
    for x, out in ((2, WEST), (12, EAST)):
        b.window(x, 2, 5, out, 2, 2, planter=LEAVES)
        b.window(x, 7, 5, out, 2, 1)
    b.chimney(11, 7, 1, 11)
    b.set(11, 1, 7, 'furnace', facing=WEST, lit=True)
    b.ladder(3, 7, 1, 5, NORTH)
    b.set(3, 1, 4, 'bookshelf')
    b.set(3, 2, 4, 'potted_red_tulip')
    b.set(4, 1, 7, 'barrel', facing='up')
    b.table(9, 1, 5, 'dark_oak', 'red_carpet')
    b.set(10, 1, 5, 'dark_oak_stairs', facing=EAST)
    b.set(8, 1, 5, 'dark_oak_stairs', facing=WEST)
    b.bed(10, 6, 5, EAST, 'blue')
    b.bed(10, 6, 6, EAST, 'blue')
    b.set(11, 6, 4, 'bookshelf')
    b.fill(6, 6, 5, 8, 6, 6, 'blue_carpet')
    b.set(4, 6, 4, 'lectern', facing=SOUTH)
    b.lamp(7, 4, 6)
    b.fill(3, 9, 6, 11, 9, 6, 'dark_oak_log', axis='x')
    b.lamp(7, 8, 6)
    return b


def house():
    """A farmer's house in the shape of an L."""
    b = Building(20, 17, 19)
    # The long wing lies along the front, the short one comes forward on the left.
    body(b, 2, 9, 17, 16, 1, 4, 'cobblestone', 'dark_oak_log', 'cobblestone', 'spruce_planks')
    body(b, 2, 3, 8, 12, 1, 4, 'cobblestone', 'dark_oak_log', 'cobblestone', 'spruce_planks')
    b.fill(3, 1, 9, 7, 4, 12, None)
    b.mix(0, 0, 0, 19, 4, 18, 'cobblestone', [(22, 'stone_bricks'), (14, 'andesite')])
    b.fill(2, 5, 9, 17, 5, 16, 'spruce_planks')
    b.fill(2, 5, 3, 8, 5, 9, 'spruce_planks')
    b.ring(2, 9, 17, 16, 5, 8, 'white_terracotta')
    b.ring(2, 3, 8, 12, 5, 8, 'white_terracotta')
    b.fill(3, 6, 9, 7, 8, 12, None)
    for x0, z0, x1, z1 in ((2, 9, 17, 16), (2, 3, 8, 9)):
        for y in (5, 8):
            for z in (z0, z1):
                b.fill(x0, y, z, x1, y, z, 'stripped_dark_oak_log', axis='x')
            for x in (x0, x1):
                b.fill(x, y, z0, x, y, z1, 'stripped_dark_oak_log', axis='z')
        for x in (x0, x1):
            for z in (z0, z1):
                b.fill(x, 5, z, x, 8, z, 'dark_oak_log', axis='y')
    b.fill(3, 5, 9, 7, 5, 9, 'spruce_planks')
    b.fill(3, 8, 9, 7, 8, 9, 'stripped_dark_oak_log', axis='x')
    for x in (12, 15):
        b.fill(x, 6, 9, x, 7, 9, 'dark_oak_log', axis='y')
        b.fill(x, 6, 16, x, 7, 16, 'dark_oak_log', axis='y')
    b.gable(2, 9, 17, 16, 9, 'x', 'spruce', 'white_terracotta', 'dark_oak')
    front = Building(20, 17, 19)
    front.gable(2, 3, 8, 11, 9, 'z', 'spruce', 'white_terracotta', 'dark_oak', end=1)
    for (x, y, z), cell in front.cells.items():
        # Where the two roofs meet, the higher one stays.
        if z <= 11 and (z < 8 or not covered(b, x, y, z)) and not (z >= 10 and cell[0] in ('white_terracotta',)) \
                and cell[0] not in (() if z < 11 else ('dark_oak_stairs', 'dark_oak_slab')):
            b.cells[x, y, z] = cell
    for z in range(9, 12):  # open between the two attics
        for x in range(3, 8):
            for y in range(9, 12):
                if b.name(x, y, z) == 'white_terracotta':
                    b.set(x, y, z, None)
    # A porch in the corner of the L.
    b.fill(9, 0, 6, 16, 0, 8, 'spruce_planks')
    b.steps(11, 5, 12, 5, 0, 'spruce', SOUTH)
    for x in (9, 13, 16):
        b.fill(x, 1, 6, x, 3, 6, 'dark_oak_fence')
    for x in (10, 14, 15):
        b.set(x, 1, 6, 'dark_oak_fence')
    b.fill(9, 4, 6, 16, 4, 6, 'spruce_slab', type='bottom')
    b.fill(9, 4, 7, 16, 4, 8, 'spruce_slab', type='top')
    b.double_door(11, 1, 9, SOUTH, 'spruce')
    b.set(14, 4, 8, 'spruce_planks')
    b.lamp(14, 3, 8)
    b.window(14, 2, 9, NORTH, 2, 2)
    b.window(4, 2, 3, NORTH, 3, 2, shutters='dark_oak', planter=LEAVES)
    b.window(4, 6, 3, NORTH, 3, 2, planter=LEAVES)
    b.set(5, 10, 3, 'glass_pane')
    b.window(10, 6, 9, NORTH, 1, 2, shutters='dark_oak')
    b.window(13, 6, 9, NORTH, 2, 2)
    for z in (5, 12):
        b.window(2, 2, z, WEST, 2, 2, shutters='dark_oak')
        b.window(2, 6, z, WEST, 2, 2, shutters='dark_oak')
    b.window(17, 2, 12, EAST, 2, 2, shutters='dark_oak')
    b.window(17, 6, 12, EAST, 2, 2, shutters='dark_oak')
    b.window(8, 6, 5, EAST, 2, 2, shutters='dark_oak')
    b.window(8, 2, 4, EAST, 2, 2)
    for x in (5, 10, 13):
        b.window(x, 2, 16, SOUTH, 2, 2, shutters='dark_oak' if x != 13 else None)
        b.window(x, 6, 16, SOUTH, 2 if x != 13 else 1, 2)
    b.set(2, 10, 12, 'glass_pane')
    b.set(17, 10, 12, 'glass_pane')
    b.chimney(16, 15, 1, 12, 'stone_bricks')
    # Down here: kitchen and table. Up there: beds.
    b.set(16, 1, 15, 'smoker', facing=WEST, lit=True)
    b.set(16, 1, 14, 'crafting_table')
    b.set(15, 1, 15, 'barrel', facing='up')
    b.set(16, 1, 10, 'barrel', facing='up')
    b.fill(12, 1, 13, 13, 1, 13, 'spruce_fence')
    b.fill(12, 2, 13, 13, 2, 13, 'white_carpet')
    for x in (12, 13):
        b.set(x, 1, 12, 'spruce_stairs', facing=NORTH)
        b.set(x, 1, 14, 'spruce_stairs', facing=SOUTH)
    b.ladder(3, 15, 1, 5, NORTH)
    b.fill(4, 1, 5, 6, 1, 8, 'red_carpet')
    b.set(3, 1, 4, 'bookshelf')
    b.set(7, 1, 8, 'spruce_stairs', facing=EAST)
    b.set(7, 1, 7, 'spruce_stairs', facing=EAST)
    b.bed(4, 6, 5, NORTH, 'red')
    b.bed(6, 6, 5, NORTH, 'red')
    b.set(5, 6, 4, 'barrel', facing='up')
    b.set(5, 7, 4, 'potted_poppy')
    b.bed(15, 6, 10, EAST, 'yellow')
    b.bed(15, 6, 14, EAST, 'yellow')
    b.fill(12, 6, 11, 14, 6, 14, 'yellow_carpet')
    b.lamp(12, 4, 11)
    b.lamp(5, 4, 6)
    b.fill(12, 8, 10, 12, 8, 15, 'stripped_dark_oak_log', axis='z')
    b.lamp(12, 7, 12)
    b.fill(3, 8, 7, 7, 8, 7, 'stripped_dark_oak_log', axis='x')
    b.lamp(5, 7, 7)
    return b


def covered(b, x, y, z):
    """Whether something of the building lies at or above that place."""
    return any((x, up, z) in b.cells for up in range(y, b.size[1]))


def bakery():
    b = Building(17, 16, 11)
    body(b, 2, 2, 11, 9, 1, 4, 'mud_bricks', 'spruce_log', 'mud_bricks', 'smooth_stone')
    b.fill(2, 5, 2, 11, 5, 9, 'spruce_planks')
    b.ring(2, 2, 11, 9, 5, 7, 'orange_terracotta')
    b.frame(2, 2, 11, 9, 5, 7, 'spruce_log')
    b.gable(2, 2, 11, 9, 8, 'z', 'dark_oak', 'orange_terracotta', 'spruce')
    # The shop front.
    b.door(9, 1, 2, SOUTH, 'spruce')
    b.steps(9, 1, 9, 1, 0, 'mud_brick', SOUTH)
    b.window(3, 2, 2, NORTH, 5, 2, 'glass')
    for x in range(3, 8):
        b.set(x, 1, 1, 'spruce_stairs', facing=SOUTH, half='top')
        b.set(x, 4, 1, ('white' if x % 2 else 'orange') + '_wool')
        b.set(x, 3, 0, ('white' if x % 2 else 'orange') + '_wool')
    b.fill(3, 1, 3, 7, 1, 3, 'spruce_slab', type='top')
    for x, thing in zip(range(3, 8), ('cake', 'red_candle', 'cake', 'potted_allium', 'cake')):
        b.set(x, 2, 3, thing)
    # The oven stands against the east wall and goes up to the sky.
    b.fill(12, 0, 4, 14, 3, 8, 'bricks')
    b.fill(12, 4, 5, 13, 5, 7, 'bricks')
    b.fill(12, 6, 5, 13, 13, 6, 'bricks')
    for x in (12, 13):
        for z in (5, 6):
            b.set(x, 14, z, 'campfire', facing=NORTH, lit=True, signal_fire=False)
    b.fill(12, 4, 4, 14, 4, 4, 'brick_stairs', facing=SOUTH)
    b.fill(12, 4, 8, 14, 4, 8, 'brick_stairs', facing=NORTH)
    b.fill(14, 4, 5, 14, 4, 7, 'brick_stairs', facing=WEST)
    for z, oven in ((5, 'furnace'), (6, 'smoker'), (7, 'furnace')):
        b.set(11, 1, z, oven, facing=WEST, lit=True)
        b.set(11, 2, z, oven, facing=WEST, lit=True)
    b.fill(11, 3, 4, 11, 3, 8, 'bricks')
    # Inside.
    b.fill(4, 1, 5, 7, 1, 5, 'spruce_planks')
    b.fill(4, 2, 5, 7, 2, 5, 'white_carpet')
    b.set(3, 1, 7, 'hay_block', axis='y')
    b.set(3, 1, 8, 'hay_block', axis='y')
    b.set(3, 2, 8, 'hay_block', axis='z')
    b.set(5, 1, 8, 'barrel', facing='up')
    b.set(6, 1, 8, 'barrel', facing='up')
    b.set(6, 2, 8, 'barrel', facing=NORTH)
    b.set(7, 1, 8, 'crafting_table')
    b.ladder(9, 8, 1, 5, NORTH)
    b.window(2, 2, 5, WEST, 2, 2, shutters='spruce')
    b.lamp(5, 4, 6)
    # The baker lives upstairs.
    b.window(4, 6, 2, NORTH, 1, 1, shutters='spruce')
    b.window(9, 6, 2, NORTH, 1, 1, shutters='spruce')
    b.window(6, 8, 2, NORTH, 2, 2)
    b.window(6, 8, 9, SOUTH, 2, 2)
    b.window(2, 6, 5, WEST, 2, 1, shutters='spruce')
    b.window(5, 6, 9, SOUTH, 2, 1, shutters='spruce')
    b.bed(3, 6, 4, NORTH, 'orange')
    b.fill(4, 6, 5, 7, 6, 6, 'orange_carpet')
    b.set(3, 6, 8, 'bookshelf')
    b.set(4, 6, 8, 'barrel', facing='up')
    b.fill(3, 8, 6, 10, 8, 6, 'spruce_log', axis='x')
    b.lamp(7, 7, 6)
    return b


def shop():
    b = Building(15, 13, 14)
    body(b, 2, 3, 12, 11, 1, 5, 'light_blue_terracotta', 'stripped_birch_log', 'stone_bricks', 'birch_planks')
    b.ring(2, 3, 12, 11, 1, 1, 'stone_bricks')
    # A flat roof behind a low wall, and a sign made of wool.
    b.fill(3, 5, 4, 11, 5, 10, 'birch_planks')
    b.ring(2, 3, 12, 11, 6, 6, 'stone_bricks')
    b.ring(2, 3, 12, 11, 7, 7, 'stone_brick_slab', type='bottom')
    b.fill(4, 6, 3, 10, 9, 3, 'stripped_birch_log', axis='x')
    b.fill(5, 7, 3, 9, 8, 3, 'blue_wool')
    b.fill(6, 7, 3, 8, 7, 3, 'yellow_wool')
    b.set(7, 8, 3, 'yellow_wool')
    b.fill(4, 10, 3, 10, 10, 3, 'birch_slab', type='bottom')
    b.double_door(7, 1, 3, SOUTH, 'birch')
    b.fill(6, 0, 2, 9, 0, 2, 'stone_brick_stairs', facing=SOUTH)
    b.window(3, 2, 3, NORTH, 3, 2, 'glass')
    b.window(10, 2, 3, NORTH, 2, 2, 'glass')
    b.awning(2, 12, 4, 2, ('blue', 'white'))
    for x in (2, 12):
        b.fill(x, 0, 1, x, 3, 1, 'birch_fence')
    for z in (5, 8):
        b.window(2, 2, z, WEST, 2, 2, shutters='birch')
        b.window(12, 2, z, EAST, 2, 2, shutters='birch')
    b.fill(3, 0, 1, 4, 0, 2, 'barrel', facing='up')
    b.set(3, 1, 2, 'pumpkin')
    b.set(4, 1, 2, 'melon')
    b.set(11, 0, 2, 'barrel', facing='up')
    b.set(11, 1, 2, 'potted_oxeye_daisy')
    # A counter, shelves and a store room.
    b.fill(4, 1, 7, 8, 1, 7, 'stripped_birch_log', axis='x')
    b.set(5, 2, 7, 'lantern', hanging=False)
    b.set(7, 2, 7, 'potted_cornflower')
    b.fill(3, 1, 10, 9, 1, 10, 'barrel', facing=NORTH)
    b.fill(3, 2, 10, 9, 2, 10, 'birch_slab', type='bottom')
    for x, thing in zip(range(3, 10), ('white_candle', 'potted_fern', 'red_candle', 'decorated_pot', 'potted_poppy',
                                       'blue_candle', 'potted_azure_bluet')):
        b.set(x, 3, 10, thing) if thing != 'decorated_pot' else b.set(x, 3, 10, thing, facing=NORTH)
    b.fill(3, 2, 10, 9, 2, 10, 'bookshelf')
    b.fill(11, 1, 9, 11, 2, 10, 'barrel', facing=WEST)
    b.set(11, 1, 6, 'crafting_table')
    b.fill(5, 1, 4, 10, 1, 5, 'light_blue_carpet')
    b.lamp(5, 4, 5)
    b.lamp(9, 4, 8)
    return b


def stall_frame(b, wood, colors, depth):
    w = b.size[0]
    for x in (0, w - 1):
        for z in (1, depth):
            b.fill(x, 0, z, x, 2, z, wood + '_fence')
    for x in range(w):
        color = colors[x % len(colors)] + '_wool'
        b.set(x, 3, 0, color)
        b.set(x, 3, 1, color)
        for z in range(2, depth + 1):
            b.set(x, 4 if z < depth else 3, z, color)


def stall():
    """Fruit and vegetables."""
    b = Building(7, 5, 5)
    stall_frame(b, 'oak', ('red', 'white'), 4)
    b.fill(1, 0, 1, 5, 0, 1, 'barrel', facing=NORTH)
    b.set(1, 1, 1, 'melon')
    b.set(2, 1, 1, 'oak_trapdoor', facing=NORTH, half='bottom', open=False)
    b.set(3, 1, 1, 'pumpkin')
    b.set(4, 1, 1, 'potted_red_mushroom')
    b.set(5, 1, 1, 'melon')
    b.set(1, 0, 4, 'composter')
    b.set(5, 0, 4, 'hay_block', axis='y')
    b.set(4, 0, 4, 'barrel', facing='up')
    b.lamp(3, 3, 2)
    return b


def stall2():
    """Cloth and carpets."""
    b = Building(7, 5, 5)
    stall_frame(b, 'dark_oak', ('purple', 'purple', 'yellow'), 4)
    b.fill(1, 0, 1, 5, 0, 1, 'dark_oak_slab', type='top')
    for x, color in zip(range(1, 6), ('red', 'lime', 'light_blue', 'pink', 'orange')):
        b.set(x, 1, 1, color + '_carpet')
    for x, color in ((1, 'cyan'), (2, 'magenta'), (4, 'green'), (5, 'white')):
        b.set(x, 0, 4, color + '_wool')
    b.set(1, 1, 4, 'orange_wool')
    b.set(5, 1, 4, 'blue_wool')
    b.set(3, 0, 4, 'loom', facing=NORTH)
    b.lamp(3, 3, 2)
    return b


def stall3():
    """Pots and flowers."""
    b = Building(7, 5, 5)
    stall_frame(b, 'birch', ('green', 'lime', 'white'), 4)
    b.fill(1, 0, 1, 5, 0, 1, 'terracotta')
    for x, plant in zip(range(1, 6), ('potted_poppy', 'potted_fern', 'potted_blue_orchid', 'potted_dandelion',
                                      'potted_pink_tulip')):
        b.set(x, 1, 1, plant)
    b.set(1, 0, 4, 'decorated_pot', facing=NORTH)
    b.set(2, 0, 4, 'moss_block')
    b.set(2, 1, 4, 'azalea')
    b.set(4, 0, 4, 'moss_block')
    b.set(4, 1, 4, 'flowering_azalea')
    b.set(5, 0, 4, 'decorated_pot', facing=NORTH)
    b.lamp(3, 3, 2)
    return b


def inn():
    b = Building(27, 18, 18)
    body(b, 2, 5, 24, 15, 1, 5, 'stone_bricks', 'dark_oak_log', 'cobblestone', 'spruce_planks')
    b.mix(0, 0, 0, 26, 5, 17, 'stone_bricks', [(16, 'cracked_stone_bricks'), (12, 'mossy_stone_bricks')])
    b.fill(2, 6, 5, 24, 6, 15, 'spruce_planks')
    b.ring(2, 5, 24, 15, 6, 9, 'yellow_terracotta')
    b.frame(2, 5, 24, 15, 6, 9, 'dark_oak_log')
    b.ring(2, 5, 24, 15, 6, 6, 'dark_oak_planks')
    for x in (7, 13, 19):
        b.fill(x, 1, 5, x, 9, 5, 'dark_oak_log', axis='y')
        b.fill(x, 1, 15, x, 9, 15, 'dark_oak_log', axis='y')
    b.gable(2, 5, 24, 15, 10, 'x', 'spruce', 'yellow_terracotta', 'dark_oak')
    # The porch, with the door in the middle and a table on either side.
    b.fill(8, 0, 1, 18, 0, 4, 'spruce_planks')
    b.steps(12, 0, 14, 0, 0, 'spruce', SOUTH)
    for x in (8, 11, 15, 18):
        b.fill(x, 1, 1, x, 4, 1, 'dark_oak_fence')
    for x in (9, 10, 16, 17):
        b.set(x, 1, 1, 'dark_oak_fence')
    b.fill(8, 5, 1, 18, 5, 4, 'spruce_planks')
    b.fill(8, 5, 1, 18, 5, 1, 'stripped_dark_oak_log', axis='x')
    b.fill(8, 6, 1, 18, 6, 1, 'dark_oak_fence')
    for z in (2, 3, 4):
        b.set(8, 6, z, 'dark_oak_fence')
        b.set(18, 6, z, 'dark_oak_fence')
    b.lamp(11, 4, 3)
    b.lamp(15, 4, 3)
    for x in (9, 16):
        b.table(x, 1, 3)
        b.set(x + 1, 1, 3, 'spruce_stairs', facing=EAST)
    b.fill(13, 1, 5, 14, 4, 5, 'stone_bricks')
    b.fill(12, 1, 5, 12, 4, 5, 'dark_oak_log', axis='y')
    b.fill(15, 1, 5, 15, 4, 5, 'dark_oak_log', axis='y')
    b.double_door(13, 1, 5, SOUTH, 'dark_oak')
    b.fill(12, 7, 5, 12, 8, 5, 'yellow_terracotta')
    b.door(14, 7, 5, SOUTH, 'dark_oak')
    for x in (4, 9, 16, 21):
        b.window(x, 2, 5, NORTH, 2, 2, shutters='spruce')
        b.window(x, 7, 5, NORTH, 2, 2, shutters='spruce')
        b.window(x, 2, 15, SOUTH, 2, 2, shutters='spruce')
        b.window(x, 7, 15, SOUTH, 2, 2, shutters='spruce')
    for x, out in ((2, WEST), (24, EAST)):
        for z in (7, 12):
            b.window(x, 2, z, out, 2, 2, shutters='spruce')
            b.window(x, 7, z, out, 2, 2, shutters='spruce')
        b.window(x, 11, 10, out, 1, 2)
    # The taproom: bar on the left, fireplace on the right, tables between them.
    b.fill(5, 1, 8, 5, 1, 13, 'stripped_spruce_log', axis='z')
    b.fill(3, 1, 8, 4, 1, 8, 'stripped_spruce_log', axis='x')
    b.set(4, 1, 8, 'spruce_fence_gate', facing=NORTH, open=False)
    b.fill(3, 1, 10, 3, 1, 14, 'barrel', facing=EAST)
    b.fill(3, 2, 11, 3, 2, 13, 'barrel', facing=EAST)
    b.set(5, 2, 9, 'potted_dandelion')
    b.set(5, 2, 12, 'lantern', hanging=False)
    for z in (9, 11, 13):
        b.set(6, 1, z, 'spruce_stairs', facing=EAST)
    for x in (10, 16):
        for z in (9, 12):
            b.fill(x, 1, z, x + 1, 1, z, 'spruce_fence')
            b.fill(x, 2, z, x + 1, 2, z, 'red_carpet')
            b.set(x - 1, 1, z, 'spruce_stairs', facing=WEST)
            b.set(x + 2, 1, z, 'spruce_stairs', facing=EAST)
        b.lamp(x, 5, 10)
        b.fill(x, 5, 10, x, 5, 10, 'spruce_fence')
        b.lamp(x, 4, 10)
    b.fill(23, 1, 9, 23, 5, 11, 'bricks')
    b.set(23, 1, 10, 'campfire', facing=WEST, lit=True)
    b.set(23, 2, 10, None)
    b.fill(23, 6, 10, 23, 14, 10, 'bricks')
    b.chimney(23, 10, 6, 15)
    b.set(22, 1, 14, 'barrel', facing='up')
    b.ladder(20, 14, 1, 6, NORTH)
    # Upstairs: a corridor with two rooms on either side of the landing.
    b.fill(3, 7, 10, 22, 9, 10, 'spruce_planks')
    b.fill(9, 7, 10, 18, 9, 10, None)
    for x in (8, 18):
        b.fill(x, 7, 6, x, 9, 14, 'spruce_planks')
    b.fill(3, 9, 6, 22, 9, 14, 'spruce_slab', type='bottom')
    for x in (8, 18):
        b.fill(x, 9, 6, x, 9, 14, 'dark_oak_log', axis='z')
        for z, hinge in ((8, 'left'), (12, 'right')):
            b.door(x, 7, z, WEST if x == 8 else EAST, 'spruce', hinge)
    for x, head in ((4, WEST), (22, EAST)):
        for z, color in ((7, 'red'), (13, 'blue')):
            b.bed(x, 7, z, head, color)
            b.fill(5 if x == 4 else 19, 7, z, 6 if x == 4 else 20, 7, z, color + '_carpet')
            b.set(3 if x == 4 else 23, 7, 11 if z == 13 else 9, 'barrel', facing='up')
    for x in (5, 21):
        for z in (8, 12):
            b.lamp(x, 8, z)
    b.set(10, 7, 14, 'bookshelf')
    b.set(11, 7, 14, 'bookshelf')
    b.table(16, 7, 8)
    b.lamp(13, 8, 10)
    b.set(20, 7, 14, None)
    return b


def library():
    b = Building(23, 18, 19)
    body(b, 3, 4, 19, 16, 1, 10, 'stone_bricks', None, 'polished_andesite', 'dark_oak_planks')
    b.ring(3, 4, 19, 16, 1, 1, 'polished_andesite')
    b.ring(3, 4, 19, 16, 10, 10, 'chiseled_stone_bricks')
    for x in (3, 7, 11, 15, 19):
        for z in (4, 16):
            b.fill(x, 1, z, x, 9, z, 'polished_andesite')
    for z in (8, 12):
        for x in (3, 19):
            b.fill(x, 1, z, x, 9, z, 'polished_andesite')
    b.hip(3, 4, 19, 16, 11, 'dark_prismarine')
    # Four pillars carry the porch.
    b.fill(6, 0, 1, 16, 0, 3, 'polished_andesite')
    b.fill(7, 0, 0, 15, 0, 0, 'polished_andesite_stairs', facing=SOUTH)
    for x in (6, 9, 13, 16):
        b.set(x, 1, 1, 'chiseled_quartz_block')
        b.fill(x, 2, 1, x, 5, 1, 'quartz_pillar', axis='y')
        b.set(x, 6, 1, 'chiseled_quartz_block')
    b.fill(6, 7, 1, 16, 7, 3, 'smooth_quartz')
    b.gable(6, 1, 16, 3, 8, 'z', 'dark_prismarine', 'smooth_quartz', 'dark_prismarine', eave=0, end=0, thick=False)
    b.double_door(11, 1, 4, SOUTH, 'dark_oak')
    b.fill(10, 1, 4, 10, 3, 4, 'polished_andesite')
    b.fill(13, 1, 4, 13, 3, 4, 'polished_andesite')
    b.fill(10, 3, 4, 13, 3, 4, 'chiseled_stone_bricks')
    b.lamp(8, 6, 2)
    b.lamp(14, 6, 2)
    for x in (4, 16):
        b.window(x, 3, 4, NORTH, 3, 5)
    b.window(9, 5, 4, NORTH, 2, 2)
    for x in (4, 8, 12, 16):
        b.window(x, 3, 16, SOUTH, 3, 5)
    for x, out in ((3, WEST), (19, EAST)):
        for z in (5, 9, 13):
            b.window(x, 3, z, out, 3, 5)
    # A gallery runs around the reading room.
    b.ring(4, 5, 18, 15, 5, 5, 'dark_oak_planks')
    b.ring(5, 6, 17, 14, 5, 5, 'dark_oak_planks')
    b.ring(5, 6, 17, 14, 6, 6, 'dark_oak_fence')
    b.ladder(4, 12, 1, 5, EAST)
    for x in (4, 18):
        for z in (5, 8, 12, 15):
            if (x, z) != (4, 12):
                b.fill(x, 1, z, x, 4, z, 'bookshelf')
    for x in (7, 11, 15):
        for y0, y1 in ((1, 4), (6, 8)):
            b.fill(x, y0, 15, x, y1, 15, 'bookshelf')
    for x in (6, 16):
        for z in (8, 12):
            b.fill(x - 1, 1, z, x + 1, 3, z, 'bookshelf')
    b.fill(9, 1, 7, 13, 1, 13, 'green_carpet')
    for z in (9, 11):
        b.fill(10, 1, z, 12, 1, z, 'dark_oak_fence')
        b.fill(10, 2, z, 12, 2, z, 'dark_oak_pressure_plate')
        b.set(9, 1, z, 'dark_oak_stairs', facing=WEST)
        b.set(13, 1, z, 'dark_oak_stairs', facing=EAST)
    b.set(11, 1, 14, 'lectern', facing=NORTH)
    b.set(11, 2, 9, 'candle')
    b.set(11, 2, 11, 'candle')
    b.fill(4, 10, 10, 18, 10, 10, 'dark_oak_log', axis='x')
    for x in (7, 11, 15):
        b.fill(x, 8, 10, x, 9, 10, 'dark_oak_fence')
        b.lamp(x, 7, 10)
    return b


def guild_house():
    b = Building(35, 23, 27)
    # The hall in the middle, a wing on either side of it.
    body(b, 11, 4, 23, 23, 1, 9, 'stone_bricks', None, 'polished_andesite', 'dark_oak_planks')
    for x0, x1 in ((3, 11), (23, 31)):
        body(b, x0, 8, x1, 21, 1, 5, 'stone_bricks', None, 'polished_andesite', 'spruce_planks')
        b.fill(x0, 5, 8, x1, 5, 21, 'spruce_planks')
        b.ring(x0, 8, x1, 21, 5, 5, 'stripped_dark_oak_log', axis='y')
        b.ring(x0, 8, x1, 21, 6, 8, 'red_terracotta')
        b.frame(x0, 8, x1, 21, 5, 8, 'dark_oak_log')
        b.gable(x0, 8, x1, 21, 9, 'z', 'deepslate_tile', 'red_terracotta', 'dark_oak')
    b.ring(11, 4, 23, 23, 1, 9, 'stone_bricks')
    b.fill(12, 1, 5, 22, 9, 22, None)
    b.fill(12, 10, 5, 22, 16, 22, None)
    b.mix(0, 0, 0, 34, 9, 26, 'stone_bricks', [(14, 'andesite'), (10, 'cracked_stone_bricks')])
    for x in (11, 23):
        for z in (4, 9, 14, 19, 23):
            b.fill(x, 0, z, x, 9, z, 'polished_andesite')
    b.gable(11, 4, 23, 23, 10, 'z', 'deepslate_tile', 'stone_bricks', 'dark_oak', eave=0)
    # The front: a great door under a round window, with banners beside it.
    for x in (14, 20):
        b.fill(x, 0, 3, x, 7, 3, 'polished_andesite')
        b.set(x, 8, 3, 'polished_andesite_slab', type='bottom')
        b.lamp(x + (1 if x == 14 else -1), 6, 3)
    b.fill(15, 7, 3, 19, 7, 3, 'polished_andesite')
    b.fill(14, 0, 2, 20, 0, 3, 'polished_andesite')
    b.fill(14, 0, 1, 20, 0, 1, 'polished_andesite_stairs', facing=SOUTH)
    b.fill(15, 1, 4, 19, 5, 4, 'stripped_dark_oak_log', axis='y')
    b.double_door(16, 1, 4, SOUTH, 'dark_oak')
    b.fill(18, 1, 4, 18, 5, 4, 'stripped_dark_oak_log', axis='y')
    b.window(16, 3, 4, NORTH, 2, 2)
    b.disk(17, 4, 0, 11, 'red_stained_glass_pane')
    for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        b.set(17 + dx, 11 + dy, 4, 'yellow_stained_glass_pane' if not dx and not dy else 'red_stained_glass_pane')
    for x in (12, 22):
        b.set(x, 7, 3, 'red_wall_banner', facing=NORTH)
        b.window(x, 2, 4, NORTH, 1, 3)
    for x0, x1, out, x in ((3, 11, WEST, 3), (23, 31, EAST, 31)):
        b.window(x0 + 2, 2, 8, NORTH, 2, 2)
        b.window(x0 + 5, 2, 8, NORTH, 2, 2)
        b.window(x0 + 2, 6, 8, NORTH, 2, 2, planter=LEAVES)
        b.window(x0 + 5, 6, 8, NORTH, 2, 2, planter=LEAVES)
        b.window(x0 + 3, 10, 8, NORTH, 3, 1)
        for z in (10, 14, 18):
            b.window(x, 2, z, out, 2, 2)
            b.window(x, 6, z, out, 2, 2, shutters='dark_oak')
        b.window(x0 + 3, 2, 21, SOUTH, 3, 2)
        b.window(x0 + 3, 6, 21, SOUTH, 3, 2)
    for x in (14, 19):
        b.window(x, 3, 23, SOUTH, 2, 5, 'red_stained_glass_pane')
    b.set(17, 12, 23, 'yellow_stained_glass_pane')
    # The hall: a long table, a red carpet to the seat of the master.
    b.fill(17, 1, 5, 17, 1, 19, 'red_carpet')
    for x in (14, 20):
        b.fill(x, 1, 8, x, 1, 16, 'dark_oak_fence')
        b.fill(x, 2, 8, x, 2, 16, 'white_carpet')
        for z in range(8, 17, 2):
            b.set(x - 1, 1, z, 'dark_oak_stairs', facing=WEST)
            b.set(x + 1, 1, z, 'dark_oak_stairs', facing=EAST)
    b.fill(13, 1, 20, 21, 1, 22, 'polished_andesite')
    b.fill(15, 1, 19, 19, 1, 19, 'polished_andesite_stairs', facing=SOUTH)
    b.fill(16, 2, 22, 18, 4, 22, 'dark_oak_planks')
    b.set(17, 2, 21, 'red_nether_brick_stairs', facing=SOUTH)
    b.set(17, 4, 21, 'red_wall_banner', facing=NORTH)
    b.set(15, 2, 21, 'lectern', facing=NORTH)
    b.set(19, 2, 21, 'barrel', facing='up')
    for z in (7, 12, 17):
        b.fill(12, 9, z, 22, 9, z, 'dark_oak_log', axis='x')
        for x in (14, 20):
            b.fill(x, 7, z, x, 8, z, 'dark_oak_fence')
            b.lamp(x, 6, z)
    # The way into the wings, below and above.
    for x, inward in ((11, WEST), (23, EAST)):
        b.fill(x, 1, 10, x, 4, 11, 'stone_bricks')
        b.double_door(x, 1, 10 if inward == WEST else 11, inward, 'dark_oak') if inward == EAST \
            else b.double_door(x, 1, 11, inward, 'dark_oak')
    # West: smithy and store. East: kitchen. Above them: beds.
    for z in (10, 12, 14):
        b.set(4, 1, z, 'blast_furnace' if z != 12 else 'furnace', facing=EAST, lit=True)
    b.set(4, 1, 16, 'smithing_table')
    b.set(4, 1, 17, 'stonecutter', facing=EAST)
    b.set(7, 1, 14, 'grindstone', face='floor', facing=NORTH)
    b.set(8, 1, 14, 'crafting_table')
    b.fill(5, 1, 20, 9, 1, 20, 'barrel', facing='up')
    b.fill(6, 2, 20, 8, 2, 20, 'barrel', facing=NORTH)
    b.lamp(7, 4, 12)
    b.lamp(7, 4, 17)
    for z in (10, 12, 14):
        b.set(30, 1, z, 'smoker', facing=WEST, lit=True)
    b.set(30, 1, 11, 'crafting_table')
    b.set(30, 1, 13, 'water_cauldron', level=3)
    b.fill(26, 1, 12, 26, 1, 16, 'spruce_planks')
    b.set(26, 2, 13, 'cake')
    b.set(26, 2, 15, 'potted_fern')
    b.fill(25, 1, 20, 29, 1, 20, 'barrel', facing='up')
    b.fill(26, 1, 18, 28, 1, 18, 'hay_block', axis='x')
    b.lamp(27, 4, 12)
    b.lamp(27, 4, 17)
    for x0, side, wall_x in ((3, WEST, 4), (23, EAST, 30)):
        lx = 10 if x0 == 3 else 24
        b.ladder(lx, 20, 1, 5, NORTH)
        for z in (10, 13, 16):
            foot = wall_x + (1 if side == WEST else -1)
            b.bed(foot, 6, z, side, 'red' if x0 == 3 else 'green')
            b.set(wall_x, 6, z + 1, 'barrel', facing='up')
        b.fill(x0 + 4, 6, 10, x0 + 5 - (x0 != 3), 6, 18, ('red' if x0 == 3 else 'green') + '_carpet')
        b.fill(x0 + 1, 8, 14, x0 + 7, 8, 14, 'dark_oak_log', axis='x')
        b.lamp(x0 + 4, 7, 14)
        b.set(x0 + 4, 6, 20, 'bookshelf')
        b.set(x0 + 5, 6, 20, 'bookshelf')
    b.chimney(4, 12, 6, 12, 'stone_bricks')
    b.chimney(30, 12, 6, 12, 'stone_bricks')
    for x in (4, 30):
        b.fill(x, 2, 12, x, 5, 12, 'stone_bricks')
    return b


HOMES = [house_small, house, tier_house1, tier_house2, tier_house3, bakery, shop, stall, stall2, stall3, inn, library,
         guild_house]
