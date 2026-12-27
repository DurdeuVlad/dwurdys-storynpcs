"""Draws the skins of the people of Karrowmoor, the mining town, and of the Hollow below it.

Run: python3 tools/item_art/karrowmoor_skins.py [preview.png]
"""
import os
import sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from PIL import Image

from larkhill_skins import apron, beard, dress, shawl, sleeves
from merrowhaven_skins import SIDES, band
from npc_skins import RAMP, Skin, figure

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources', 'data',
                   'storynpcs', 'zones', 'mining_town', 'skins', 'karrowmoor')

RAMP.update({
    'ash': ('#4a4542', '#625c58', '#7b7570'), 'ember': ('#c23c0c', '#f07818', '#ffc040'),
    'copper': ('#7d3f22', '#a9582f', '#cf7a48'), 'slate': ('#2c3440', '#3d4856', '#526071'),
    'canvas': ('#8a7a5c', '#a89772', '#c2b28c'), 'dust': ('#5e5040', '#786854', '#918069'),
})


def lamp(s, x=3):
    """A lamp on the front of a helmet."""
    s.px('hat', 'front', x, 1, 'ember', 2)
    s.px('hat', 'front', x + 1, 1, 'ember', 2)
    s.px('hat', 'front', x, 0, 'copper', 2)
    s.px('hat', 'front', x + 1, 0, 'copper', 1)


def helmet(s, mat):
    s.fill('hat', mat, y1=1, faces=('top', *SIDES))
    band(s, 'hat', 2, mat, 0)


def coat(s, mat, open_from=2):
    """An open coat on the outer layer: the shirt shows in the middle."""
    s.fill('jacket', mat, faces=('right', 'left', 'back'))
    for y in range(12):
        for x in range(8):
            if x < open_from or x > 7 - open_from:
                s.px('jacket', 'front', x, y, mat, 2 if x < open_from else 1)


def straps(s, mat):
    """Two braces over the shirt."""
    for y in range(9):
        for x in (1, 6):
            s.px('jacket', 'front', x, y, mat, 1)
            s.px('jacket', 'back', x, y, mat, 0)


def cracks(s, part, face, spots):
    """The fire inside, seen through the skin."""
    for i, (x, y) in enumerate(spots):
        s.px(part, face, x, y, 'ember', 1 + i % 2)


def hollow_head(s, seed_marks):
    """A face of ash with burning eyes and no mouth to speak of."""
    s.fill('head', 'ash')
    for x in (1, 2, 5, 6):
        s.px('head', 'front', x, 4, 'ember', 2 if x in (2, 5) else 1)
        s.px('head', 'front', x, 3, 'soot', 0)
        s.px('head', 'front', x, 5, 'ash', 0)
    for x in range(2, 6):
        s.px('head', 'front', x, 6, 'soot', 0)
    cracks(s, 'head', 'front', seed_marks)


def hedda():
    """The steward: gray hair in a knot, a slate blue coat, a list under the belt."""
    s = Skin(51)
    s.head('pale', 'hair_gray', '#3a5c86', (3, 2, 2, 1, 1, 2, 2, 3), brow='hair_gray', mouth='#a4564c')
    s.fill('hat', 'hair_gray', y0=1, y1=4, faces=('back',))
    s.fill('body', 'white')
    coat(s, 'slate')
    for y in (3, 5, 7):
        s.px('jacket', 'front', 1, y, 'copper', 2)
        s.px('jacket', 'front', 6, y, 'copper', 1)
    s.belt('leather', 'copper', 8)
    for y in (9, 10, 11):
        s.px('jacket', 'front', 2, y, 'cream', 2)
        s.px('jacket', 'front', 3, y, 'cream', 1)
    s.both('leg', 'dsteel')
    s.boots('leather', 7)
    dress(s, 'slate', 4)
    sleeves(s, 'slate', 'pale', 10)
    band(s, 'rarm', 9, 'copper')
    band(s, 'larm', 9, 'copper')
    return s


