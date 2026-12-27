"""Draws the skins of the people of Sorrelwick, once for the spring and once for the winter, and of the Stilled.

Run: python3 tools/item_art/sorrelwick_skins.py [preview.png]
"""
import os
import sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from PIL import Image

from karrowmoor_skins import coat, straps
from larkhill_skins import apron, beard, dress, shawl, sleeves
from merrowhaven_skins import SIDES, band
from npc_skins import RAMP, Skin, figure

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources', 'data',
                   'storynpcs', 'zones', 'frozen_village', 'skins', 'sorrelwick')

RAMP.update({
    'sorrel': ('#7a3a22', '#a4552f', '#c97844'), 'leaf': ('#3c5a2a', '#55793a', '#749a50'),
    'sky': ('#44688c', '#6890b4', '#93b7d4'), 'rose': ('#93415a', '#bd6480', '#dd90a6'),
    'frost': ('#7fa3bd', '#a9c8da', '#d4e8f0'), 'ice': ('#3f78a8', '#69a8d4', '#a8dcf2'),
    'fur': ('#8d8172', '#b3a794', '#d6ccba'), 'wool': ('#555a66', '#737987', '#969cab'),
    'night': ('#161c2c', '#222b42', '#334060'), 'straw': ('#a8803a', '#cfa656', '#ecca7e'),
})


def flower(s, x, y, petal='white'):
    for dx, dy in ((0, -1), (-1, 0), (1, 0), (0, 1)):
        s.px('jacket', 'front', x + dx, y + dy, petal, 2)
    s.px('jacket', 'front', x, y, 'gold', 2)


def sunniva():
    """The reeve: silver braid, a coat in the red of sorrel, the flower of the village on a chain."""
    s = Skin(71)
    s.head('pale', 'hair_gray', '#4c6a4a', (3, 2, 1, 1, 1, 2, 2, 3), mouth='#a4564c')
    s.fill('hat', 'hair_gray', y0=2, y1=7, faces=('back',))
    s.fill('body', 'cream')
    coat(s, 'sorrel')
    flower(s, 4, 4)
    s.belt('leather', 'gold', 8)
    s.both('leg', 'brown')
    s.boots('leather', 8)
    dress(s, 'sorrel', 6)
    sleeves(s, 'sorrel', 'pale', 10)
    band(s, 'rarm', 9, 'gold')
    band(s, 'larm', 9, 'gold')
    return s


def dorrit():
    """The innkeeper: round and rosy, a green headscarf, sleeves rolled up."""
    s = Skin(72)
    s.head('skin', 'hair_red', '#3b5f3a', (3, 2, 2, 1, 1, 2, 2, 3), mouth='#a4564c')
    for x in (1, 6):
        s.px('head', 'front', x, 5, '#dd8f74')
    s.fill('hat', 'leaf', y1=1, faces=('top', *SIDES))
    s.fill('hat', 'leaf', y0=2, y1=3, faces=('back',))
    s.fill('body', 'straw')
    apron(s, 'cream', 3)
    s.both('leg', 'leaf')
    s.boots('leather', 10)
    dress(s, 'leaf', 10)
    sleeves(s, 'straw', 'skin', 5)
    return s


def ansgar():
    """The clockmaker: thin, a lens pushed up on the forehead, a waistcoat with a chain. He sleeps badly."""
    s = Skin(73)
    s.head('pale', 'hair_br', '#4a6078', (3, 2, 2, 2, 1, 1, 2, 3), mouth='#8a5a4e')
    for x in (2, 5):
        s.px('head', 'front', x, 5, '#a98a86')
    band(s, 'hat', 1, 'leather', 1)
    s.px('hat', 'front', 5, 1, 'gold', 2)
    s.px('hat', 'front', 5, 2, 'gold', 1)
    s.px('hat', 'front', 6, 1, 'ice', 2)
    s.px('hat', 'front', 6, 2, 'ice', 1)
    beard(s, 'hair_br', ['........', '........', '..bbbb..'])
    s.fill('body', 'white')
    coat(s, 'night', 3)
    for x, y in ((2, 5), (3, 6), (4, 6), (5, 5)):
        s.px('jacket', 'front', x, y, 'gold', 2)
    s.belt('black', 'gold', 9)
    s.both('leg', 'wool')
    s.boots('black', 9)
    sleeves(s, 'white', 'pale', 9)
    return s


