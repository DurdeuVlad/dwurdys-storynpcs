"""Workplaces, towers, walls and everything else that is no home."""
from blocks import Building, NORTH, SOUTH, WEST, EAST, STEP, circle
from homes import body, LEAVES


def barn():
    b = Building(20, 14, 18)
    body(b, 3, 3, 14, 16, 1, 5, 'mangrove_planks', 'stripped_birch_log', 'cobblestone', 'coarse_dirt')
    b.ring(3, 3, 14, 16, 1, 1, 'cobblestone')
    # A broken roof: steep below, flat above.
    for z in range(2, 18):
        mat = 'birch' if z in (2, 17) else 'dark_oak'
        for x, y in ((2, 5), (3, 6), (3, 7), (4, 8), (5, 9), (6, 10), (7, 10), (8, 11)):
            for side, px in ((EAST, x), (WEST, 17 - x)):
                if y == 6:
                    b.set(px, y, z, mat + '_planks')
                elif x >= 6:
                    b.set(px, y, z, mat + '_slab', type='top' if x == 7 else 'bottom')
                else:
                    b.set(px, y, z, mat + '_stairs', facing=side)
    for z in (3, 16):
        for y, (x0, x1) in {6: (4, 13), 7: (4, 13), 8: (5, 12), 9: (6, 11)}.items():
            b.fill(x0, y, z, x1, y, z, 'mangrove_planks')
        b.fill(3, 5, z, 14, 5, z, 'stripped_birch_log', axis='x')
    # Big gates in front, framed in white, with a hatch for the hay above.
    b.fill(6, 1, 3, 11, 4, 3, 'stripped_birch_log', axis='y')
    b.fill(7, 1, 3, 10, 3, 3, None)
    for x, hinge in ((7, EAST), (10, WEST)):
        for y in (1, 2, 3):
            b.set(x, y, 2, 'mangrove_trapdoor', facing=NORTH, half='bottom', open=True)
            b.set(x + (-1 if x == 7 else 1), y, 2, 'mangrove_trapdoor', facing=NORTH, half='bottom', open=True)
    for x in (7, 10):
        for y in (1, 2, 3):
            b.set(x, y, 2, None)
    b.fill(7, 0, 2, 10, 0, 2, 'cobblestone_stairs', facing=SOUTH)
    b.window(8, 7, 3, NORTH, 2, 2, 'oak_fence')
    b.set(8, 9, 3, 'stripped_birch_log', axis='x')
    b.set(9, 9, 3, 'stripped_birch_log', axis='x')
    b.fill(8, 9, 0, 8, 9, 2, 'spruce_log', axis='z')
    b.fill(8, 7, 0, 8, 8, 0, 'spruce_fence')
    b.lamp(8, 6, 0)
    for z in (6, 11):
        b.window(3, 3, z, WEST, 2, 1, shutters='birch')
        b.window(14, 3, z, EAST, 2, 1, shutters='birch')
    b.window(8, 7, 16, SOUTH, 2, 2)
    b.door(12, 1, 16, NORTH, 'spruce')
    # Stalls to the right, tools and barrels to the left, the hay loft at the back.
    for z in (4, 8, 12):
        b.fill(11, 1, z, 13, 1, z, 'spruce_fence')
        b.fill(11, 2, z, 11, 3, z, 'spruce_fence')
    for z in (5, 9):
        b.fill(11, 1, z, 11, 1, z + 2, 'spruce_fence')
        b.set(11, 1, z + 1, 'spruce_fence_gate', facing=EAST, open=False)
        b.set(13, 1, z, 'hay_block', axis='y')
        b.set(13, 1, z + 2, 'water_cauldron', level=3)
    b.fill(4, 5, 10, 13, 5, 15, 'spruce_planks')
    b.fill(4, 5, 10, 13, 5, 10, 'stripped_spruce_log', axis='x')
    b.fill(4, 6, 10, 13, 6, 10, 'spruce_fence')
    b.set(5, 6, 10, None)
    for x, z in ((8, 13), (8, 14), (9, 13), (9, 14), (9, 15), (10, 14), (10, 15), (11, 15), (12, 14), (12, 15), (8, 15),
                 (13, 15), (7, 15), (11, 14)):
        b.set(x, 6, z, 'hay_block', axis='x' if x % 2 else 'z')
    for x, z in ((9, 14), (10, 15), (9, 15), (8, 15)):
        b.set(x, 7, z, 'hay_block', axis='y')
    b.fill(4, 1, 4, 4, 1, 7, 'barrel', facing='up')
    b.set(4, 2, 4, 'barrel', facing=EAST)
    b.set(4, 2, 5, 'barrel', facing=EAST)
    b.set(4, 1, 9, 'composter')
    b.set(4, 1, 12, 'crafting_table')
    b.ladder(4, 10, 1, 5, EAST)
    b.set(3, 5, 10, 'stripped_birch_log', axis='z')
    b.set(4, 6, 10, None)
    b.fill(4, 1, 14, 6, 1, 15, 'hay_block', axis='x')
    b.lamp(8, 4, 12)
    b.fill(4, 6, 6, 13, 6, 6, 'spruce_log', axis='x')
    b.lamp(8, 5, 6)
    # A pen beside it.
    b.fill(15, 0, 5, 19, 0, 5, 'spruce_fence')
    b.fill(15, 0, 14, 19, 0, 14, 'spruce_fence')
    b.fill(19, 0, 6, 19, 0, 13, 'spruce_fence')
    b.set(19, 0, 9, 'spruce_fence_gate', facing=EAST, open=False)
    b.set(16, 0, 12, 'hay_block', axis='x')
    b.set(17, 0, 13, 'hay_block', axis='y')
    b.set(16, 0, 7, 'water_cauldron', level=3)
    return b


def mill():
    b = Building(17, 19, 12)
    cx, cz = 8, 7
    b.disk(cx, cz, 4, 0, 'cobblestone')
    b.tube(cx, cz, 4, 1, 4, 'cobblestone')
    b.mix(0, 0, 0, 16, 4, 11, 'cobblestone', [(25, 'andesite'), (15, 'mossy_cobblestone')])
    b.disk(cx, cz, 4, 5, 'spruce_planks')
    b.tube(cx, cz, 4, 5, 5, 'stripped_spruce_log', axis='y')
    b.tube(cx, cz, 3, 6, 11, 'white_terracotta')
    b.disk(cx, cz, 3, 11, 'spruce_planks')
    b.disk(cx, cz, 4, 12, 'dark_oak_planks')
    b.disk(cx, cz, 3, 13, 'dark_oak_planks')
    b.disk(cx, cz, 2, 14, 'dark_oak_planks')
    b.disk(cx, cz, 1, 15, 'dark_oak_planks')
    b.disk(cx, cz, 2, 13, 'spruce_planks')
    b.set(cx, 16, cz, 'dark_oak_fence')
    # The sails turn in front of it: four arms with cloth on one side.
    hub = 10
    b.fill(cx, hub, 2, cx, hub, 4, 'stripped_spruce_log', axis='z')
    b.set(cx, hub, 1, 'dark_oak_log', axis='z')
    for i in range(1, 8):
        for x, y, sx, sy in ((cx + i, hub, 0, 1), (cx - i, hub, 0, -1), (cx, hub + i, -1, 0), (cx, hub - i, 1, 0)):
            b.set(x, y, 1, 'spruce_fence')
            if i > 1:
                for d in (1, 2):
                    b.set(x + sx * d, y + sy * d, 1, 'white_wool' if d == 1 else 'spruce_trapdoor',
                          **({} if d == 1 else dict(facing=NORTH, half='bottom', open=True)))
    # Behind the sails, to the side, the way in.
    b.door(cx + 4, 1, cz, WEST, 'spruce')
    b.set(cx + 5, 0, cz, 'cobblestone_stairs', facing=WEST)
    for x, z, out in ((cx - 4, cz, WEST), (cx, cz + 4, SOUTH)):
        b.set(x, 2, z, 'glass_pane')
        b.set(x, 3, z, 'glass_pane')
    for x, z in ((cx - 3, cz), (cx + 3, cz), (cx, cz + 3)):
        b.set(x, 8, z, 'glass_pane')
        b.set(x, 9, z, 'glass_pane')
    # The stones, and flour in barrels.
    b.disk(cx, cz, 1, 1, 'smooth_stone')
    b.set(cx, 2, cz, 'smooth_stone_slab', type='bottom')
    b.fill(cx, 3, cz, cx, 10, cz, 'stripped_spruce_log', axis='y')
    b.set(cx, hub, cz - 2, 'stripped_spruce_log', axis='z')
    b.set(cx, hub, cz - 1, 'stripped_spruce_log', axis='z')
    b.set(cx - 2, 1, cz + 2, 'barrel', facing='up')
    b.set(cx - 1, 1, cz + 3, 'barrel', facing='up')
    b.set(cx - 2, 1, cz - 2, 'hay_block', axis='y')
    b.set(cx - 3, 1, cz - 1, 'hay_block', axis='x')
    b.set(cx + 1, 1, cz + 3, 'barrel', facing='up')
    b.ladder(cx + 2, cz + 1, 1, 5, WEST)
    b.fill(cx + 3, 1, cz + 1, cx + 3, 4, cz + 1, 'stripped_spruce_log', axis='y')
    b.set(cx - 2, 6, cz + 1, 'hay_block', axis='y')
    b.set(cx - 1, 6, cz + 2, 'barrel', facing='up')
    b.torch(cx, 4, cz + 1, SOUTH)
    b.torch(cx, 8, cz + 1, SOUTH)
    return b