def quill():
    """The paymaster: thin hair, round glasses, a green eyeshade, ink on the sleeves."""
    s = Skin(52)
    s.head('pale', 'hair_br', '#33333e', (1, 0, 0, 0, 0, 0, 0, 1), back=6)
    for x in range(8):
        s.px('hat', 'front', x, 1, 'green', 2)
        s.px('hat', 'front', x, 2, 'green', 1)
    band(s, 'hat', 1, 'green', 0, ('right', 'left', 'back'))
    for x in (0, 3, 4, 7):
        s.px('hat', 'front', x, 4, 'gold', 1)
    for x in (1, 2, 5, 6):
        s.px('hat', 'front', x, 5, 'gold', 0)
    s.fill('body', 'white')
    s.fill('jacket', 'brown', faces=('right', 'left', 'back'))
    for y in range(12):
        for x in (0, 1, 2, 5, 6, 7):
            s.px('jacket', 'front', x, y, 'brown', 2 if x < 3 else 1)
    for y in range(1, 7):
        s.px('body', 'front', 3, y, 'black', 2)
        s.px('body', 'front', 4, y, 'black', 1)
    s.px('jacket', 'front', 5, 6, 'gold', 2)
    s.px('jacket', 'front', 6, 7, 'gold', 1)
    s.both('leg', 'black')
    s.boots('soot', 10)
    sleeves(s, 'white', 'pale', 10)
    for arm in ('rarm', 'larm'):
        for y in range(6, 10):
            band(s, arm, y, 'black', 1)
    return s


def ulla():
    """The young smith: short red hair under a cloth, a leather apron, bare arms with soot on them."""
    s = Skin(53)
    s.head('skin', 'hair_red', '#3b5f3a', (3, 3, 2, 2, 2, 1, 2, 3), mouth='#a4564c')
    band(s, 'hat', 0, 'copper', 2)
    band(s, 'hat', 1, 'copper', 1)
    s.fill('hat', 'copper', faces=('top',))
    s.px('head', 'front', 1, 5, 'soot', 2)
    s.px('head', 'front', 6, 6, 'soot', 2)
    s.fill('body', 'canvas')
    apron(s, 'leather', 2)
    for x, y in ((2, 7), (4, 5), (5, 9)):
        s.px('jacket', 'front', x, y, 'soot', 1)
    s.px('jacket', 'front', 5, 4, 'steel', 2)
    s.both('leg', 'slate')
    s.boots('black', 8)
    s.both('arm', 'skin')
    s.both('arm', 'canvas', y1=2)
    s.both('sleeve', 'leather', y0=8)
    for arm in ('rarm', 'larm'):
        s.px(arm, 'front', 1, 5, 'soot', 2)
        s.px(arm, 'front', 2, 6, 'soot', 2)
    return s


def haldor():
    """The old master: bald, a white beard down to the chest, a black apron burned by sparks."""
    s = Skin(54)
    s.head('dark', 'white', '#2b1a10', (0, 0, 0, 0, 0, 0, 0, 0), brow='white', mouth='#4b2418', back=5)
    s.fill('head', 'dark', faces=('top',))
    beard(s, 'white', ['b......b', 'bbllllbb', 'bbbllbbb'])
    for y, xs in ((0, range(1, 7)), (1, range(1, 7)), (2, range(2, 6)), (3, range(2, 6)), (4, (3, 4))):
        for x in xs:
            s.px('jacket', 'front', x, y, 'white', 2 if x < 4 else 1)
    s.fill('body', 'rag')
    for y in range(4, 12):
        for x in range(1, 7):
            if s.img.getpixel((20 + x, 36 + y))[3] == 0:
                s.px('jacket', 'front', x, y, 'soot', 2 if x < 3 else 1)
    for x, y in ((2, 7), (5, 6), (4, 9)):
        s.px('jacket', 'front', x, y, 'ember', 1)
    s.both('leg', 'black')
    s.boots('leather', 8)
    s.both('arm', 'dark')
    s.both('arm', 'rag', y1=1)
    s.both('sleeve', 'soot', y0=6)
    return s


