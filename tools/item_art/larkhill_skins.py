"""Draws the skins of the people and goblins of Larkhill, the starter village.

Run: python3 tools/item_art/larkhill_skins.py [preview.png]
"""
import os
import sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from PIL import Image

from npc_skins import RAMP, Skin, figure

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources', 'data',
                   'storynpcs', 'zones', 'starter_village', 'skins', 'larkhill')

RAMP.update({
    'dark': ('#4b2f20', '#65432e', '#7e573d'), 'hair_blond': ('#a57f35', '#c9a04a', '#e3c069'),
    'white': ('#c9c7c1', '#e6e4de', '#f8f7f3'), 'sky': ('#3d6f8f', '#5490b3', '#76b0cf'),
    'straw': ('#a88a3a', '#cbab50', '#e2c76f'), 'orange': ('#9c4e1c', '#c4692a', '#de8a45'),
    'teal': ('#1d5450', '#2a7069', '#3d8f86'), 'wine': ('#4d1a2c', '#6d273f', '#8b3a55'),
    'moss': ('#4a5230', '#626c40', '#7c8754'), 'chief': ('#5c5f24', '#7c7f33', '#9b9d48'),
})


def sleeves(s, cloth, skin, to=9):
    s.both('arm', cloth)
    s.both('arm', skin, y0=to)


def apron(s, mat, top=3):
    for x in range(1, 7):
        for y in range(top, 12):
            s.px('jacket', 'front', x, y, mat, 2 if x < 3 else 0 if y == 11 else 1)
    for y in range(top):
        s.px('jacket', 'front', 1, y, mat, 0)
        s.px('jacket', 'front', 6, y, mat, 0)
    for leg, xs in (('rpants', range(1, 4)), ('lpants', range(3))):
        for x in xs:
            for y in range(3):
                s.px(leg, 'front', x, y, mat, 1)


def beard(s, hair, art):
    s.rows('head', 'front', 0, 5, art, {'b': (hair, 1), 'l': (hair, 2), 'd': (hair, 0)})


def dress(s, mat, hem=9):
    """A long skirt on the outer layer of both legs."""
    s.both('pants', mat, y1=hem)


def shawl(s, mat, rows=4):
    s.fill('jacket', mat, y1=rows - 1, faces=('right', 'left', 'back'))
    for y in range(rows):
        for x in range(8):
            if x <= 3 - y // 2 or x >= 4 + y // 2:
                s.px('jacket', 'front', x, y, mat, 2 if x < 4 else 1)


def maren():
    """The elder: gray hair tied back, a wine red dress and a shawl."""
    s = Skin(11)
    s.head('pale', 'hair_gray', '#4c6a4a', (3, 2, 1, 1, 1, 1, 2, 3), mouth='#a4564c')
    s.fill('hat', 'hair_gray', y0=3, y1=5, faces=('back',))
    s.fill('body', 'wine')
    shawl(s, 'cream', 5)
    s.belt('leather', 'gold', 8)
    s.both('leg', 'wine')
    s.boots('leather', 10)
    dress(s, 'wine')
    sleeves(s, 'wine', 'pale')
    s.px('jacket', 'front', 3, 4, 'gold', 2)
    s.px('jacket', 'front', 4, 4, 'gold', 1)
    return s


def odo():
    """The innkeeper: bald, a big mustache, a towel over the shoulder."""
    s = Skin(12)
    s.head('skin', 'hair_red', '#3b5f3a', (0, 0, 0, 0, 0, 0, 0, 0), back=5)
    s.fill('head', 'skin', faces=('top',))
    beard(s, 'hair_red', ['........', '.bllllb.', '.b....b.'])
    s.fill('body', 'cream')
    apron(s, 'green')
    for y in range(6):
        s.px('jacket', 'front', 1, y, 'white', 2)
        s.px('jacket', 'back', 6, y, 'white', 1)
    s.both('leg', 'brown')
    s.boots('black', 9)
    sleeves(s, 'cream', 'skin', 6)
    return s


def wat():
    """The miller: flour all over him, a flat cap."""
    s = Skin(13)
    s.head('pale', 'hair_br', '#4a3322', (2, 1, 1, 1, 1, 1, 1, 2))
    s.fill('hat', 'white', y1=1)
    s.fill('body', 'sky')
    apron(s, 'white', 2)
    for part in ('body', 'jacket'):
        for _ in range(14):
            s.px(part, 'back', s.rnd.randrange(8), s.rnd.randrange(12), 'white', 2)
    s.both('leg', 'rag')
    s.boots('leather', 9)
    sleeves(s, 'sky', 'pale', 7)
    for arm in ('rarm', 'larm'):
        for _ in range(8):
            s.px(arm, 'front', s.rnd.randrange(4), s.rnd.randrange(12), 'white', 2)
    return s