def glassworks():
    b = Building(17, 20, 19)
    body(b, 2, 3, 13, 14, 1, 5, 'bricks', 'spruce_log', 'stone_bricks', 'polished_andesite')
    b.ring(2, 3, 13, 14, 1, 1, 'stone_bricks')
    b.gable(2, 3, 13, 14, 6, 'z', 'deepslate_tile', 'bricks', 'spruce')
    # Panels of glass let the light in from above.
    for z in (6, 7, 10, 11):
        for x, y in ((4, 8), (5, 9), (11, 8), (10, 9)):
            b.set(x, y, z, 'light_blue_stained_glass')
    # A front of colored glass.
    b.double_door(7, 1, 3, SOUTH, 'spruce')
    b.fill(7, 0, 2, 8, 0, 2, 'stone_brick_stairs', facing=SOUTH)
    for x, color in zip((3, 4, 5, 10, 11, 12), ('red', 'orange', 'yellow', 'lime', 'light_blue', 'purple')):
        b.fill(x, 2, 3, x, 4, 3, color + '_stained_glass')
    for x, y, color in ((7, 8, 'yellow'), (8, 8, 'yellow'), (6, 8, 'orange'), (9, 8, 'orange'), (7, 9, 'light_blue'),
                        (8, 9, 'light_blue'), (7, 7, 'red'), (8, 7, 'red')):
        b.set(x, y, 3, color + '_stained_glass_pane')
    for z in (5, 8, 11):
        b.window(2, 2, z, WEST, 2, 2)
        b.window(13, 2, z, EAST, 2, 2)
    # The furnace: a brick block at the back with a tall stack.
    b.fill(5, 1, 12, 10, 3, 13, 'bricks')
    b.fill(5, 4, 12, 10, 4, 12, 'brick_stairs', facing=SOUTH)
    b.fill(5, 4, 13, 10, 4, 13, 'bricks')
    for x in (6, 9):
        b.set(x, 1, 12, 'blast_furnace', facing=NORTH, lit=True)
        b.set(x, 2, 12, 'furnace', facing=NORTH, lit=True)
    b.fill(7, 1, 12, 8, 1, 12, 'campfire', facing=NORTH, lit=True)
    b.fill(7, 2, 12, 8, 2, 12, None)
    b.fill(6, 0, 15, 9, 5, 17, 'bricks')
    b.fill(6, 6, 17, 9, 6, 17, 'brick_stairs', facing=NORTH)
    b.fill(6, 6, 15, 6, 6, 16, 'brick_stairs', facing=EAST)
    b.fill(9, 6, 15, 9, 6, 16, 'brick_stairs', facing=WEST)
    b.fill(7, 6, 15, 8, 17, 16, 'bricks')
    b.ring(7, 15, 8, 16, 13, 13, 'polished_andesite')
    for x in (7, 8):
        for z in (15, 16):
            b.set(x, 18, z, 'campfire', facing=NORTH, lit=True, signal_fire=False)
            b.set(x, 17, z, 'polished_andesite')
    # Sand comes in on the left, glass is stacked on the right.
    for x, z, h in ((3, 5, 1), (3, 6, 2), (3, 7, 1), (4, 6, 1)):
        b.fill(x, 1, z, x, h, z, 'smooth_sandstone')
    b.set(3, 1, 9, 'barrel', facing='up')
    b.set(3, 1, 10, 'barrel', facing='up')
    b.set(3, 2, 10, 'barrel', facing=EAST)
    b.fill(12, 1, 5, 12, 1, 11, 'spruce_slab', type='top')
    b.fill(12, 3, 5, 12, 3, 11, 'spruce_slab', type='bottom')
    for z, color in zip(range(5, 12), ('red', 'orange', 'yellow', 'lime', 'cyan', 'blue', 'magenta')):
        b.set(12, 2, z, color + '_stained_glass')
    b.set(7, 1, 8, 'crafting_table')
    b.set(8, 1, 8, 'stonecutter', facing=NORTH)
    b.fill(3, 5, 8, 12, 5, 8, 'spruce_log', axis='x')
    b.lamp(5, 4, 8)
    b.lamp(10, 4, 8)
    return b


def archery_range():
    b = Building(23, 9, 27)
    # A shelter to shoot from.
    b.fill(1, 0, 1, 21, 0, 6, 'spruce_planks')
    b.fill(1, 0, 0, 21, 0, 0, 'spruce_stairs', facing=SOUTH)
    for x in (1, 6, 11, 16, 21):
        b.fill(x, 1, 6, x, 4, 6, 'stripped_spruce_log', axis='y')
        b.fill(x, 1, 1, x, 4, 1, 'stripped_spruce_log', axis='y')
    b.fill(1, 5, 1, 21, 5, 1, 'spruce_log', axis='x')
    b.fill(1, 5, 6, 21, 5, 6, 'spruce_log', axis='x')
    for x in (1, 21):
        b.fill(x, 1, 2, x, 3, 5, 'spruce_planks')
        b.fill(x, 4, 2, x, 5, 5, 'spruce_planks')
        b.set(x, 3, 3, 'spruce_fence')
        b.set(x, 3, 4, 'spruce_fence')
    b.gable(1, 1, 21, 6, 6, 'x', 'dark_oak', 'spruce_planks', 'spruce', end=1)
    for x0 in (2, 7, 12, 17):
        b.fill(x0, 1, 6, x0 + 3, 1, 6, 'spruce_fence')
        b.set(x0 + 1, 1, 6, 'spruce_fence_gate', facing=NORTH, open=False)
        # One lane each, further away from left to right.
        z = {2: 14, 7: 18, 12: 21, 17: 25}[x0]
        cx = x0 + 1
        color = {2: 'white', 7: 'yellow', 12: 'orange', 17: 'red'}[x0]
        b.fill(cx - 1, 0, z, cx + 2, 0, z, 'hay_block', axis='x')
        b.fill(cx - 1, 1, z, cx + 2, 3, z, 'hay_block', axis='y')
        b.fill(cx, 1, z - 1, cx + 1, 2, z - 1, 'target')
        b.fill(cx, 0, z - 1, cx + 1, 0, z - 1, 'spruce_slab', type='top')
        b.fill(cx - 1, 4, z, cx + 2, 4, z, color + '_wool')
        for zz in range(8, z - 1, 4):
            b.set(x0 - 1, 0, zz, 'spruce_fence')
            b.set(x0 - 1, 1, zz, color + '_carpet')
    for z in range(8, 26, 4):
        b.set(21, 0, z, 'spruce_fence')
        b.set(21, 1, z, 'red_carpet')
    b.fill(1, 0, 26, 21, 0, 26, 'spruce_fence')
    # Bows and arrows are kept inside.
    b.set(2, 1, 2, 'fletching_table')
    b.set(3, 1, 2, 'barrel', facing='up')
    b.set(4, 1, 2, 'barrel', facing='up')
    b.set(20, 1, 2, 'barrel', facing='up')
    b.set(19, 1, 2, 'crafting_table')
    b.set(18, 1, 2, 'spruce_stairs', facing=NORTH)
    b.set(17, 1, 2, 'spruce_stairs', facing=NORTH)
    for x in (6, 11, 16):
        b.fill(x, 5, 2, x, 5, 5, 'spruce_log', axis='z')
        b.lamp(x, 4, 4)
    return b