def linnea(asleep=False):
    """Hair like straw, a dress like the first day without a coat."""
    s = Skin(74)
    s.head('pale', 'hair_blond', '#3a7a9c', (3, 3, 2, 1, 1, 2, 3, 3), mouth='#c0606a')
    s.fill('hat', 'hair_blond', y0=1, y1=7, faces=('back',))
    s.fill('hat', 'hair_blond', y0=2, y1=5, faces=('right', 'left'))
    for x in (1, 3, 4, 6):
        s.px('hat', 'front', x, 0, 'rose' if x % 3 else 'white', 2)
    s.fill('body', 'sky')
    shawl(s, 'white', 3)
    s.belt('white', 'rose', 7)
    s.both('leg', 'sky')
    s.boots('leather', 11)
    dress(s, 'sky', 10)
    sleeves(s, 'sky', 'pale', 6)
    if asleep:
        for x in (1, 2, 5, 6):
            s.px('head', 'front', x, 4, 'frost', 0)
        for part in ('head', 'body', 'rarm', 'larm', 'jacket', 'hat', 'rpants', 'lpants'):
            for face in ('front', 'right', 'left', 'top'):
                for x in range(8):
                    for y in range(12):
                        if s.rnd.random() < 0.16 and not (part == 'hat' and face == 'front'):
                            s.px(part, face, x, y, 'frost', s.rnd.choice((1, 2)))
        s.px('head', 'front', 3, 6, '#8fa9c4')
        s.px('head', 'front', 4, 6, '#8fa9c4')
    return s


def linnea_asleep():
    return linnea(True)


def odalric():
    """The bell ringer: deaf on one side, a white beard, a rope for a belt."""
    s = Skin(75)
    s.head('tan', 'white', '#4a3322', (1, 0, 0, 0, 0, 0, 0, 1), brow='white', back=5)
    beard(s, 'white', ['b......b', 'bblllllb', 'bbbllbbb'])
    for y, xs in ((0, range(1, 7)), (1, range(2, 6)), (2, (3, 4))):
        for x in xs:
            s.px('jacket', 'front', x, y, 'white', 2 if x < 4 else 1)
    s.fill('body', 'wine')
    for x, y in ((2, 7), (5, 6)):
        s.px('body', 'front', x, y, 'straw', 1)
    s.belt('straw', 'straw', 8)
    s.px('jacket', 'front', 2, 9, 'straw', 2)
    s.px('jacket', 'front', 2, 10, 'straw', 1)
    s.both('leg', 'brown')
    s.boots('black', 9)
    dress(s, 'wine', 2)
    sleeves(s, 'wine', 'tan', 8)
    return s


def yrsa():
    """The herbalist: dark braids, bundles of green at the belt, ink on the cheeks like leaves."""
    s = Skin(76)
    s.head('dark', 'hair_bl', '#3b5f3a', (3, 2, 1, 1, 1, 1, 2, 3), mouth='#7a3527')
    for x, y in ((0, 5), (1, 6), (7, 5), (6, 6)):
        s.px('head', 'front', x, y, 'leaf', 1)
    for y in range(3, 8):
        s.px('hat', 'front', 0, y, 'hair_bl', y % 2 + 1)
        s.px('hat', 'front', 7, y, 'hair_bl', y % 2)
    s.fill('body', 'leaf')
    shawl(s, 'straw', 4)
    s.belt('leather', 'gold', 8)
    for x, m in ((1, 'leaf'), (2, 'rose'), (5, 'leaf'), (6, 'purple')):
        s.px('jacket', 'front', x, 9, m, 2)
        s.px('jacket', 'front', x, 10, 'leaf', 0)
    s.both('leg', 'leaf')
    s.boots('leather', 9)
    dress(s, 'leaf', 8)
    sleeves(s, 'leaf', 'dark', 7)
    return s