def tilda():
    """The baker: a red bun, an orange dress with a white apron."""
    s = Skin(14)
    s.head('pale', 'hair_red', '#3b5f3a', (3, 2, 2, 1, 1, 2, 2, 3), mouth='#b35c50')
    s.fill('hat', 'hair_red', y1=0, faces=('top',))
    s.fill('hat', 'white', y0=1, y1=1, faces=('right', 'front', 'left', 'back'))
    s.fill('body', 'orange')
    s.both('leg', 'orange')
    s.boots('brown', 10)
    dress(s, 'orange')
    apron(s, 'white')
    sleeves(s, 'orange', 'pale', 6)
    return s


def jory():
    """The farmer: dark skin, a straw hat, green shirt and braces."""
    s = Skin(15)
    s.head('dark', 'hair_bl', '#2b1a10', (2, 2, 1, 1, 1, 1, 2, 2), mouth='#4b2418')
    s.fill('hat', 'straw', y1=2)
    for face in ('right', 'front', 'left', 'back'):
        for x in range(8):
            s.px('hat', face, x, 1, 'brown', 1)
    s.fill('body', 'moss')
    for y in range(9):
        for face in ('front', 'back'):
            s.px('body', face, 1, y, 'leather', 0)
            s.px('body', face, 6, y, 'leather', 0)
    s.belt('leather', 'steel')
    s.both('leg', 'rag')
    s.boots('leather', 8)
    sleeves(s, 'moss', 'dark', 5)
    return s