def silas():
    """The auctioneer: a plum coat with gold edges, a waxed mustache, a tall hat."""
    s = Skin(55)
    s.head('tan', 'hair_bl', '#5a4a2a', (2, 2, 1, 1, 1, 1, 2, 2))
    beard(s, 'hair_bl', ['b......b', '.bbbbbb.', '...bb...'])
    s.fill('hat', 'purple', y1=1, faces=('top', *SIDES))
    band(s, 'hat', 2, 'gold', 2)
    s.fill('body', 'white')
    for y in range(2, 9):
        for x in range(2, 6):
            s.px('body', 'front', x, y, 'gold', 0 if (x + y) % 2 else 1)
    coat(s, 'purple')
    for y in range(12):
        s.px('jacket', 'front', 1, y, 'gold', 2)
        s.px('jacket', 'front', 6, y, 'gold', 1)
    s.px('jacket', 'front', 3, 1, 'red', 2)
    s.px('jacket', 'front', 4, 1, 'red', 1)
    s.both('leg', 'black')
    s.boots('leather', 8)
    dress(s, 'purple', 3)
    s.both('arm', 'purple')
    s.both('arm', 'white', y0=9, y1=9)
    s.both('arm', 'tan', y0=10)
    band(s, 'rarm', 8, 'gold')
    band(s, 'larm', 8, 'gold')
    return s


def ebba():
    """The captain of the gate: a miner's helmet with a lamp, dark hair in a braid, a rope across the chest."""
    s = Skin(56)
    s.head('dark', 'hair_bl', '#2b1a10', (3, 3, 2, 2, 2, 2, 3, 3), mouth='#6b2f24')
    helmet(s, 'copper')
    lamp(s)
    s.fill('body', 'slate')
    for i in range(9):
        s.px('jacket', 'front', min(7, i), i, 'canvas', 2)
        s.px('jacket', 'front', min(7, i + 1), i, 'canvas', 0)
        s.px('jacket', 'back', 7 - min(7, i), i, 'canvas', 1)
    for y in range(7):
        s.px('hat' if y < 3 else 'jacket', 'back', 4, 5 + y if y < 3 else y - 3, 'hair_bl', 2 - y % 2)
    s.belt('leather', 'copper', 9)
    s.both('leg', 'dust')
    s.boots('black', 7)
    for leg in ('rleg', 'lleg'):
        s.px(leg, 'front', 1, 4, 'leather', 2)
        s.px(leg, 'front', 2, 4, 'leather', 1)
    sleeves(s, 'slate', 'dark', 5)
    s.both('arm', 'leather', y0=9)
    return s


def jonas():
    """The shopkeeper: brown curls, a round face, a moss green vest with full pockets."""
    s = Skin(57)
    s.head('skin', 'hair_br', '#3b5f3a', (3, 3, 2, 3, 2, 3, 2, 3), mouth='#a4564c')
    for x in (1, 6):
        s.px('head', 'front', x, 5, '#d98f72')
    s.fill('body', 'cream')
    coat(s, 'moss', 3)
    for x in (1, 5):
        for y in (7, 8):
            s.px('jacket', 'front', x, y, 'leather', 2)
            s.px('jacket', 'front', x + 1, y, 'leather', 1)
    s.px('jacket', 'front', 1, 6, 'steel', 2)
    s.px('jacket', 'front', 6, 6, 'cream', 2)
    s.belt('black', 'copper', 10)
    s.both('leg', 'brown')
    s.boots('soot', 9)
    sleeves(s, 'cream', 'skin', 6)
    return s


def marthe():
    """The innkeeper: brown skin, a yellow headscarf, a white apron over rust red."""
    s = Skin(58)
    s.head('dark', 'hair_bl', '#2b1a10', (2, 1, 1, 1, 1, 1, 1, 2), mouth='#7a3527')
    s.fill('hat', 'oil', y1=1, faces=('top', *SIDES))
    s.fill('hat', 'oil', y0=2, y1=4, faces=('back',))
    s.fill('body', 'copper')
    apron(s, 'white', 3)
    s.both('leg', 'copper')
    s.boots('brown', 10)
    dress(s, 'copper')
    for leg, xs in (('rpants', range(1, 4)), ('lpants', range(3))):
        for x in xs:
            for y in range(6):
                s.px(leg, 'front', x, y, 'white', 1)
    sleeves(s, 'copper', 'dark', 5)
    return s


