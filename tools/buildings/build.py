"""The buildings that come with StoryNPCs, all designed here. Writes them into the mod:
    python3 tools/buildings/build.py [NAME...]
The file names are used in worlds and must stay. A building may not get larger than it was in SIZES: owners have
cleared a place for it.
"""
import os, sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from homes import HOMES
from walk import out_of_reach
from works import WORKS

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/data/storynpcs/schematics')
# Width, height and length that a building with this name may have.
SIZES = {
    'archery_range': (24, 15, 30), 'bakery': (17, 23, 11), 'barn': (22, 15, 19), 'building_site': (22, 17, 16),
    'chapel': (14, 31, 22), 'church': (19, 27, 32), 'gate': (49, 20, 23), 'glassworks': (17, 20, 23),
    'guard_tower': (21, 30, 21), 'guild_house': (51, 27, 45), 'house': (21, 26, 24), 'house_small': (11, 9, 11),
    'inn': (33, 21, 19), 'library': (24, 21, 23), 'lighthouse': (21, 40, 26), 'mill': (17, 19, 13),
    'observatory': (15, 23, 26), 'ship': (23, 47, 59), 'shop': (15, 14, 16), 'stall': (7, 6, 6), 'stall2': (7, 5, 5),
    'stall3': (7, 5, 5), 'tier_house1': (13, 9, 8), 'tier_house2': (14, 15, 11), 'tier_house3': (15, 15, 10),
    'tower': (17, 32, 17), 'wall': (24, 12, 9), 'wall_corner': (13, 12, 13)}


def main(names):
    designs = {f.__name__: f for f in HOMES + WORKS}
    assert not names and set(designs) == set(SIZES) or set(names) <= set(designs), set(SIZES) ^ set(designs)
    for name in names or sorted(designs):
        building = designs[name]()
        assert all(a <= b for a, b in zip(building.size, SIZES[name])), (name, building.size)
        missing = out_of_reach(building)
        assert not missing, (name, missing)
        # The .schematic ending is the one that data packs with their own version of a building replace.
        with open(os.path.join(OUT, name + '.schematic'), 'wb') as file:
            file.write(building.finish().to_bytes(name))
        print(f'{name}: {building.size}, {len(building.cells)} blocks')


if __name__ == '__main__':
    main(sys.argv[1:])