def building_site():
    """A house that is not finished: one side has its roof, the other only posts."""
    b = Building(21, 16, 15)
    b.fill(5, 0, 4, 14, 0, 12, 'stone_bricks')
    b.fill(6, 0, 5, 13, 0, 11, 'oak_planks')
    for x, z, h in ((5, 4, 4), (5, 12, 8), (14, 4, 2), (14, 12, 8), (10, 12, 8), (10, 4, 3)):
        b.fill(x, 1, z, x, h, z, 'stripped_oak_log', axis='y')
    b.fill(5, 1, 12, 14, 3, 12, 'bricks')
    b.fill(14, 1, 7, 14, 3, 12, 'bricks')
    b.fill(5, 1, 6, 5, 2, 12, 'bricks')
    b.fill(11, 1, 4, 13, 1, 4, 'bricks')
    b.fill(14, 1, 5, 14, 1, 6, 'bricks')
    for x in (5, 10, 14):
        b.fill(x, 1, 12, x, 8, 12, 'stripped_oak_log', axis='y')
    b.window(7, 2, 12, SOUTH, 2, 1)
    b.window(14, 2, 9, EAST, 2, 1)
    b.fill(5, 4, 12, 14, 4, 12, 'stripped_oak_log', axis='x')
    b.fill(5, 4, 5, 5, 4, 11, 'stripped_oak_log', axis='z')
    b.fill(14, 4, 7, 14, 4, 11, 'stripped_oak_log', axis='z')
    b.fill(6, 4, 9, 13, 4, 11, 'oak_planks')
    b.fill(5, 8, 12, 14, 8, 12, 'stripped_oak_log', axis='x')
    b.fill(11, 5, 12, 13, 7, 12, 'white_terracotta')
    b.fill(12, 5, 12, 13, 6, 12, 'white_terracotta')
    b.fill(14, 5, 10, 14, 6, 11, 'white_terracotta')
    b.fill(14, 1, 8, 14, 7, 8, 'stripped_oak_log', axis='y')
    b.fill(14, 8, 8, 14, 8, 11, 'stripped_oak_log', axis='z')
    b.fill(10, 9, 11, 14, 9, 11, 'spruce_stairs', facing=NORTH)
    b.fill(12, 10, 10, 14, 10, 10, 'spruce_stairs', facing=NORTH)
    b.set(14, 9, 10, 'white_terracotta')
    # Scaffolding in front.
    for x in (6, 9, 12):
        for z in (1, 3):
            b.fill(x, 0, z, x, 6 if x < 12 else 3, z, 'oak_fence')
    b.fill(5, 3, 1, 13, 3, 3, 'oak_slab', type='top')
    b.fill(5, 7, 1, 10, 7, 3, 'oak_slab', type='bottom')
    b.fill(8, 0, 2, 8, 2, 2, 'ladder', facing=WEST)
    b.fill(9, 0, 2, 9, 2, 2, 'oak_planks')
    b.set(8, 3, 2, None)
    b.fill(9, 4, 2, 9, 6, 2, 'oak_planks')
    b.fill(8, 4, 2, 8, 6, 2, 'ladder', facing=WEST)
    b.set(8, 7, 2, None)
    b.set(12, 4, 2, 'bricks')
    b.set(13, 4, 2, 'brick_slab', type='bottom')
    b.set(6, 8, 2, 'white_terracotta')
    b.set(10, 4, 1, 'lantern', hanging=False)
    # A crane with a load of planks.
    b.fill(17, 0, 8, 19, 0, 10, 'cobblestone')
    b.fill(18, 1, 9, 18, 13, 9, 'spruce_log', axis='y')
    b.fill(11, 14, 9, 20, 14, 9, 'stripped_spruce_log', axis='x')
    b.set(17, 13, 9, 'spruce_stairs', facing=EAST, half='top')
    b.set(19, 13, 9, 'spruce_stairs', facing=WEST, half='top')
    b.set(20, 13, 9, 'cobblestone')
    b.set(20, 12, 9, 'cobblestone')
    b.fill(11, 12, 9, 11, 13, 9, 'iron_bars')
    b.set(11, 11, 9, 'spruce_planks')
    b.fill(12, 11, 9, 12, 11, 9, 'spruce_planks')
    b.set(10, 11, 9, 'spruce_planks')
    b.ladder(18, 8, 1, 12, NORTH)
    # What is still to be built in.
    b.fill(1, 0, 5, 3, 0, 5, 'oak_log', axis='x')
    b.fill(1, 0, 6, 3, 0, 6, 'oak_log', axis='x')
    b.fill(1, 1, 6, 3, 1, 6, 'oak_log', axis='x')
    b.fill(1, 0, 9, 2, 1, 10, 'bricks')
    b.set(1, 1, 9, None)
    b.set(3, 0, 10, 'brick_slab', type='bottom')
    b.fill(1, 0, 12, 3, 0, 13, 'oak_planks')
    b.set(2, 1, 13, 'oak_slab', type='bottom')
    b.fill(16, 0, 3, 17, 0, 3, 'barrel', facing='up')
    b.set(16, 0, 4, 'crafting_table')
    b.set(18, 0, 4, 'stonecutter', facing=NORTH)
    b.set(19, 0, 12, 'white_terracotta')
    b.set(19, 0, 13, 'white_terracotta')
    b.set(18, 0, 13, 'white_terracotta')
    b.set(18, 1, 13, 'white_terracotta')
    return b


def chapel():
    b = Building(13, 21, 19)
    body(b, 2, 4, 10, 17, 1, 5, 'smooth_sandstone', None, 'sandstone', 'birch_planks')
    for x in (2, 10):
        for z in (4, 8, 13, 17):
            b.fill(x, 1, z, x, 5, z, 'cut_sandstone')
            b.fill(x + (-1 if x == 2 else 1), 0, z, x + (-1 if x == 2 else 1), 2, z, 'cut_sandstone')
            b.set(x + (-1 if x == 2 else 1), 3, z, 'sandstone_stairs', facing=EAST if x == 2 else WEST)
    b.gable(2, 4, 10, 17, 6, 'z', 'dark_oak', 'smooth_sandstone', 'spruce', eave=0)
    b.fill(3, 5, 4, 9, 5, 4, 'cut_sandstone')
    # A little bell tower rides on the front gable.
    b.fill(4, 6, 4, 8, 10, 6, 'smooth_sandstone')
    b.fill(5, 6, 5, 7, 9, 5, 'smooth_sandstone')
    b.fill(4, 11, 4, 8, 11, 6, 'cut_sandstone')
    for x in (4, 8):
        for z in (4, 6):
            b.fill(x, 12, z, x, 14, z, 'sandstone_wall')
    b.fill(4, 15, 4, 8, 15, 6, 'dark_oak_planks')
    b.set(6, 14, 5, 'bell', attachment='ceiling', facing=NORTH, powered=False)
    b.hip(4, 4, 8, 6, 16, 'dark_oak', eave=1)
    b.set(6, 18, 5, 'dark_oak_fence')
    b.set(6, 19, 5, 'lantern', hanging=False)
    for x, y in ((6, 7), (6, 8), (6, 9)):
        b.set(x, y, 4, 'light_blue_stained_glass_pane')
    b.set(6, 7, 5, None)
    b.double_door(6, 1, 4, SOUTH, 'birch')
    b.fill(5, 1, 4, 5, 3, 4, 'cut_sandstone')
    b.fill(8, 1, 4, 8, 3, 4, 'cut_sandstone')
    b.fill(5, 0, 3, 8, 0, 3, 'sandstone_stairs', facing=SOUTH)
    b.fill(5, 3, 4, 8, 3, 4, 'chiseled_sandstone')
    for z in (6, 10, 15):
        for x, out in ((2, WEST), (10, EAST)):
            b.window(x, 2, z, out, 1 if z != 10 else 2, 3, 'light_blue_stained_glass_pane')
    b.window(5, 3, 17, SOUTH, 3, 3, 'light_blue_stained_glass_pane')
    b.set(6, 6, 17, 'yellow_stained_glass_pane')
    # Benches, an aisle and an altar.
    for z in (7, 9, 11, 13):
        for x in (3, 4, 8, 9):
            b.set(x, 1, z, 'birch_stairs', facing=NORTH)
    b.fill(6, 1, 5, 6, 1, 14, 'light_blue_carpet')
    b.fill(3, 1, 15, 9, 1, 16, 'smooth_sandstone')
    b.fill(5, 1, 14, 7, 1, 14, 'sandstone_stairs', facing=SOUTH)
    b.fill(5, 2, 16, 7, 2, 16, 'chiseled_sandstone')
    b.set(5, 3, 16, 'white_candle', candles=3, lit=True)
    b.set(7, 3, 16, 'white_candle', candles=3, lit=True)
    b.set(6, 3, 16, 'potted_white_tulip')
    for z in (8, 13):
        b.fill(3, 6, z, 9, 6, z, 'dark_oak_log', axis='x')
        b.lamp(6, 5, z)
    return b