def garrod():
    """The hired sword: a broken nose, a short beard, chain mail and a wolf skin over one shoulder."""
    s = Skin(59)
    s.head('skin', 'hair_blond', '#4a3322', (2, 1, 1, 1, 1, 1, 1, 2), back=6)
    beard(s, 'hair_blond', ['b......b', 'bb.bb.bb', 'bbbbbbbb'])
    s.px('head', 'front', 4, 4, '#8f4a3c')
    s.fill('body', 'dsteel')
    for y in range(9):
        for x in range(8):
            if (x + y) % 2:
                s.px('body', 'front', x, y, 'steel', 0)
    s.fill('jacket', 'hair_gray', y1=2, faces=('right', 'back'))
    for y in range(4):
        for x in range(5 - y):
            s.px('jacket', 'front', x, y, 'hair_gray', 2 - (x + y) % 3)
    s.belt('leather', 'steel', 9)
    s.both('leg', 'leather')
    s.boots('black', 7)
    s.both('arm', 'dsteel')
    s.fill('rsleeve', 'hair_gray', y1=3)
    s.both('arm', 'leather', y0=8, y1=9)
    s.both('arm', 'skin', y0=10)
    return s


def wick():
    """The healer: a hood of undyed cloth, a candle on a cord, bandages at the belt."""
    s = Skin(60)
    s.head('pale', 'hair_br', '#4c6a4a', (1, 1, 1, 1, 1, 1, 1, 1))
    s.fill('hat', 'sand', faces=('top', 'right', 'left', 'back'))
    for x in range(8):
        s.px('hat', 'front', x, 0, 'sand', 2)
    for y in range(1, 8):
        s.px('hat', 'front', 0, y, 'sand', 1)
        s.px('hat', 'front', 7, y, 'sand', 0)
    s.fill('body', 'sand')
    for x, y in ((2, 0), (2, 1), (5, 0), (5, 1), (3, 2), (4, 2)):
        s.px('jacket', 'front', x, y, 'leather', 0)
    s.px('jacket', 'front', 3, 3, 'ember', 2)
    s.px('jacket', 'front', 3, 4, 'white', 2)
    s.px('jacket', 'front', 3, 5, 'white', 1)
    s.belt('white', 'red', 8)
    s.both('leg', 'sand')
    s.boots('leather', 10)
    dress(s, 'sand', 10)
    sleeves(s, 'sand', 'pale', 10)
    return s


def nils():
    """The lost miner: a boy with freckles, a helmet too big for him, dust everywhere."""
    s = Skin(61)
    s.head('pale', 'hair_blond', '#3a5c86', (3, 3, 3, 3, 3, 3, 3, 3), mouth='#a4564c')
    for x in (1, 3, 5, 6):
        s.px('head', 'front', x, 5, '#b97a5c')
    helmet(s, 'canvas')
    lamp(s)
    s.fill('body', 'cream')
    straps(s, 'leather')
    for x, y in ((2, 4), (4, 6), (5, 3), (3, 8)):
        s.px('body', 'front', x, y, 'dust', 1)
    s.belt('leather', 'steel', 9)
    s.both('leg', 'dust')
    s.boots('brown', 9)
    sleeves(s, 'cream', 'pale', 7)
    return s


def guard():
    """The watch of the town: an iron cap, slate blue and copper."""
    s = Skin(62)
    s.head('skin', 'hair_br', '#4a3322', (3, 2, 2, 2, 2, 2, 2, 3))
    s.fill('hat', 'steel', y1=1, faces=('top', *SIDES))
    band(s, 'hat', 2, 'dsteel')
    for y in (3, 4):
        s.px('hat', 'front', 3, y, 'steel', 1)
    s.fill('body', 'dsteel')
    for y in range(12):
        for x in range(1, 7):
            s.px('jacket', 'front', x, y, 'slate', 2 if x < 4 else 1)
            s.px('jacket', 'back', x, y, 'slate', 1)
    # The sign of the town: a hammer.
    for x, y in ((2, 3), (3, 3), (4, 3), (5, 3), (3, 4), (4, 4), (3, 5), (3, 6)):
        s.px('jacket', 'front', x, y, 'copper', 2)
    s.belt('leather', 'copper', 8)
    s.both('leg', 'dsteel')
    s.boots('leather', 7)
    s.both('arm', 'dsteel')
    s.both('sleeve', 'steel', y1=2)
    s.both('arm', 'leather', y0=8)
    return s