def elsie():
    """Six years old: two red braids, a front tooth missing, a yellow dress."""
    s = Skin(77)
    s.head('pale', 'hair_red', '#3b7a4a', (3, 3, 3, 2, 2, 3, 3, 3), mouth='#c0606a')
    for x in (1, 6):
        s.px('head', 'front', x, 5, '#e59a84')
    s.px('head', 'front', 3, 6, '#ffffff')
    for y in range(2, 8):
        s.px('hat', 'right', 1, y, 'hair_red', y % 2 + 1)
        s.px('hat', 'left', 6, y, 'hair_red', y % 2 + 1)
    s.fill('body', 'oil')
    apron(s, 'white', 4)
    s.both('leg', 'pale')
    s.both('leg', 'white', y0=6)
    s.boots('sorrel', 10)
    dress(s, 'oil', 4)
    sleeves(s, 'oil', 'pale', 4)
    return s


def harl():
    """The hunter: a gray wolf on the shoulders, a scar that he does not explain."""
    s = Skin(78)
    s.head('tan', 'hair_br', '#5a4a2a', (3, 2, 2, 1, 1, 2, 2, 3))
    beard(s, 'hair_br', ['b......b', 'bbb..bbb', 'bbbbbbbb'])
    for x, y in ((5, 2), (5, 5), (6, 6)):
        s.px('head', 'front', x, y, '#8f4a3c')
    s.fill('body', 'leather')
    s.fill('jacket', 'hair_gray', y1=3, faces=('right', 'left', 'back', 'front'))
    for x in (3, 4):
        for y in range(4):
            s.px('jacket', 'front', x, y, 'leather', 0)
    for i in range(4, 11):
        s.px('jacket', 'front', i - 3, i, 'black', 2)
    s.belt('black', 'steel', 9)
    s.both('leg', 'moss')
    s.boots('leather', 7)
    s.both('arm', 'leather')
    s.both('sleeve', 'hair_gray', y1=2)
    s.both('arm', 'tan', y0=9)
    return s


def kester():
    """The night watchman: young, a cap pulled down, a whistle, a coat too long for him."""
    s = Skin(79)
    s.head('dark', 'hair_bl', '#2b1a10', (2, 2, 2, 2, 2, 2, 2, 2), mouth='#6b2f24')
    s.fill('hat', 'night', y1=1, faces=('top', *SIDES))
    for x in range(1, 7):
        s.px('hat', 'front', x, 2, 'black', 1)
    s.px('hat', 'front', 3, 1, 'gold', 2)
    s.fill('body', 'wool')
    coat(s, 'night', 3)
    for y in (2, 4, 6):
        s.px('jacket', 'front', 2, y, 'gold', 2)
        s.px('jacket', 'front', 5, y, 'gold', 1)
    s.px('jacket', 'front', 3, 3, 'steel', 2)
    s.belt('leather', 'steel', 8)
    s.both('leg', 'dsteel')
    s.boots('black', 7)
    dress(s, 'night', 4)
    sleeves(s, 'night', 'dark', 10)
    return s


def bettany():
    """The farmer: Elsie's mother, the same red hair under a hat of straw."""
    s = Skin(80)
    s.head('pale', 'hair_red', '#3b7a4a', (3, 3, 2, 2, 1, 2, 3, 3), mouth='#a4564c')
    s.fill('hat', 'straw', y1=1, faces=('top', *SIDES))
    band(s, 'hat', 1, 'sorrel')
    s.fill('hat', 'hair_red', y0=2, y1=6, faces=('back',))
    s.fill('body', 'white')
    straps(s, 'sky')
    for y in range(5, 12):
        for x in range(1, 7):
            s.px('jacket', 'front', x, y, 'sky', 2 if x < 3 else 1)
    s.both('leg', 'sky')
    s.boots('leather', 8)
    sleeves(s, 'white', 'pale', 6)
    return s