def church():
    b = Building(19, 27, 31)
    # The nave, with buttresses between the windows.
    body(b, 4, 6, 14, 28, 1, 8, 'stone_bricks', None, 'stone_bricks', 'polished_diorite')
    for z in (11, 15, 19, 23, 28):
        for x, out, toward in ((4, 3, EAST), (14, 15, WEST)):
            b.fill(x, 1, z, x, 8, z, 'polished_andesite')
            b.fill(out, 0, z, out, 5, z, 'stone_bricks')
            b.set(out, 6, z, 'stone_brick_stairs', facing=toward)
            far = 2 if out == 3 else 16
            b.fill(far, 0, z, far, 2, z, 'stone_bricks')
            b.set(far, 3, z, 'stone_brick_stairs', facing=toward)
    b.ring(4, 6, 14, 28, 8, 8, 'polished_andesite')
    b.gable(4, 6, 14, 28, 9, 'z', 'deepslate_tile', 'stone_bricks', 'polished_blackstone', eave=1)
    colors = ('red', 'blue', 'green', 'purple')
    for i, z in enumerate((12, 16, 20, 24)):
        for x in (4, 14):
            for dz in range(3):
                for y in range(2, 7):
                    if y < 6 or dz == 1:
                        b.set(x, y, z + dz, ('yellow' if dz == 1 and y == 4 else colors[(i + (y > 3)) % 4])
                              + '_stained_glass_pane')
    # The tower stands over the door.
    b.fill(6, 0, 1, 12, 17, 7, 'stone_bricks')
    b.fill(7, 1, 2, 11, 17, 7, None)
    b.mix(0, 0, 0, 18, 17, 30, 'stone_bricks', [(12, 'cracked_stone_bricks'), (12, 'andesite')])
    b.fill(7, 0, 2, 11, 0, 7, 'polished_diorite')
    for x in (6, 12):
        for z in (1, 7):
            b.fill(x, 0 if z == 1 else 9, z, x, 17, z, 'polished_andesite')
    for y in (8, 12, 17):
        b.ring(6, 1, 12, 7, y, y, 'polished_andesite')
        b.fill(7, y, 2, 11, y, 6, 'spruce_planks')
    b.fill(7, 1, 7, 11, 7, 7, None)
    b.fill(7, 6, 7, 11, 7, 7, 'stone_bricks')
    b.ladder(7, 2, 9, 12, SOUTH)
    b.ladder(11, 2, 1, 8, SOUTH)
    b.fill(8, 1, 1, 10, 5, 1, 'polished_andesite')
    b.double_door(8 + 1, 1, 1, SOUTH, 'dark_oak')
    b.fill(8, 1, 1, 8, 4, 1, 'polished_andesite')
    b.fill(11, 1, 1, 11, 4, 1, 'polished_andesite')
    b.fill(9, 3, 1, 10, 4, 1, 'yellow_stained_glass_pane')
    b.fill(8, 0, 0, 11, 0, 0, 'stone_brick_stairs', facing=SOUTH)
    for dx, dy, color in ((0, 0, 'yellow'), (1, 0, 'red'), (-1, 0, 'red'), (0, 1, 'red'), (0, -1, 'red'),
                          (1, 1, 'blue'), (-1, 1, 'blue'), (1, -1, 'blue'), (-1, -1, 'blue')):
        b.set(9 + dx, 10 + dy, 1, color + '_stained_glass_pane')
    for x0, z0, x1, z1 in ((8, 1, 10, 1), (8, 7, 10, 7), (6, 3, 6, 5), (12, 3, 12, 5)):
        b.fill(x0, 13, z0, x1, 15, z1, None)
        b.fill(x0, 13, z0, x1, 13, z1, 'stone_brick_wall')
    b.set(9, 16, 4, 'bell', attachment='ceiling', facing=NORTH, powered=False)
    b.hip(6, 1, 12, 7, 18, 'deepslate_tile', eave=1, steep=1)
    b.set(9, 26, 4, 'dark_oak_fence')
    # Inside: benches left and right, a red carpet, the altar on three steps.
    b.fill(9, 1, 2, 9, 1, 23, 'red_carpet')
    for z in range(10, 22, 2):
        for x in (6, 7, 11, 12):
            b.set(x, 1, z, 'dark_oak_stairs', facing=NORTH)
    b.fill(5, 1, 25, 13, 1, 27, 'polished_andesite')
    b.fill(6, 1, 24, 12, 1, 24, 'polished_andesite_stairs', facing=SOUTH)
    b.fill(8, 2, 27, 10, 2, 27, 'polished_diorite')
    b.set(8, 3, 27, 'white_candle', candles=4, lit=True)
    b.set(10, 3, 27, 'white_candle', candles=4, lit=True)
    b.set(12, 2, 26, 'lectern', facing=NORTH)
    b.window(8, 4, 28, SOUTH, 3, 4, 'blue_stained_glass_pane')
    b.fill(9, 4, 28, 9, 7, 28, 'yellow_stained_glass_pane')
    b.set(9, 11, 28, 'yellow_stained_glass_pane')
    for z in (11, 15, 19, 23):
        b.fill(5, 8, z, 13, 8, z, 'dark_oak_log', axis='x')
        b.fill(9, 6, z, 9, 7, z, 'dark_oak_fence')
        b.lamp(9, 5, z)
    return b