def rowan():
    """The captain of the watch: blond, steel over navy, a gold sash."""
    s = Skin(16)
    s.head('skin', 'hair_blond', '#3a5c86', (3, 2, 2, 1, 1, 1, 2, 3))
    beard(s, 'hair_blond', ['b......b', 'b......b', '.bbllbb.'])
    s.fill('body', 'steel')
    for i in range(10):
        s.px('body', 'front', min(7, i * 7 // 9), i, 'gold', 2)
        s.px('body', 'front', min(7, i * 7 // 9 + 1), i, 'gold', 1)
        s.px('body', 'back', 7 - min(7, i * 7 // 9), i, 'gold', 1)
    s.fill('jacket', 'navy', y0=9)
    s.belt('leather', 'gold', 8)
    s.both('leg', 'navy')
    s.boots('steel', 6)
    s.both('arm', 'navy')
    s.both('sleeve', 'steel', y1=4)
    s.both('arm', 'leather', y0=8)
    return s


def guard():
    """The watch: a kettle hat, a quilted coat in green and cream."""
    s = Skin(17)
    s.head('skin', 'hair_br', '#4a3322', (2, 1, 1, 1, 1, 1, 1, 2))
    s.fill('hat', 'steel', y1=2)
    s.fill('body', 'cream')
    for y in range(12):
        for x in range(4):
            s.px('body', 'front', x, y, 'green', 2 if x < 2 else 1)
            s.px('body', 'back', 7 - x, y, 'green', 1)
    s.fill('body', 'green', faces=('right',))
    s.belt('leather', 'steel')
    s.both('leg', 'dsteel')
    s.boots('leather', 7)
    s.fill('rarm', 'green')
    s.fill('larm', 'cream')
    s.both('arm', 'leather', y0=8)
    return s


def pim():
    """The lookout: young, freckles, a green hood."""
    s = Skin(18)
    s.head('pale', 'hair_red', '#3a5c86', (3, 3, 2, 2, 1, 2, 2, 3), mouth='#a4564c')
    for x in (1, 6):
        s.px('head', 'front', x, 5, '#b97a5c')
    s.fill('hat', 'green', y1=0)
    s.fill('hat', 'green', faces=('right', 'left', 'back'))
    s.fill('body', 'leather')
    s.fill('jacket', 'green', y1=5, faces=('right', 'left', 'back'))
    for x in range(8):
        for y in range(2):
            s.px('jacket', 'front', x, y, 'green', 2)
    for i in range(10):
        s.px('body', 'front', min(7, i), 2 + i, 'black', 1)
    s.belt('black', 'steel')
    s.both('leg', 'moss')
    s.boots('leather', 7)
    sleeves(s, 'cream', 'pale')
    return s


def hilda():
    """The smith: dark hair in a red cloth, bare arms, a heavy apron."""
    s = Skin(19)
    s.head('tan', 'hair_bl', '#4a3322', (2, 2, 1, 1, 1, 1, 2, 2), mouth='#8f4a3c')
    s.fill('hat', 'red', y1=1)
    s.px('head', 'front', 6, 6, 'black', 1)  # soot
    s.px('head', 'front', 5, 7, 'black', 1)
    s.fill('body', 'rag')
    apron(s, 'leather', 2)
    s.both('leg', 'black')
    s.boots('black', 8)
    s.both('arm', 'tan')
    s.both('arm', 'rag', y1=1)
    s.both('sleeve', 'leather', y0=7, y1=11)
    return s


def anwen():
    """The healer of the chapel: a white hood and robe, sky blue trim."""
    s = Skin(20)
    s.head('pale', 'hair_blond', '#3d6f8f', (2, 2, 1, 1, 1, 1, 2, 2), mouth='#b35c50')
    s.fill('hat', 'white', y1=0)
    s.fill('hat', 'white', faces=('right', 'left', 'back'))
    for x in range(8):
        s.px('hat', 'front', x, 1, 'sky', 1)
    s.fill('body', 'white')
    s.both('leg', 'white')
    dress(s, 'white', 11)
    for y in range(12):
        s.px('jacket', 'front', 3, y, 'sky', 2)
        s.px('jacket', 'front', 4, y, 'sky', 1)
    for x in (2, 5):
        s.px('jacket', 'front', x, 3, 'sky', 2)
    s.belt('sky', 'gold')
    for leg in ('rpants', 'lpants'):
        for face in ('right', 'front', 'left', 'back'):
            for x in range(4):
                s.px(leg, face, x, 11, 'sky', 1)
    sleeves(s, 'white', 'pale', 10)
    for arm in ('rarm', 'larm'):
        for face in ('right', 'front', 'left', 'back'):
            for x in range(4):
                s.px(arm, face, x, 9, 'sky', 1)
    return s


def bryn():
    """The sellsword: short black hair, war paint, teal cloak over leather."""
    s = Skin(21)
    s.head('dark', 'hair_bl', '#2a7069', (2, 1, 1, 1, 1, 1, 3, 4), mouth='#4b2418')
    for x in (0, 1, 2, 5, 6, 7):
        s.px('head', 'front', x, 5, 'teal', 2)
    s.fill('body', 'leather')
    s.fill('jacket', 'teal', y1=2)
    s.fill('jacket', 'teal', faces=('back',))
    for i in range(8):
        s.px('body', 'front', i, 3 + i // 2, 'dsteel', 2)
    s.belt('black', 'steel')
    s.both('leg', 'black')
    s.boots('leather', 7)
    s.both('arm', 'dark')
    s.fill('rsleeve', 'dsteel', y1=4)
    s.both('arm', 'leather', y0=7, y1=10)
    return s


def fenn():
    """The bard: half purple, half yellow, a feather on the hat."""
    s = Skin(22)
    s.head('skin', 'hair_br', '#513270', (3, 2, 2, 1, 1, 1, 2, 3))
    beard(s, 'hair_br', ['........', '........', '...bb...'])
    s.fill('hat', 'purple', y1=1)
    for y in range(4):
        s.px('hat', 'left', 5, 3 - y, 'red', 2)
    for y in range(12):
        for x in range(8):
            for face in ('front', 'back'):
                s.px('body', face, x, y, 'purple' if (x < 4) == (face == 'front') else 'straw', 1 + (x % 3 == 0))
    s.fill('body', 'purple', faces=('right',))
    s.fill('body', 'straw', faces=('left',))
    for x in range(8):
        s.px('jacket', 'front', x, 0, 'white', 2)
    s.belt('leather', 'gold')
    s.fill('rleg', 'straw')
    s.fill('lleg', 'purple')
    s.boots('brown', 9)
    s.fill('rarm', 'purple')
    s.fill('larm', 'straw')
    s.both('arm', 'skin', y0=10)
    return s


def tobin():
    """Rings the bell: an old man with a white beard in a brown habit."""
    s = Skin(23)
    s.head('pale', 'white', '#3d6f8f', (1, 0, 0, 0, 0, 0, 0, 1), back=6)
    beard(s, 'white', ['b......b', 'bblllbbb', 'bbbbbbbb'])
    s.fill('body', 'brown')
    for y in range(4):
        for x in range(2, 6):
            s.px('jacket', 'front', x, y, 'white', 2 if x < 4 else 1)
    s.belt('bone', 'bone', 8)
    s.both('leg', 'brown')
    s.boots('leather', 10)
    dress(s, 'brown', 10)
    sleeves(s, 'brown', 'pale', 10)
    return s


def goblin_face(s, skin, eye, art):
    s.fill('head', skin)
    s.rows('head', 'front', 0, 0, art, {'d': (skin, 0), 'l': (skin, 2), 'y': eye, 'p': '#2a0d06', 'k': '#26180f',
                                       'w': ('bone', 2), 's': 'red'})
    for face, xs in (('right', (1, 2, 3, 4)), ('left', (3, 4, 5, 6))):
        for x in xs:
            for y in (3, 4, 5):
                s.px('hat', face, x, y, '#b8785a' if y == 4 and x in xs[1:3] else skin, 2)


def scout():
    """A goblin with a hood of rags and a stolen green scarf."""
    s = Skin(24)
    goblin_face(s, 'goblin', '#f2d13c', ['........', '........', '.dd..dd.', 'dyyddyyd', '.ypddpy.', '...dd...',
                                         '.kkkkkk.', '..w..w..'])
    s.fill('hat', 'moss', y1=1)
    s.fill('hat', 'moss', faces=('back',))
    s.fill('body', 'rag')
    s.fill('jacket', 'moss', y1=1)
    s.belt('leather', 'bone')
    for x, y in ((2, 5), (5, 4), (4, 7), (6, 10)):
        s.px('body', 'front', x, y, 'leather', 0)
    s.both('leg', 'rag', y1=6)
    s.both('leg', 'goblin', y0=7)
    s.both('leg', 'leather', y0=10)
    s.both('arm', 'goblin')
    s.both('arm', 'rag', y1=2)
    return s


def raider():
    """A goblin with a pot for a helmet and a plate on the chest."""
    s = Skin(25)
    goblin_face(s, 'goblin', '#f2933c', ['........', '........', 'dd....dd', 'dyyddyyd', '.pyddyp.', '..dddd..',
                                         'dkwkkwkd', '.dddddd.'])
    s.fill('hat', 'dsteel', y1=2)
    s.fill('body', 'leather')
    for y in range(1, 7):
        for x in range(1, 7):
            s.px('jacket', 'front', x, y, 'dsteel', 2 if x < 3 else 0 if y == 6 else 1)
    s.belt('black', 'bone')
    s.both('leg', 'brown', y1=6)
    s.both('leg', 'goblin', y0=7)
    s.both('leg', 'black', y0=9)
    s.both('arm', 'goblin')
    s.both('sleeve', 'dsteel', y1=2)
    s.both('arm', 'leather', y0=7, y1=9)
    return s


def chief():
    """Chief Grub: older and yellower, war paint, a cloak of fur and somebody's gold chain."""
    s = Skin(26)
    goblin_face(s, 'chief', '#ff5a36', ['s.....s.', '.s...s..', 'ddd..ddd', 'dyyddyyd', 'sypddpys', 's.dddd.s',
                                        'kkwkkwkk', '.wddddw.'])
    s.fill('hat', 'gold', y0=0, y1=0, faces=('right', 'front', 'left', 'back'))
    for face in ('right', 'front', 'left', 'back'):
        for x in range(0, 8, 2):
            s.px('hat', face, x, 1, 'gold', 2)
    s.fill('body', 'chief')
    s.fill('jacket', 'brown', y1=2)
    s.fill('jacket', 'brown', faces=('back',))
    for x, y in ((1, 3), (2, 4), (3, 5), (4, 5), (5, 4), (6, 3)):
        s.px('jacket', 'front', x, y, 'gold', 2)
    for y in range(3, 9):
        s.px('body', 'front', 1 + y % 2, y, 'red', 1)
        s.px('body', 'front', 6 - y % 2, y, 'red', 1)
    s.belt('black', 'gold', 9)
    s.both('leg', 'red', y1=5)
    s.both('leg', 'chief', y0=6)
    s.both('leg', 'black', y0=9)
    s.both('arm', 'chief')
    s.both('sleeve', 'brown', y1=3)
    s.both('arm', 'gold', y0=8, y1=8)
    return s


SKINS = {f.__name__: f for f in (maren, odo, wat, tilda, jory, rowan, guard, pim, hilda, anwen, bryn, fenn, tobin,
                                 scout, raider, chief)}


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new('RGBA', (8 * 40, 2 * 36), (120, 150, 110, 255))
    for i, (name, draw) in enumerate(SKINS.items()):
        image = draw().img
        image.save(os.path.join(OUT, name + '.png'))
        for k, back in enumerate((False, True)):
            view = figure(image, back)
            sheet.paste(view, (i % 8 * 40 + 2 + k * 18, i // 8 * 36 + 2), view)
    if len(sys.argv) > 1:
        sheet.resize((sheet.width * 5, sheet.height * 5), Image.NEAREST).save(sys.argv[1])