def lubin():
    """The peddler: a hat with a feather, a coat with more pockets than anybody needs."""
    s = Skin(81)
    s.head('tan', 'hair_bl', '#5a4a2a', (2, 1, 1, 1, 1, 1, 1, 2))
    beard(s, 'hair_bl', ['........', 'b.bbbb.b', '........'])
    s.fill('hat', 'leaf', y1=1, faces=('top', *SIDES))
    band(s, 'hat', 2, 'leaf', 0)
    for y in range(3):
        s.px('hat', 'left', 5 - y, y, 'red', 2 - y % 2)
    s.fill('body', 'cream')
    coat(s, 'sorrel')
    for x, y in ((1, 5), (6, 5), (1, 8), (6, 8)):
        s.px('jacket', 'front', x, y, 'gold', 1)
    s.belt('leather', 'gold', 10)
    s.both('leg', 'moss')
    s.boots('leather', 8)
    sleeves(s, 'sorrel', 'tan', 9)
    return s


def in_winter(draw):
    """The same person in what they have worn for seven years: a hood with fur, a scarf, mittens."""
    def cold():
        s = draw()
        cloth = {'sunniva': 'sorrel', 'ansgar': 'night', 'odalric': 'wine', 'yrsa': 'leaf', 'elsie': 'rose', 'harl': 'moss',
                 'kester': 'night', 'bettany': 'sky'}[draw.__name__]
        for face in ('top', 'right', 'left', 'back'):
            s.fill('hat', cloth, faces=(face,))
        for x in range(8):
            s.px('hat', 'front', x, 0, 'fur', 2 if x % 2 else 1)
        for y in range(1, 8):
            s.px('hat', 'front', 0, y, 'fur', 1 + y % 2)
            s.px('hat', 'front', 7, y, 'fur', y % 2)
            for face, x in (('right', 7), ('left', 0)):
                s.px('hat', face, x, y, 'fur', 1)
        scarf = 'wool' if cloth != 'wool' else 'cream'
        for y in (0, 1):
            band(s, 'jacket', y, scarf, 2 - y)
        for y in range(2, 7):
            s.px('jacket', 'front', 5, y, scarf, 1 + y % 2)
            s.px('jacket', 'front', 6, y, scarf, y % 2)
        s.both('sleeve', cloth, y1=8)
        for arm in ('rsleeve', 'lsleeve'):
            band(s, arm, 8, 'fur', 1)
        s.both('arm', scarf, y0=9)
        s.boots('leather', 7)
        for leg in ('rpants', 'lpants'):
            band(s, leg, 7, 'fur', 1)
        return s
    cold.__name__ = draw.__name__ + '_in_winter'
    return cold


def still_face(s):
    s.fill('head', 'frost')
    for x in (1, 2, 5, 6):
        s.px('head', 'front', x, 4, 'ice', 2 if x in (2, 5) else 1)
        s.px('head', 'front', x, 3, 'ice', 0)
    for x in (2, 3, 4, 5):
        s.px('head', 'front', x, 6, 'wool', 0)


def rime(s, spots, part='jacket', face='front'):
    for i, (x, y) in enumerate(spots):
        s.px(part, face, x, y, 'ice' if i % 3 == 0 else 'frost', 2)


def stilled():
    """Somebody who walked out into the snow and did not come back: a coat, frozen stiff."""
    s = Skin(82)
    still_face(s)
    s.fill('hat', 'wool', y1=1, faces=('top', *SIDES))
    band(s, 'hat', 2, 'frost', 2)
    s.fill('hat', 'wool', y0=3, y1=6, faces=('right', 'left', 'back'))
    s.fill('body', 'frost')
    coat(s, 'wool')
    rime(s, ((0, 0), (1, 1), (7, 0), (6, 2), (0, 4), (1, 9), (6, 8), (7, 10), (0, 11)))
    rime(s, ((1, 0), (3, 1), (5, 0), (6, 3), (2, 6), (4, 9)), face='back')
    s.belt('leather', 'ice', 8)
    s.both('leg', 'slate')
    s.boots('frost', 9)
    s.both('arm', 'wool')
    s.both('arm', 'frost', y0=8)
    return s