def miner():
    """A man after his shift: a black face, a lamp, a shirt that was white."""
    s = Skin(63)
    s.head('dust', 'hair_br', '#e8e0c9', (2, 2, 2, 2, 2, 2, 2, 2), mouth='#7d4336')
    beard(s, 'hair_br', ['........', 'b.b..b.b', '.bbbbbb.'])
    helmet(s, 'leather')
    lamp(s)
    s.fill('body', 'canvas')
    straps(s, 'black')
    for x, y in ((2, 2), (3, 5), (5, 4), (4, 8), (2, 7)):
        s.px('body', 'front', x, y, 'soot', 2)
    s.belt('black', 'steel', 9)
    s.both('leg', 'slate')
    s.boots('black', 8)
    sleeves(s, 'canvas', 'dust', 5)
    return s


def hollow_miner():
    """What the vault left of the men: ash that burns inside, in the rags of a miner."""
    s = Skin(64)
    hollow_head(s, ((0, 1), (1, 2), (6, 1), (7, 6)))
    helmet(s, 'soot')
    s.fill('body', 'ash')
    cracks(s, 'body', 'front', ((2, 2), (3, 3), (3, 4), (4, 5), (5, 5), (2, 6), (4, 7)))
    cracks(s, 'body', 'back', ((5, 2), (4, 3), (4, 4), (3, 5), (2, 6)))
    straps(s, 'soot')
    s.belt('black', 'ember', 9)
    s.both('leg', 'dust')
    s.both('leg', 'ash', y0=8)
    s.both('arm', 'ash')
    s.both('arm', 'dust', y1=2)
    for arm in ('rarm', 'larm'):
        cracks(s, arm, 'front', ((1, 5), (2, 6), (1, 7), (2, 9)))
    return s


def hollow_guard():
    """A Hollow in the plates of the vault guard."""
    s = Skin(65)
    hollow_head(s, ((0, 6), (7, 5)))
    s.fill('hat', 'dsteel', y1=2, faces=('top', *SIDES))
    s.fill('hat', 'dsteel', y0=3, faces=('right', 'left', 'back'))
    for y in range(3, 8):
        s.px('hat', 'front', 0, y, 'dsteel', 2)
        s.px('hat', 'front', 7, y, 'dsteel', 0)
    s.fill('body', 'ash')
    s.fill('jacket', 'dsteel', y1=7)
    for y in range(8):
        s.px('jacket', 'front', 3, y, 'copper', 1)
        s.px('jacket', 'front', 4, y, 'copper', 0)
    cracks(s, 'jacket', 'front', ((1, 3), (2, 4), (6, 5), (5, 6)))
    s.belt('black', 'copper', 9)
    s.both('leg', 'dsteel')
    s.boots('soot', 8)
    s.both('arm', 'ash')
    s.both('sleeve', 'dsteel', y1=4)
    for arm in ('rarm', 'larm'):
        cracks(s, arm, 'front', ((1, 7), (2, 8), (1, 10)))
    return s