def lighthouse():
    b = Building(19, 37, 17)
    cx, cz = 11, 9
    b.disk(cx, cz, 6, 0, 'cobblestone')
    b.disk(cx, cz, 5, 1, 'stone_bricks')
    radius = lambda y: 5 if y < 9 else 4 if y < 21 else 3
    for y in range(1, 30):
        r = radius(y)
        color = 'stone_bricks' if y < 4 else ('red' if (y - 4) // 5 % 2 == 0 else 'white') + '_concrete'
        b.tube(cx, cz, r, y, y, color)
    for y in (9, 21):
        b.disk(cx, cz, radius(y - 1), y - 1, 'spruce_planks')
        b.disk(cx, cz, radius(y - 1), y - 1, 'stone_bricks', True)
    b.disk(cx, cz, 4, 1, 'spruce_planks')
    b.disk(cx, cz, 3, 15, 'spruce_planks')
    # The lamp room, with a walk around it.
    b.disk(cx, cz, 5, 30, 'polished_andesite')
    b.disk(cx, cz, 5, 31, 'spruce_fence', True)
    b.tube(cx, cz, 3, 31, 33, 'glass')
    b.fill(cx, 31, cz, cx, 31, cz, 'polished_andesite')
    b.fill(cx, 32, cz, cx, 33, cz, 'ochre_froglight', axis='y')
    b.disk(cx, cz, 4, 34, 'red_concrete')
    b.disk(cx, cz, 2, 35, 'red_concrete')
    b.set(cx, 36, cz, 'red_concrete')
    b.door(cx, 31, cz + 3, NORTH, 'spruce')
    # Up along the west wall.
    for y in range(2, 31):
        x = cx - radius(y) + 1
        if radius(y) != radius(min(y + 1, 29)):
            pass
        b.set(cx - 2, y, cz, 'ladder', facing=EAST)
        b.set(cx - 3, y, cz, 'spruce_log' if y < 30 else 'polished_andesite', **({'axis': 'y'} if y < 30 else {}))
    for y in (6, 13, 25):
        r = radius(y)
        for dx, dz in STEP.values():
            if dx >= 0 and not (y == 6 and dz == -1):
                b.set(cx + dx * r, y, cz + dz * r, 'glass_pane')
                b.set(cx + dx * r, y + 1, cz + dz * r, 'glass_pane')
    b.door(cx, 2, cz - 5, SOUTH, 'spruce')
    b.set(cx, 1, cz - 6, 'cobblestone_stairs', facing=SOUTH)
    b.set(cx, 0, cz - 7, 'cobblestone_stairs', facing=SOUTH)
    b.set(cx, 1, cz - 5, 'stone_bricks')
    b.torch(cx + 1, 3, cz - 6, NORTH) if (cx + 1, 3, cz - 5) in b.cells else None
    b.set(cx + 2, 2, cz + 3, 'barrel', facing='up')
    b.set(cx + 3, 2, cz + 2, 'barrel', facing='up')
    b.set(cx + 3, 2, cz - 2, 'crafting_table')
    b.bed(cx + 1, 9, cz + 1, EAST, 'light_blue')
    b.set(cx + 1, 9, cz - 2, 'bookshelf')
    b.set(cx + 2, 9, cz - 2, 'barrel', facing='up')
    b.lamp(cx, 7, cz)
    b.lamp(cx, 14, cz)
    b.lamp(cx, 19, cz)
    b.lamp(cx, 29, cz)
    # The keeper's shed leans on the tower.
    body(b, 1, 6, 6, 12, 1, 3, 'cobblestone', 'spruce_log', 'cobblestone', 'spruce_planks')
    for x in range(0, 7):
        y = 4 + x // 2 - (x == 0)
        for z in range(5, 14):
            if (x, y, z) not in b.cells or b.name(x, y, z) == 'spruce_log':
                b.set(x, y, z, 'red_nether_brick_slab', type='bottom' if x % 2 else 'top') if x else \
                    b.set(x, y, z, 'red_nether_brick_slab', type='top')
        for z in (6, 12):
            if x > 1:
                b.fill(x, 4, z, x, max(4, y - 1), z, 'cobblestone') if y - 1 >= 4 else None
    b.door(3, 1, 6, SOUTH, 'spruce')
    b.set(3, 0, 5, 'cobblestone_stairs', facing=SOUTH)
    b.window(1, 2, 8, WEST, 3, 1)
    b.window(3, 2, 12, SOUTH, 2, 1)
    b.bed(2, 1, 10, SOUTH, 'white')
    b.set(5, 1, 11, 'furnace', facing=NORTH, lit=True)
    b.set(4, 1, 11, 'barrel', facing='up')
    return b


def observatory():
    b = Building(15, 18, 21)
    cx, cz = 7, 13
    b.disk(cx, cz, 7, 0, 'polished_deepslate')
    b.disk(cx, cz, 6, 0, 'spruce_planks')
    b.tube(cx, cz, 6, 1, 7, 'deepslate_bricks')
    b.tube(cx, cz, 6, 1, 1, 'polished_deepslate')
    b.tube(cx, cz, 6, 7, 7, 'polished_deepslate')
    b.disk(cx, cz, 5, 5, 'spruce_planks')
    b.disk(cx, cz, 2, 5, None)
    b.tube(cx, cz, 3, 6, 6, 'spruce_fence')
    # The dome of old copper is open towards the sky in front.
    dome = 'waxed_oxidized_cut_copper'
    r = 6.3
    for y in range(8, 16):
        for x, z in circle(cx, cz, 6):
            d = (x - cx) ** 2 + (z - cz) ** 2 + (y - 8) ** 2 * 1.0
            if (r - 1.25) ** 2 < d <= r ** 2 + 0.6:
                if not (abs(x - cx) <= 1 and z < cz and y > 8):
                    b.set(x, y, z, dome)
    # The telescope.
    for i, (y, z) in enumerate(((7, 14), (8, 13), (9, 12), (10, 11), (11, 10), (12, 9), (13, 8), (14, 7))):
        b.fill(cx, y, z, cx, y, z, 'polished_blackstone' if i < 6 else 'waxed_copper_block')
        b.set(cx, y - 1, z, 'polished_blackstone_stairs', facing=SOUTH, half='top')
    b.set(cx, 14, 6, 'light_blue_stained_glass')
    b.fill(cx, 1, 12, cx, 8, 12, 'dark_oak_log', axis='y')
    b.fill(cx - 1, 6, 13, cx + 1, 6, 13, None)
    b.set(cx, 5, 13, 'spruce_planks')
    b.set(cx, 5, 14, 'spruce_planks')
    b.set(cx, 5, 15, 'spruce_planks')
    b.set(cx, 6, 14, 'polished_blackstone')
    b.set(cx, 6, 16, None)
    b.set(cx, 6, 15, 'spruce_stairs', facing=SOUTH)
    # The way in: a short hall with steps.
    body(b, 4, 3, 10, 7, 1, 4, 'deepslate_bricks', None, 'polished_deepslate', 'spruce_planks')
    b.fill(5, 1, 7, 9, 4, 8, None)
    b.fill(4, 1, 7, 4, 4, 8, 'deepslate_bricks')
    b.fill(10, 1, 7, 10, 4, 8, 'deepslate_bricks')
    b.fill(5, 5, 7, 9, 5, 7, 'deepslate_bricks')
    b.fill(5, 0, 7, 9, 0, 8, 'spruce_planks')
    roof = Building(15, 18, 21)
    roof.gable(4, 3, 10, 7, 5, 'z', 'dark_prismarine', 'deepslate_bricks', 'dark_prismarine', end=1, thick=False)
    for (x, y, z), cell in roof.cells.items():
        if (x, y, z) not in b.cells and z < 9 and (x, z) not in circle(cx, cz, 5) and (z < 7 or cell[0] != 'deepslate_bricks'):
            b.cells[x, y, z] = cell
    for x in (4, 10):
        b.fill(x, 1, 3, x, 4, 3, 'polished_deepslate')
    b.double_door(7, 1, 3, SOUTH, 'dark_oak')
    b.fill(6, 1, 3, 6, 3, 3, 'polished_deepslate')
    b.fill(9, 1, 3, 9, 3, 3, 'polished_deepslate')
    b.fill(7, 3, 3, 8, 3, 3, 'polished_deepslate')
    b.fill(6, 0, 2, 9, 0, 2, 'polished_deepslate_stairs', facing=SOUTH)
    b.window(4, 2, 5, WEST, 1, 2, 'light_blue_stained_glass_pane')
    b.window(10, 2, 5, EAST, 1, 2, 'light_blue_stained_glass_pane')
    b.set(7, 6, 3, 'light_blue_stained_glass_pane')
    for x, z in ((1, 13), (13, 13)):
        for y in (2, 3):
            b.set(x, y, z, 'light_blue_stained_glass_pane')
    # Charts, books and a table below; the gallery above.
    b.ladder(cx, 18, 1, 5, NORTH)
    b.fill(3, 1, 16, 3, 3, 16, 'bookshelf')
    b.fill(11, 1, 16, 11, 3, 16, 'bookshelf')
    b.fill(4, 1, 17, 5, 3, 17, 'bookshelf')
    b.fill(9, 1, 17, 10, 3, 17, 'bookshelf')
    b.set(3, 1, 11, 'cartography_table')
    b.set(11, 1, 11, 'lectern', facing=WEST)
    b.set(11, 1, 12, 'barrel', facing='up')
    b.fill(4, 1, 14, 4, 1, 14, 'dark_oak_fence')
    b.set(4, 2, 14, 'dark_oak_pressure_plate')
    b.set(5, 1, 14, 'dark_oak_stairs', facing=EAST)
    b.lamp(3, 4, 13)
    b.lamp(11, 4, 13)
    b.lamp(7, 4, 16)
    b.fill(6, 5, 5, 8, 5, 5, 'spruce_log', axis='x')
    b.lamp(7, 4, 5)
    return b


def tower():
    """A lonely tower of a wizard."""
    b = Building(15, 31, 15)
    cx, cz = 7, 7
    b.disk(cx, cz, 6, 0, 'cobbled_deepslate')
    b.disk(cx, cz, 4, 1, 'dark_oak_planks')
    b.tube(cx, cz, 5, 1, 4, 'cobbled_deepslate')
    b.tube(cx, cz, 4, 5, 18, 'stone_bricks')
    b.mix(0, 0, 0, 14, 18, 14, 'stone_bricks', [(20, 'mossy_stone_bricks'), (15, 'cracked_stone_bricks'),
                                              (15, 'andesite')])
    b.disk(cx, cz, 5, 5, 'polished_deepslate', True)
    for y in (7, 13):
        b.disk(cx, cz, 3, y, 'dark_oak_planks')
    # The room at the top is wider than the tower.
    b.disk(cx, cz, 5, 18, 'polished_deepslate')
    b.disk(cx, cz, 4, 18, 'dark_oak_planks')
    b.tube(cx, cz, 5, 19, 22, 'purple_terracotta')
    for x, z in ((cx - 4, cz - 3), (cx + 4, cz - 3), (cx - 4, cz + 3), (cx + 4, cz + 3), (cx - 3, cz - 4),
                 (cx + 3, cz - 4), (cx - 3, cz + 4), (cx + 3, cz + 4)):
        if (x, 19, z) in b.cells:
            b.fill(x, 19, z, x, 22, z, 'dark_oak_log', axis='y')
    for dx, dz in STEP.values():
        side = (abs(dz), abs(dx))
        for s in (-1, 0, 1):
            for y in (20, 21):
                b.set(cx + dx * 5 + side[0] * s, y, cz + dz * 5 + side[1] * s, 'magenta_stained_glass_pane')
        b.set(cx + dx * 5, 17, cz + dz * 5, 'dark_oak_stairs',
              facing={(0, -1): SOUTH, (0, 1): NORTH, (1, 0): WEST, (-1, 0): EAST}[dx, dz], half='top')
    for y, r in ((23, 6), (24, 5), (25, 4), (26, 3), (27, 2), (28, 1), (29, 0), (30, 0)):
        if y < 29:
            b.disk(cx, cz, r, y, 'warped_planks', y < 26)
        else:
            b.set(cx, y, cz, 'warped_fence' if y == 30 else 'warped_planks')
    b.disk(cx, cz, 5, 23, 'dark_oak_planks')
    b.disk(cx, cz, 6, 23, 'warped_planks', True)
    # Ladder at the back, windows that climb around the tower.
    b.fill(cx, 1, cz + 4, cx, 4, cz + 4, 'cobbled_deepslate')
    b.ladder(cx, cz + 3, 2, 18, NORTH)
    b.fill(cx, 5, cz + 4, cx, 17, cz + 4, 'stone_bricks')
    b.set(cx, 1, cz + 3, 'dark_oak_planks')
    for x, y, z in ((cx - 4, 9, cz), (cx + 4, 11, cz), (cx, 15, cz - 4), (cx - 4, 15, cz), (cx, 9, cz - 4)):
        b.set(x, y, z, 'purple_stained_glass_pane')
        b.set(x, y + 1, z, 'purple_stained_glass_pane')
    b.fill(cx - 1, 1, cz - 5, cx + 1, 4, cz - 5, 'polished_deepslate')
    b.door(cx, 2, cz - 5, SOUTH, 'dark_oak')
    b.set(cx, 1, cz - 6, 'cobbled_deepslate_stairs', facing=SOUTH)
    b.set(cx, 0, cz - 7, 'cobbled_deepslate_stairs', facing=SOUTH)
    # A kitchen, a bed, a study.
    b.set(cx - 3, 2, cz - 1, 'furnace', facing=EAST, lit=True)
    b.set(cx - 3, 2, cz, 'crafting_table')
    b.set(cx - 3, 2, cz + 1, 'water_cauldron', level=3)
    b.set(cx + 3, 2, cz + 1, 'barrel', facing='up')
    b.set(cx + 3, 2, cz, 'barrel', facing='up')
    b.bed(cx + 1, 8, cz - 1, EAST, 'purple')
    b.set(cx - 2, 8, cz - 1, 'bookshelf')
    b.set(cx - 2, 8, cz, 'bookshelf')
    b.set(cx - 2, 14, cz + 1, 'barrel', facing='up')
    b.set(cx + 2, 14, cz + 1, 'barrel', facing='up')
    b.set(cx - 2, 14, cz - 1, 'potted_warped_fungus')
    b.set(cx, 19, cz - 1, 'enchanting_table')
    for x, z in ((cx - 3, cz - 2), (cx - 3, cz + 2), (cx + 3, cz - 2), (cx + 3, cz + 2)):
        b.fill(x, 19, z, x, 21, z, 'bookshelf')
    b.set(cx - 4, 19, cz, 'brewing_stand', has_bottle_0=True, has_bottle_1=True, has_bottle_2=False)
    b.set(cx + 4, 19, cz, 'lectern', facing=WEST)
    for y in (6, 12, 17, 22):
        b.lamp(cx, y, cz)
    return b


def guard_tower():
    b = Building(13, 27, 13)
    # Stone below, a wooden platform that stands out above.
    b.fill(2, 0, 2, 10, 0, 10, 'cobblestone')
    b.ring(2, 2, 10, 10, 0, 1, 'cobblestone')
    b.ring(3, 3, 9, 9, 1, 13, 'cobblestone')
    b.ring(2, 2, 10, 10, 1, 1, 'cobblestone_stairs', facing=NORTH)
    for z, facing in ((2, SOUTH), (10, NORTH)):
        b.fill(2, 1, z, 10, 1, z, 'cobblestone_stairs', facing=facing)
    for x, facing in ((2, EAST), (10, WEST)):
        b.fill(x, 1, 3, x, 1, 9, 'cobblestone_stairs', facing=facing)
    b.mix(0, 0, 0, 12, 13, 12, 'cobblestone', [(25, 'stone_bricks'), (15, 'mossy_cobblestone'), (10, 'andesite')])
    b.frame(3, 3, 9, 9, 1, 13, 'spruce_log', beams=False)
    b.fill(4, 1, 4, 8, 13, 8, None)
    b.fill(4, 0, 4, 8, 0, 8, 'spruce_planks')
    b.fill(4, 7, 4, 8, 7, 8, 'spruce_planks')
    for x0, z0, x1, z1, f in ((2, 2, 10, 2, SOUTH), (2, 10, 10, 10, NORTH), (2, 3, 2, 9, EAST), (10, 3, 10, 9, WEST)):
        b.fill(x0, 13, z0, x1, 13, z1, 'spruce_stairs', facing=f, half='top')
    b.fill(1, 14, 1, 11, 14, 11, 'spruce_planks')
    b.ring(1, 1, 11, 11, 14, 14, 'stripped_spruce_log', axis='y')
    b.ring(1, 1, 11, 11, 15, 15, 'spruce_planks')
    for x in (1, 6, 11):
        for z in (1, 6, 11):
            if (x, z) != (6, 6):
                b.fill(x, 15, z, x, 18, z, 'spruce_log', axis='y')
    b.ring(1, 1, 11, 11, 19, 19, 'stripped_spruce_log', axis='y')
    b.fill(1, 19, 6, 11, 19, 6, 'spruce_log', axis='x')
    b.hip(1, 1, 11, 11, 20, 'dark_oak', eave=1, steep=0)
    for x0 in (2, 7):
        for z in (1, 11):
            b.set(x0, 16, z, 'spruce_fence')
            b.set(x0 + 3, 16, z, 'spruce_fence')
            b.set(z, 16, x0, 'spruce_fence')
            b.set(z, 16, x0 + 3, 'spruce_fence')
    # Door, ladder and loopholes.
    b.door(6, 1, 3, SOUTH, 'spruce')
    b.fill(5, 1, 2, 7, 1, 2, None)
    b.set(5, 1, 2, 'cobblestone_stairs', facing=SOUTH)
    b.set(7, 1, 2, 'cobblestone_stairs', facing=SOUTH)
    b.set(6, 0, 1, 'cobblestone_stairs', facing=SOUTH)
    b.ladder(8, 8, 1, 14, NORTH)
    for y in (4, 10):
        for x, z in ((6, 3), (6, 9), (3, 6), (9, 6)):
            b.fill(x, y, z, x, y + 1, z, 'iron_bars')
    # A guard room, two beds, and a fire bowl on top.
    b.set(4, 1, 8, 'barrel', facing='up')
    b.set(5, 1, 8, 'barrel', facing='up')
    b.set(4, 1, 4, 'crafting_table')
    b.table(5, 1, 6)
    b.set(4, 1, 6, 'spruce_stairs', facing=WEST)
    b.set(6, 1, 6, 'spruce_stairs', facing=EAST)
    b.lamp(6, 6, 5)
    b.bed(4, 8, 5, NORTH, 'gray')
    b.bed(5, 8, 5, NORTH, 'gray')
    b.set(7, 8, 4, 'barrel', facing='up')
    b.lamp(6, 18, 6)
    b.set(2, 15, 10, 'barrel', facing='up')
    b.set(3, 15, 10, 'target')
    return b


WALK = 6  # wall, corner and gate have their walkway at the same height, and fit together


def battlement(b, x0, z0, x1, z1, y=WALK + 1):
    """A parapet with a tooth on every other block."""
    for i, (x, z) in enumerate([(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)]):
        b.set(x, y, z, 'stone_bricks')
        if i % 3 != 1:
            b.set(x, y + 1, z, 'stone_bricks')
        else:
            b.set(x, y + 1, z, 'stone_brick_slab', type='bottom')


def weather(b):
    w, h, l = b.size
    b.mix(0, 0, 0, w - 1, h - 1, l - 1, 'stone_bricks', [(12, 'mossy_stone_bricks'), (12, 'cracked_stone_bricks'),
                                                         (10, 'andesite'), (8, 'cobblestone')])


def wall():
    """15 long. Put the next one beside it, or a wall_corner or gate; the outside is in front."""
    b = Building(15, 9, 7)
    b.fill(0, 0, 1, 14, WALK, 5, 'stone_bricks')
    b.fill(0, 0, 0, 14, 0, 0, 'stone_brick_stairs', facing=SOUTH)
    b.fill(0, 0, 6, 14, 0, 6, 'stone_brick_stairs', facing=NORTH)
    b.fill(0, WALK, 2, 14, WALK, 4, 'smooth_stone')
    b.fill(0, WALK, 0, 14, WALK, 0, 'stone_brick_stairs', facing=SOUTH, half='top')
    battlement(b, 0, 0, 14, 0)
    b.fill(0, WALK + 1, 5, 14, WALK + 1, 5, 'stone_brick_wall')
    # Arches on the inside save stone.
    for x in (2, 7, 12):
        b.fill(x - 1, 1, 5, x + 1, 3, 5, None)
        b.set(x - 1, 4, 5, 'stone_brick_stairs', facing=WEST, half='top')
        b.set(x + 1, 4, 5, 'stone_brick_stairs', facing=EAST, half='top')
        b.set(x, 4, 5, None)
    for x in (4, 5, 9, 10):
        b.fill(x, 1, 6, x, 3, 6, None)
    b.torch(4, 3, 6, SOUTH)
    b.torch(10, 3, 6, SOUTH)
    for x in (0, 14):
        b.set(x, 3, 3, 'stone_bricks')
    weather(b)
    return b


def wall_corner():
    """A round of walls turns here: walls go on to the east (from z = 3) and to the south (from x = 3)."""
    b = Building(13, 12, 13)
    b.fill(1, 0, 1, 11, WALK, 11, 'stone_bricks')
    b.ring(0, 0, 12, 12, 0, 0, 'stone_bricks')
    for z, f in ((0, SOUTH), (12, NORTH)):
        b.fill(0, 0, z, 12, 0, z, 'stone_brick_stairs', facing=f)
    for x, f in ((0, EAST), (12, WEST)):
        b.fill(x, 0, 1, x, 0, 11, 'stone_brick_stairs', facing=f)
    top = 9
    b.fill(2, 1, 2, 10, WALK - 1, 10, None)
    b.ring(1, 1, 11, 11, 1, top, 'stone_bricks')
    b.fill(2, WALK, 2, 10, WALK, 10, 'smooth_stone')
    b.fill(2, top, 2, 10, top, 10, 'spruce_planks')
    b.ring(0, 0, 12, 12, top, top, 'stone_brick_stairs', facing=SOUTH, half='top')
    for z, f in ((0, SOUTH), (12, NORTH)):
        b.fill(0, top, z, 12, top, z, 'stone_brick_stairs', facing=f, half='top')
    for x, f in ((0, EAST), (12, WEST)):
        b.fill(x, top, 1, x, top, 11, 'stone_brick_stairs', facing=f, half='top')
    battlement(b, 0, 0, 12, 0, top + 1)
    battlement(b, 0, 12, 12, 12, top + 1)
    battlement(b, 0, 1, 0, 11, top + 1)
    battlement(b, 12, 1, 12, 11, top + 1)
    # The ways onto the walls, the door to the yard, the ladder.
    b.fill(11, WALK + 1, 5, 11, WALK + 2, 7, None)
    b.fill(5, WALK + 1, 11, 7, WALK + 2, 11, None)
    b.door(9, 1, 11, NORTH, 'spruce')
    b.set(9, 0, 12, 'stone_brick_stairs', facing=NORTH)
    b.ladder(2, 2, 1, top, SOUTH)
    b.fill(2, 0, 2, 10, 0, 10, 'spruce_planks')
    for p in (4, 8):
        b.fill(p, 3, 1, p, 4, 1, 'iron_bars')
        b.fill(1, 3, p, 1, 4, p, 'iron_bars')
        b.set(p, 8, 1, 'iron_bars')
        b.set(1, 8, p, 'iron_bars')
    b.set(10, 1, 2, 'barrel', facing='up')
    b.set(10, 1, 3, 'barrel', facing='up')
    b.set(10, 2, 2, 'barrel', facing=WEST)
    b.set(3, 1, 10, 'hay_block', axis='x')
    b.set(4, 1, 10, 'hay_block', axis='x')
    b.set(8, 1, 4, 'crafting_table')
    b.lamp(6, WALK - 1, 6)
    b.lamp(6, top - 1, 6)
    weather(b)
    return b


def gate():
    b = Building(29, 17, 13)
    for x0 in (1, 19):
        x1 = x0 + 8
        b.fill(x0, 0, 2, x1, 12, 10, 'stone_bricks')
        b.fill(x0 + 1, 1, 3, x1 - 1, 5, 9, None)
        b.fill(x0 + 1, 7, 3, x1 - 1, 11, 9, None)
        b.fill(x0 + 1, 0, 3, x1 - 1, 0, 9, 'spruce_planks')
        b.fill(x0 + 1, 12, 3, x1 - 1, 12, 9, 'spruce_planks')
        for x in (x0, x1):
            for z in (2, 10):
                b.fill(x, 0, z, x, 12, z, 'polished_andesite')
        for z, f in ((1, SOUTH), (11, NORTH)):
            b.fill(x0, 12, z, x1, 12, z, 'stone_brick_stairs', facing=f, half='top')
            battlement(b, x0 - 1, z, x1 + 1, z, 13)
        for x, f in ((x0 - 1, EAST), (x1 + 1, WEST)):
            b.fill(x, 12, 1, x, 12, 11, 'stone_brick_stairs', facing=f, half='top')
            battlement(b, x, 2, x, 10, 13)
        for y in (3, 9):
            b.fill(x0 + 4, y, 2, x0 + 4, y + 1, 2, 'iron_bars')
            b.fill(x0 + 4, y, 10, x0 + 4, y + 1, 10, 'iron_bars')
        b.ladder(x0 + 1, 9, 1, 12, NORTH)
        b.lamp(x0 + 4, 5, 6)
        b.lamp(x0 + 4, 11, 6)
        b.set(x0 + 7, 1, 3, 'barrel', facing='up')
        b.set(x0 + 7, 1, 9, 'barrel', facing='up')
        b.bed(x0 + 5, 7, 8, EAST, 'gray')
    # Doors to the walls on the outer sides, to the yard behind.
    for x, inward in ((1, EAST), (27, WEST)):
        b.fill(x, WALK + 1, 5, x, WALK + 2, 7, None)
    b.door(5, 1, 10, NORTH, 'spruce')
    b.door(23, 1, 10, NORTH, 'spruce')
    b.set(5, 0, 11, 'stone_brick_stairs', facing=NORTH)
    b.set(23, 0, 11, 'stone_brick_stairs', facing=NORTH)
    # Between the towers: an arch five wide, a portcullis, a room above.
    b.fill(10, 0, 3, 18, 10, 9, 'stone_bricks')
    b.fill(12, 0, 3, 16, 5, 9, None)
    b.fill(10, 0, 4, 11, 5, 8, 'stone_bricks')
    for z in range(3, 10):
        b.set(12, 5, z, 'stone_brick_stairs', facing=WEST, half='top')
        b.set(16, 5, z, 'stone_brick_stairs', facing=EAST, half='top')
    b.fill(12, 4, 5, 16, 5, 5, 'iron_bars')
    b.fill(10, 7, 4, 18, 9, 8, None)
    b.fill(9, 7, 6, 9, 8, 6, None)
    b.fill(19, 7, 6, 19, 8, 6, None)
    b.fill(10, 10, 4, 18, 10, 8, 'smooth_stone')
    b.fill(10, 10, 3, 18, 10, 3, 'stone_bricks')
    for x in (12, 14, 16):
        b.fill(x, 8, 3, x, 8, 3, 'iron_bars')
        b.fill(x, 8, 9, x, 8, 9, 'iron_bars')
    b.fill(11, 10, 2, 17, 10, 2, 'stone_brick_stairs', facing=SOUTH, half='top')
    for x in range(10, 19):
        b.set(x, 11, 2 if 11 <= x <= 17 else 3, 'stone_bricks')
        b.set(x, 11, 9, 'stone_bricks')
        if x % 2 == 0:
            b.set(x, 12, 2 if 11 <= x <= 17 else 3, 'stone_bricks')
            b.set(x, 12, 9, 'stone_bricks')
    b.set(14, 7, 6, 'stripped_spruce_log', axis='x')
    b.set(13, 7, 6, 'spruce_planks')
    b.set(15, 7, 6, 'spruce_planks')
    b.set(12, 7, 2, 'red_wall_banner', facing=NORTH)
    b.set(16, 7, 2, 'red_wall_banner', facing=NORTH)
    b.lamp(14, 9, 7)
    b.lamp(14, 5, 7)
    for x in (9, 19):
        b.torch(x, 3, 1, NORTH)
    weather(b)
    return b


def ship():
    """A merchant ship with two masts, on trestles; put it lower for one that swims. The bow is in front."""
    b = Building(17, 34, 40)
    cx, y0 = 8, 1
    deck = y0 + 6
    # Half the width of the hull for every place along it, at the height of the deck.
    along = {z: w for z, w in zip(range(4, 38), (0, 1, 2, 2, 3, 3, 3, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4,
                                                4, 4, 4, 4, 4, 4, 4, 3, 3, 3))}

    def half(z, y):
        w = along.get(z, -1)
        if y >= y0 + 3:
            return w
        return min(w, w - (y0 + 3 - y)) if w > 0 and z > 5 + (y0 + 3 - y) else -1

    for z in along:
        for y in range(y0, deck + 1):
            w = half(z, y)
            if w < 0:
                continue
            mat = 'spruce_planks' if y < y0 + 4 else 'dark_oak_planks' if y == y0 + 4 else 'oak_planks'
            for x in range(cx - w, cx + w + 1):
                inner = abs(x - cx) < w and half(z - 1, y) >= abs(x - cx) and half(z + 1, y) >= abs(x - cx) \
                    and half(z, y - 1) >= abs(x - cx) and y > y0
                if y == deck:
                    b.set(x, y, z, 'spruce_planks' if abs(x - cx) < w else 'stripped_dark_oak_log',
                          **({} if abs(x - cx) < w else {'axis': 'z'}))
                elif not inner:
                    b.set(x, y, z, mat)
    b.fill(cx, 0, 9, cx, 0, 36, 'dark_oak_log', axis='z')
    # The rail, the quarterdeck at the back, the small deck at the bow.
    for z, w in along.items():
        for x in {cx - w, cx + w}:
            b.set(x, deck + 1, z, 'dark_oak_planks' if z > 28 or z < 10 else 'dark_oak_fence')
    back = deck + 4
    for z in range(29, 38):
        w = along[z]
        for y in range(deck + 1, back + 1):
            for x in range(cx - w, cx + w + 1):
                if y == back:
                    b.set(x, y, z, 'spruce_planks')
                elif abs(x - cx) == w or z in (29, 37):
                    b.set(x, y, z, 'oak_planks' if y != deck + 1 else 'dark_oak_planks')
        for x in (cx - w, cx + w):
            b.set(x, back + 1, z, 'dark_oak_fence')
    for x in range(cx - 3, cx + 4):
        b.set(x, back + 1, 37, 'dark_oak_fence')
        if abs(x - cx) != 2:
            b.set(x, deck + 2, 37, 'glass_pane')
        b.set(x, y0 + 5, 37, 'glass_pane') if abs(x - cx) in (0, 1) else None
    for x in (cx - 3, cx - 2, cx, cx + 1, cx + 2, cx + 4, cx - 4):
        b.set(x, back + 1, 29, 'dark_oak_fence')
    b.fill(cx + 3, deck + 1, 28, cx + 3, back, 28, 'ladder', facing=NORTH)
    b.set(cx + 3, back + 1, 29, None)
    b.door(cx, deck + 1, 29, SOUTH, 'dark_oak')
    for z in (31, 34):
        for x in (cx - along[z], cx + along[z]):
            b.set(x, deck + 2, z, 'glass_pane')
            b.set(x, deck + 2, z + 1, 'glass_pane')
    # The bowsprit.
    for i, z in enumerate((4, 3, 2, 1, 0)):
        b.set(cx, deck + 1 + (i + 1) // 2, z, 'stripped_spruce_log', axis='z')
        if i % 2:
            b.set(cx, deck + (i + 1) // 2, z, 'spruce_fence') if z < 4 else None
    # Masts, yards and sails that belly in the wind from behind.
    for mz, top, sails in ((13, 27, ((11, 16, 5), (18, 22, 4), (24, 26, 2))), (24, 31, ((13, 18, 6), (20, 25, 5), (27, 30, 3)))):
        b.fill(cx, y0 + 1, mz, cx, top + 1, mz, 'stripped_spruce_log', axis='y')
        b.set(cx, top + 2, mz, 'spruce_fence')
        for low, high, w in sails:
            b.fill(cx - w - 1, high + 1, mz - 1, cx + w + 1, high + 1, mz - 1, 'spruce_fence')
            for y in range(low, high + 1):
                full = low < y < high
                for x in range(cx - w, cx + w + 1):
                    dz = 2 if full and abs(x - cx) < w else 1
                    color = 'red' if abs(x - cx) in (0, 1) and w > 2 and high - low > 3 and low < y < high else 'white'
                    b.set(x, y, mz - dz, color + '_wool')
    b.fill(cx - 1, 31, 24, cx + 1, 31, 24, 'spruce_planks')
    b.set(cx + 1, 33, 24, 'red_wool')
    b.set(cx + 2, 33, 24, 'red_wool')
    b.set(cx, 33, 24, 'spruce_fence')
    # The wheel, the hold, the cabin.
    b.set(cx, back + 1, 32, 'dark_oak_fence')
    b.set(cx, back + 2, 32, 'dark_oak_trapdoor', facing=NORTH, half='bottom', open=True)
    b.fill(cx - 1, deck, 18, cx + 1, deck, 20, 'dark_oak_trapdoor', facing=NORTH, half='top', open=False)
    b.fill(cx - 2, deck, 18, cx - 2, deck, 18, 'spruce_planks')
    b.fill(cx + 1, y0 + 1, 21, cx + 1, deck, 21, 'spruce_planks')
    b.fill(cx + 1, y0 + 1, 20, cx + 1, deck, 20, 'ladder', facing=NORTH)
    # Steps lead up along the side.
    for i in range(deck):
        b.set(cx - 5, i, 13 + i, 'spruce_stairs', facing=SOUTH)
        if i:
            b.set(cx - 5, i - 1, 13 + i, 'spruce_stairs', facing=NORTH, half='top')
    b.fill(cx - 5, deck, 13 + deck, cx - 5, deck, 14 + deck, 'spruce_planks')
    b.fill(cx - 4, deck + 1, 13 + deck, cx - 4, deck + 1, 14 + deck, None)
    floor = y0 + 1
    for x, z in ((cx - 1, 14), (cx - 2, 16), (cx + 2, 16), (cx - 1, 27), (cx + 1, 28), (cx - 1, 30), (cx + 1, 30)):
        b.set(x, floor + (1 if abs(x - cx) == 2 else 0), z, 'barrel', facing='up')
    b.set(cx - 1, floor + 1, 27, 'barrel', facing=EAST)
    b.fill(cx - 3, floor + 2, 24, cx - 3, floor + 2, 26, 'hay_block', axis='z')
    b.lamp(cx, deck - 1, 16)
    b.lamp(cx, deck - 1, 27)
    b.bed(cx - 2, deck + 1, 35, SOUTH, 'red')
    b.set(cx + 2, deck + 1, 36, 'bookshelf')
    b.set(cx + 1, deck + 1, 36, 'barrel', facing='up')
    b.set(cx + 2, deck + 1, 34, 'cartography_table')
    b.set(cx + 2, deck + 1, 33, 'spruce_stairs', facing=NORTH)
    b.fill(cx - 1, deck + 1, 31, cx + 1, deck + 1, 33, 'red_carpet')
    b.lamp(cx, back - 1, 33)
    for x in (cx - 3, cx + 3):
        b.set(x, back + 2, 37, 'lantern', hanging=False)
    # Trestles.
    for z in (12, 22, 32):
        for side in (-1, 1):
            for x in (3, 4):
                y = 0
                while (cx + side * x, y, z) not in b.cells and y < deck:
                    b.set(cx + side * x, y, z, 'spruce_log', axis='y')
                    y += 1
    return b


WORKS = [barn, mill, glassworks, archery_range, building_site, chapel, church, lighthouse, observatory, tower,
         guard_tower, wall, wall_corner, gate, ship]