def stilled_archer():
    """One of the hunters who went to look for the others."""
    s = Skin(83)
    still_face(s)
    s.fill('hat', 'rag', faces=('top', 'right', 'left', 'back'))
    for x in range(8):
        s.px('hat', 'front', x, 0, 'fur', 2)
    for y in range(1, 8):
        s.px('hat', 'front', 0, y, 'fur', 1)
        s.px('hat', 'front', 7, y, 'fur', 0)
    s.fill('body', 'leather')
    shawl(s, 'fur', 4)
    rime(s, ((0, 3), (7, 2), (2, 7), (5, 9), (3, 5), (6, 6)))
    for i in range(7):
        s.px('jacket', 'back', i, 4 + i // 2, 'black', 2)
    s.belt('black', 'ice', 9)
    s.both('leg', 'moss')
    s.boots('frost', 9)
    s.both('arm', 'leather')
    s.both('arm', 'frost', y0=8)
    return s


def isbrand():
    """The winter that stayed: a crown of ice, a beard of icicles, a coat of night with stars of rime."""
    s = Skin(84)
    s.fill('head', 'frost')
    for x in (1, 2, 5, 6):
        s.px('head', 'front', x, 4, 'white', 2)
        s.px('head', 'front', x, 3, 'night', 0)
        s.px('head', 'front', x, 5, 'ice', 0)
    beard(s, 'ice', ['l......l', 'lb.bb.bl', 'lblblblb'])
    for face in ('front', 'right', 'left', 'back'):
        for x in range(8):
            for y in range(3):
                if y == 2 or x % 2 == 0 and y == 1 or x % 4 == 0:
                    s.px('hat', face, x, y, 'ice', 2 if y < 2 else 1)
    s.fill('body', 'night')
    s.fill('jacket', 'night', faces=('right', 'left', 'back'))
    for y in range(12):
        for x in (0, 1, 6, 7):
            s.px('jacket', 'front', x, y, 'fur' if x in (1, 6) else 'night', 2)
    for y, xs in ((0, range(2, 6)), (1, (2, 3, 4, 5)), (2, (3, 4)), (3, (3,)), (4, (4,))):
        for x in xs:
            s.px('jacket', 'front', x, y, 'ice', 2 - (x + y) % 2)
    rime(s, ((1, 2), (4, 4), (6, 7), (2, 9), (5, 10), (3, 6)), face='back')
    s.belt('ice', 'white', 8)
    s.both('leg', 'night')
    s.boots('frost', 9)
    dress(s, 'night', 8)
    for leg in ('rpants', 'lpants'):
        band(s, leg, 8, 'fur', 2)
        rime(s, ((1, 3), (2, 6)), leg)
    s.both('arm', 'night')
    s.both('sleeve', 'fur', y1=1)
    s.both('arm', 'ice', y0=8)
    return s


COLD = [in_winter(f) for f in (sunniva, ansgar, odalric, yrsa, elsie, harl, kester, bettany)]
SKINS = {f.__name__: f for f in (sunniva, dorrit, ansgar, linnea, odalric, yrsa, elsie, harl, kester, bettany, lubin, *COLD,
                                 linnea_asleep, stilled, stilled_archer, isbrand)}


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new('RGBA', (8 * 40, 3 * 36), (120, 150, 110, 255))
    for i, (name, draw) in enumerate(SKINS.items()):
        image = draw().img
        image.save(os.path.join(OUT, name + '.png'))
        for k, back in enumerate((False, True)):
            view = figure(image, back)
            sheet.paste(view, (i % 8 * 40 + 2 + k * 18, i // 8 * 36 + 2), view)
    if len(sys.argv) > 1:
        sheet.resize((sheet.width * 5, sheet.height * 5), Image.NEAREST).save(sys.argv[1])