def hollow_archer():
    """A Hollow in a hood of scorched canvas."""
    s = Skin(66)
    hollow_head(s, ((1, 7), (6, 7)))
    s.fill('hat', 'rag', faces=('top', 'right', 'left', 'back'))
    for x in range(8):
        s.px('hat', 'front', x, 0, 'rag', 2)
        s.px('hat', 'front', x, 1, 'rag', 1)
    for y in range(2, 8):
        s.px('hat', 'front', 0, y, 'rag', 1)
        s.px('hat', 'front', 7, y, 'rag', 0)
    s.fill('body', 'ash')
    shawl(s, 'rag', 5)
    cracks(s, 'body', 'front', ((3, 6), (4, 7), (4, 8), (2, 8)))
    for i in range(7):
        s.px('jacket', 'back', i, 5 + i // 2, 'leather', 2)
    s.belt('leather', 'steel', 9)
    s.both('leg', 'rag')
    s.both('leg', 'ash', y0=9)
    s.both('arm', 'ash')
    s.both('arm', 'leather', y0=7, y1=9)
    return s


def overseer():
    """He kept the names. A black coat with copper buttons, a cap, the fire behind his teeth."""
    s = Skin(67)
    hollow_head(s, ((0, 5), (7, 4)))
    for x in range(2, 6):
        s.px('head', 'front', x, 6, 'ember', 1 + x % 2)
    s.fill('hat', 'black', y1=1, faces=('top', *SIDES))
    band(s, 'hat', 2, 'copper', 1)
    for x in range(1, 7):
        s.px('hat', 'front', x, 3, 'black', 0)
    s.px('hat', 'front', 3, 1, 'gold', 2)
    s.px('hat', 'front', 4, 1, 'gold', 1)
    s.fill('body', 'ash')
    s.fill('jacket', 'black')
    for y in range(1, 10, 2):
        s.px('jacket', 'front', 2, y, 'copper', 2)
        s.px('jacket', 'front', 5, y, 'copper', 2)
    for y in range(3):
        s.px('jacket', 'front', 3, y, 'ember', 1)
        s.px('jacket', 'front', 4, y, 'ember', 0)
    s.belt('leather', 'gold', 8)
    s.both('leg', 'black')
    s.boots('leather', 7)
    dress(s, 'black', 5)
    s.both('arm', 'black')
    s.both('arm', 'ash', y0=9)
    band(s, 'rarm', 8, 'copper')
    band(s, 'larm', 8, 'copper')
    return s


def last_smith():
    """Orrin Karrow: a mask of black iron, a body with more fire than ash, the apron of a master."""
    s = Skin(68)
    s.fill('head', 'soot')
    s.fill('hat', 'black', faces=('top', 'right', 'left', 'back'))
    for y in range(8):
        for x in range(8):
            if y < 3 or x in (0, 7):
                s.px('hat', 'front', x, y, 'black', 2 if x < 4 else 1)
    for x in (1, 2, 5, 6):
        s.px('hat', 'front', x, 4, 'ember', 2)
    for x, y in ((2, 6), (3, 7), (4, 6), (5, 7)):
        s.px('hat', 'front', x, y, 'ember', 1)
    band(s, 'hat', 0, 'gold', 2)
    s.px('hat', 'front', 3, 1, 'gold', 2)
    s.px('hat', 'front', 4, 1, 'gold', 2)
    s.fill('body', 'ash')
    cracks(s, 'body', 'front', ((1, 0), (2, 1), (5, 1), (6, 0), (3, 1), (4, 2)))
    cracks(s, 'body', 'back', ((1, 1), (2, 2), (3, 3), (4, 3), (5, 2), (6, 4), (3, 5), (4, 6), (2, 7), (5, 7)))
    for y in range(3, 12):
        for x in range(1, 7):
            s.px('jacket', 'front', x, y, 'soot', 2 if x < 3 else 1)
    for x in range(1, 7):
        s.px('jacket', 'front', x, 3, 'gold', 2 if x < 4 else 1)
    cracks(s, 'jacket', 'front', ((3, 6), (4, 5), (4, 7), (3, 8)))
    s.belt('black', 'gold', 9)
    s.both('leg', 'black')
    s.boots('dsteel', 7)
    dress(s, 'soot', 4)
    s.both('arm', 'ash')
    s.both('sleeve', 'black', y1=2)
    s.both('sleeve', 'dsteel', y0=8)
    for arm in ('rarm', 'larm'):
        cracks(s, arm, 'front', ((1, 3), (2, 4), (1, 5), (2, 6), (1, 7)))
        cracks(s, arm, 'back', ((2, 4), (1, 5), (2, 7)))
    return s


SKINS = {f.__name__: f for f in (hedda, quill, ulla, haldor, silas, ebba, jonas, marthe, garrod, wick, nils, guard, miner,
                                 hollow_miner, hollow_guard, hollow_archer, overseer, last_smith)}


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new('RGBA', (6 * 40, 3 * 36), (120, 150, 110, 255))
    for i, (name, draw) in enumerate(SKINS.items()):
        image = draw().img
        image.save(os.path.join(OUT, name + '.png'))
        for k, back in enumerate((False, True)):
            view = figure(image, back)
            sheet.paste(view, (i % 6 * 40 + 2 + k * 18, i // 6 * 36 + 2), view)
    if len(sys.argv) > 1:
        sheet.resize((sheet.width * 5, sheet.height * 5), Image.NEAREST).save(sys.argv[1])
