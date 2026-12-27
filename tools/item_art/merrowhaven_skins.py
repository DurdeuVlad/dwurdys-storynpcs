"""Draws the skins of the people of Merrowhaven, the market town, and of the gang at the toll house.

Run: python3 tools/item_art/merrowhaven_skins.py [preview.png]
"""
import os
import sys
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from PIL import Image

from larkhill_skins import apron, beard, dress, shawl, sleeves
from npc_skins import RAMP, Skin, figure

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources', 'data',
                   'storynpcs', 'zones', 'market_town', 'skins', 'merrowhaven')

RAMP.update({
    'sea': ('#16405e', '#1f5a80', '#3079a3'), 'oil': ('#a8821c', '#d3a82b', '#ecc84d'),
    'frost': ('#7fa9c4', '#a8cde2', '#d3ebf7'), 'soot': ('#1f1d1f', '#2e2b2e', '#403c40'),
    'blood': ('#4a1010', '#6e1919', '#912626'), 'sand': ('#a88d63', '#c7ab7c', '#dec698'),
})
SIDES = ('right', 'front', 'left', 'back')


def band(s, part, y, mat, tone=1, faces=SIDES):
    """One row around a part."""
    for face in faces:
        for x in range(8):
            s.px(part, face, x, y, mat, tone)


def isolde():
    """The reeve: black hair with a silver strand, a sea blue coat, a chain of office."""
    s = Skin(31)
    s.head('tan', 'hair_bl', '#4c6a4a', (4, 3, 2, 1, 1, 1, 2, 4), mouth='#8f4a3c')
    for y in range(4):
        s.px('head', 'front', 0, y, 'hair_gray', 2)
    s.fill('hat', 'hair_bl', y0=2, y1=6, faces=('back',))
    s.fill('body', 'cream')
    s.fill('jacket', 'sea', faces=('right', 'left', 'back'))
    for y in range(12):
        for x in (0, 1, 6, 7):
            s.px('jacket', 'front', x, y, 'sea', 2 if x < 2 else 1)
    for x, y in ((1, 1), (2, 2), (3, 3), (4, 3), (5, 2), (6, 1)):
        s.px('jacket', 'front', x, y, 'gold', 2)
    s.px('jacket', 'front', 3, 4, 'gold', 1)
    s.px('jacket', 'front', 4, 4, 'gold', 2)
    s.belt('leather', 'gold', 8)
    s.both('leg', 'dsteel')
    s.boots('leather', 7)
    dress(s, 'sea', 5)
    sleeves(s, 'sea', 'tan', 10)
    band(s, 'rarm', 9, 'gold')
    band(s, 'larm', 9, 'gold')
    return s


def corin():
    """The sergeant at the gate: an iron cap, a scar, the blue and white of the town over mail."""
    s = Skin(32)
    s.head('skin', 'hair_br', '#4a3322', (2, 2, 1, 1, 1, 1, 2, 2))
    beard(s, 'hair_br', ['b......b', 'bb.bb.bb', '.bbbbbb.'])
    s.px('head', 'front', 6, 5, '#8f4a3c')
    s.fill('hat', 'steel', y1=1)
    band(s, 'hat', 2, 'gold')
    s.fill('body', 'dsteel')
    for y in range(12):
        for x in range(1, 7):
            s.px('jacket', 'front', x, y, 'navy' if x < 4 else 'white', 2 if y < 5 else 1)
            s.px('jacket', 'back', x, y, 'white' if x < 4 else 'navy', 1)
    s.belt('leather', 'steel', 8)
    s.both('leg', 'dsteel')
    s.boots('steel', 7)
    s.both('arm', 'dsteel')
    s.both('sleeve', 'steel', y1=3)
    s.both('arm', 'leather', y0=8)
    return s


def nessa():
    """The fisher: a yellow oilskin with a hood, red hair, tall boots."""
    s = Skin(33)
    s.head('pale', 'hair_red', '#2a7069', (3, 3, 2, 2, 2, 2, 3, 3), mouth='#a4564c')
    for x in (1, 6):
        s.px('head', 'front', x, 5, '#b97a5c')
    s.fill('hat', 'oil', y1=1)
    s.fill('hat', 'oil', faces=('right', 'left', 'back'))
    s.fill('body', 'oil')
    for y in range(1, 11, 3):
        s.px('body', 'front', 3, y, 'brown', 1)
        s.px('body', 'front', 4, y, 'brown', 0)
    s.fill('jacket', 'oil', y0=10)
    s.both('leg', 'navy')
    s.boots('soot', 5)
    sleeves(s, 'oil', 'pale', 10)
    return s


def garrick():
    """The cooper: a broad man with a gray beard, a leather apron, a pencil behind the ear."""
    s = Skin(34)
    s.head('dark', 'hair_gray', '#2b1a10', (1, 1, 0, 0, 0, 0, 1, 1), mouth='#4b2418', back=6)
    beard(s, 'hair_gray', ['b......b', 'bblllbbb', 'bbbbbbbb'])
    s.px('hat', 'left', 2, 3, 'straw', 2)
    s.px('hat', 'left', 3, 3, 'straw', 2)
    s.fill('body', 'moss')
    apron(s, 'leather', 2)
    s.px('jacket', 'front', 4, 7, 'steel', 2)
    s.both('leg', 'brown')
    s.boots('black', 9)
    sleeves(s, 'moss', 'dark', 4)
    return s


def wenna():
    """The innkeeper: blond braids, a red bodice, a white apron."""
    s = Skin(35)
    s.head('pale', 'hair_blond', '#3a5c86', (3, 2, 2, 1, 1, 2, 2, 3), mouth='#b35c50')
    for y in range(3, 8):
        s.px('hat', 'front', 0, y, 'hair_blond', 2)
        s.px('hat', 'front', 7, y, 'hair_blond', 0)
    for y in range(4):
        s.px('jacket', 'front', 0, y, 'hair_blond', 2 - y % 2)
        s.px('jacket', 'front', 7, y, 'hair_blond', 1 - y % 2)
    s.fill('body', 'white', y1=3)
    s.fill('body', 'red', y0=4)
    s.both('leg', 'red')
    s.boots('brown', 10)
    dress(s, 'red')
    apron(s, 'cream', 6)
    sleeves(s, 'white', 'pale', 6)
    return s


def osric():
    """The peddler: a wide straw hat, a patched coat, a scarf as bright as his goods."""
    s = Skin(36)
    s.head('skin', 'hair_gray', '#4a3322', (2, 1, 1, 0, 0, 1, 1, 2))
    beard(s, 'hair_gray', ['........', 'gbllllb.', '..bbbb..'])
    s.fill('hat', 'straw', y1=1)
    band(s, 'hat', 1, 'orange')
    s.fill('body', 'moss')
    for x, y, mat in ((1, 5, 'orange'), (2, 5, 'orange'), (1, 6, 'orange'), (2, 6, 'orange'), (5, 8, 'sky'), (6, 8, 'sky'),
                      (5, 9, 'sky'), (6, 9, 'sky')):
        s.px('body', 'front', x, y, mat, 1)
    for x in range(8):
        s.px('jacket', 'front', x, 0, 'orange', 2)
        s.px('jacket', 'front', x, 1, 'orange', 1)
    for y in range(2, 6):
        s.px('jacket', 'front', 5, y, 'orange', 1 + y % 2)
    s.fill('jacket', 'orange', y1=1, faces=('right', 'left', 'back'))
    s.fill('jacket', 'leather', y0=3, y1=9, faces=('back',))  # his pack
    s.belt('leather', 'steel')
    s.both('leg', 'rag')
    s.boots('leather', 8)
    sleeves(s, 'moss', 'skin', 9)
    return s


def maud():
    """The harbour master: white hair, a captain's cap, a navy coat with brass buttons."""
    s = Skin(37)
    s.head('dark', 'white', '#2b1a10', (2, 1, 1, 1, 1, 1, 1, 2), mouth='#4b2418')
    s.fill('hat', 'white', y1=0)
    band(s, 'hat', 1, 'navy', 1)
    s.px('hat', 'front', 3, 1, 'gold', 2)
    s.px('hat', 'front', 4, 1, 'gold', 1)
    for x in range(1, 7):
        s.px('hat', 'front', x, 2, 'black', 1)
    s.fill('body', 'navy')
    s.fill('jacket', 'navy', y0=9)
    for y in range(1, 9, 2):
        s.px('body', 'front', 2, y, 'gold', 2)
        s.px('body', 'front', 5, y, 'gold', 1)
    s.px('body', 'front', 3, 0, 'white', 2)
    s.px('body', 'front', 4, 0, 'white', 1)
    s.both('leg', 'dsteel')
    s.boots('black', 8)
    sleeves(s, 'navy', 'dark', 10)
    for y in (8, 9):
        band(s, 'rarm', y, 'gold', y - 8)
        band(s, 'larm', y, 'gold', y - 8)
    return s


def piers():
    """The chronicler: spectacles, ink on the cuffs, a plum robe."""
    s = Skin(38)
    s.head('pale', 'hair_br', '#4c6a4a', (3, 3, 2, 2, 2, 3, 3, 4))
    for x in (0, 1, 2, 5, 6, 7):
        s.px('hat', 'front', x, 5, 'gold', 1)
    for x in (3, 4):
        s.px('hat', 'front', x, 4, 'gold', 2)
    s.fill('body', 'wine')
    shawl(s, 'purple', 4)
    s.belt('leather', 'gold', 8)
    s.both('leg', 'wine')
    s.boots('leather', 11)
    dress(s, 'wine', 10)
    sleeves(s, 'wine', 'pale', 10)
    for arm in ('rarm', 'larm'):
        band(s, arm, 9, 'cream')
        s.px(arm, 'front', 1, 9, 'black', 1)
        s.px(arm, 'front', 2, 10, 'black', 1)
    return s


def tally():
    """The clerk of the board: a green vest, rolled sleeves, a quill in the hair."""
    s = Skin(39)
    s.head('tan', 'hair_bl', '#4a3322', (3, 2, 2, 2, 1, 1, 2, 3), mouth='#8f4a3c')
    s.fill('hat', 'hair_bl', y1=1, faces=('top', 'back'))
    for y in range(4):
        s.px('hat', 'right', 3, 3 - y, 'white', 2)
    s.fill('body', 'white')
    for y in range(10):
        for x in (0, 1, 2, 5, 6, 7):
            s.px('jacket', 'front', x, y, 'green', 2 if x < 3 else 1)
    s.fill('jacket', 'green', y1=9, faces=('right', 'left', 'back'))
    s.belt('leather', 'gold', 10)
    s.both('leg', 'brown')
    s.boots('leather', 9)
    sleeves(s, 'white', 'tan', 5)
    return s


def runa():
    """The smith: a red braid, a scorched apron over bare shoulders, thick gloves."""
    s = Skin(40)
    s.head('skin', 'hair_red', '#3b5f3a', (3, 2, 1, 1, 1, 1, 2, 3), mouth='#a4564c')
    band(s, 'hat', 1, 'soot')
    s.px('head', 'front', 5, 5, 'black', 1)
    for y in range(6):
        s.px('jacket', 'back', 3, y, 'hair_red', 2 - y % 2)
        s.px('jacket', 'back', 4, y, 'hair_red', 1 - y % 2)
    s.fill('body', 'cream')
    apron(s, 'soot', 2)
    for x, y in ((2, 6), (5, 8), (3, 10)):
        s.px('jacket', 'front', x, y, 'orange', 1)
    s.both('leg', 'rag')
    s.boots('black', 8)
    s.both('arm', 'skin')
    s.both('arm', 'cream', y1=0)
    s.both('sleeve', 'leather', y0=7)
    return s


def aldous():
    """The healer: a shaved head, an undyed robe, a green sash with pouches of herbs."""
    s = Skin(41)
    s.head('dark', 'hair_bl', '#2b1a10', (0, 0, 0, 0, 0, 0, 0, 0), mouth='#4b2418', back=4)
    s.fill('head', 'dark', faces=('top',))
    s.fill('body', 'sand')
    for i in range(9):
        s.px('jacket', 'front', min(7, i), 1 + i, 'green', 2)
        s.px('jacket', 'front', min(7, i + 1), 1 + i, 'green', 1)
        s.px('jacket', 'back', 7 - min(7, i), 1 + i, 'green', 1)
    s.belt('bone', 'bone')
    for x in (1, 6):
        s.px('jacket', 'front', x, 10, 'leather', 2)
        s.px('jacket', 'front', x, 11, 'leather', 1)
    s.both('leg', 'sand')
    s.boots('leather', 11)
    dress(s, 'sand', 10)
    sleeves(s, 'sand', 'dark', 9)
    return s


def zahra():
    """The caravan trader: a turquoise veil, a red coat with gold borders."""
    s = Skin(42)
    s.head('tan', 'hair_bl', '#2a7069', (2, 2, 1, 1, 1, 1, 2, 2), mouth='#8f4a3c')
    s.fill('hat', 'teal', y1=1)
    s.fill('hat', 'teal', faces=('right', 'left', 'back'))
    for x in range(1, 7, 2):
        s.px('hat', 'front', x, 2, 'gold', 2)
    s.fill('body', 'blood')
    for y in range(12):
        s.px('body', 'front', 3, y, 'gold', 2)
        s.px('body', 'front', 4, y, 'gold', 1)
    s.fill('jacket', 'teal', y1=2)
    s.belt('gold', 'steel', 8)
    s.both('leg', 'sand')
    s.boots('leather', 9)
    dress(s, 'blood', 7)
    band(s, 'rpants', 7, 'gold')
    band(s, 'lpants', 7, 'gold')
    sleeves(s, 'blood', 'tan', 10)
    band(s, 'rarm', 9, 'gold')
    band(s, 'larm', 9, 'gold')
    return s


def warden():
    """The winter warden: a coat trimmed with snow, frost in the beard."""
    s = Skin(43)
    s.head('pale', 'white', '#3d6f8f', (2, 1, 1, 0, 0, 1, 1, 2))
    beard(s, 'white', ['bb.bb.bb', 'bbbllbbb', 'bbbbbbbb'])
    s.fill('hat', 'sea', y1=1)
    band(s, 'hat', 2, 'white', 2)
    s.fill('body', 'sea')
    for y in range(12):
        s.px('jacket', 'front', 3, y, 'white', 2)
        s.px('jacket', 'front', 4, y, 'white', 1)
    s.fill('jacket', 'white', y1=1)
    for x, y in ((1, 5), (6, 4), (1, 8), (6, 9)):
        s.px('body', 'front', x, y, 'frost', 2)
    s.belt('leather', 'steel', 8)
    s.both('leg', 'sea')
    s.boots('leather', 9)
    dress(s, 'sea', 6)
    band(s, 'rpants', 6, 'white', 2)
    band(s, 'lpants', 6, 'white', 2)
    sleeves(s, 'sea', 'white', 9)
    return s


def guard():
    """The watch of the town: a kettle hat, blue and white over mail."""
    s = Skin(44)
    s.head('skin', 'hair_bl', '#4a3322', (2, 1, 1, 1, 1, 1, 1, 2))
    s.fill('hat', 'steel', y1=2)
    s.fill('body', 'white')
    for y in range(12):
        for x in range(8):
            if (x < 4) == (y < 6):
                s.px('body', 'front', x, y, 'navy', 2 if x < 4 else 1)
                s.px('body', 'back', 7 - x, y, 'navy', 1)
    s.fill('body', 'navy', faces=('right',))
    s.belt('leather', 'steel')
    s.both('leg', 'dsteel')
    s.boots('leather', 7)
    s.both('arm', 'dsteel')
    s.both('sleeve', 'navy', y1=3)
    s.both('arm', 'leather', y0=8)
    return s


def masked(s, skin, hair, cloth):
    """A face with a cloth over nose and mouth."""
    s.head(skin, hair, '#2b1a10', (3, 2, 2, 1, 1, 2, 2, 3))
    for y in range(5, 8):
        for x in range(8):
            s.px('hat', 'front', x, y, cloth, 2 if x < 3 and y < 7 else 1)
    s.fill('hat', cloth, y0=5, y1=7, faces=('right', 'left', 'back'))


def tollman():
    """Takes coins on the road: a black cloth over the face, a red armband."""
    s = Skin(45)
    masked(s, 'skin', 'hair_br', 'soot')
    s.fill('body', 'leather')
    s.fill('jacket', 'soot', y1=3)
    for i in range(8):
        s.px('body', 'front', i, 3 + i // 2, 'black', 1)
        s.px('body', 'back', i, 6 - i // 2, 'black', 1)
    s.belt('black', 'gold', 9)
    s.both('leg', 'rag')
    s.boots('black', 7)
    s.both('arm', 'soot')
    band(s, 'larm', 3, 'red', 2)
    band(s, 'larm', 4, 'red', 1)
    s.both('arm', 'leather', y0=8)
    return s


def archer():
    """Watches from the wall: a hood in the brown of the woods, a quiver."""
    s = Skin(46)
    masked(s, 'pale', 'hair_red', 'blood')
    s.fill('hat', 'rag', y1=1)
    s.fill('hat', 'rag', y1=4, faces=('right', 'left', 'back'))
    s.fill('body', 'rag')
    for y in range(1, 9):
        s.px('jacket', 'back', 5, y, 'leather', 2)
        s.px('jacket', 'back', 6, y, 'leather', 1)
    s.px('jacket', 'back', 5, 0, 'white', 2)
    s.px('jacket', 'back', 6, 0, 'white', 1)
    for i in range(8):
        s.px('body', 'front', i, 1 + i, 'leather', 2)
    s.belt('leather', 'steel')
    s.both('leg', 'moss')
    s.boots('leather', 7)
    s.both('arm', 'rag')
    s.both('arm', 'pale', y0=10)
    s.fill('lsleeve', 'leather', y0=6, y1=9)
    return s


def brute():
    """Breaks carts: bald, a broken nose, iron on the shoulders."""
    s = Skin(47)
    s.head('tan', 'hair_bl', '#5a4a2a', (0, 0, 0, 0, 0, 0, 0, 0), back=2)
    s.fill('head', 'tan', faces=('top', 'right', 'left', 'back'))
    beard(s, 'hair_bl', ['b......b', 'bbb..bbb', '.bbbbbb.'])
    for x in (1, 2, 3, 4, 5, 6):
        s.px('head', 'front', x, 2, 'tan', 0)
    s.fill('body', 'tan')
    for i in range(12):
        s.px('body', 'front', min(7, i * 7 // 9), i, 'black', 2)
        s.px('body', 'front', 7 - min(7, i * 7 // 9), i, 'black', 1)
        s.px('body', 'back', 7 - min(7, i * 7 // 9), i, 'black', 1)
    s.fill('jacket', 'dsteel', y1=1)
    s.belt('soot', 'steel', 9)
    s.fill('jacket', 'blood', y0=10)
    s.both('leg', 'soot')
    s.boots('dsteel', 8)
    s.both('arm', 'tan')
    s.both('sleeve', 'dsteel', y1=3)
    s.both('sleeve', 'black', y0=8, y1=10)
    return s


def captain():
    """Leads the raids: an iron half mask, a red sash over a black coat."""
    s = Skin(48)
    s.head('pale', 'hair_bl', '#8f2626', (4, 3, 2, 1, 1, 2, 3, 4), mouth='#a4564c')
    for y in range(3, 8):
        for x in range(4):
            s.px('hat', 'front', x, y, 'dsteel', 2 if x < 2 else 1)
    s.px('hat', 'front', 2, 4, '#e04a3a')
    s.fill('body', 'soot')
    for y in range(12):
        s.px('jacket', 'front', min(7, y * 7 // 10), y, 'red', 2)
        s.px('jacket', 'front', min(7, y * 7 // 10 + 1), y, 'red', 1)
        s.px('jacket', 'back', 7 - min(7, y * 7 // 10), y, 'red', 1)
    s.belt('leather', 'gold', 9)
    s.both('leg', 'dsteel')
    s.boots('black', 6)
    dress(s, 'soot', 4)
    s.both('arm', 'soot')
    s.both('sleeve', 'steel', y1=2)
    s.both('arm', 'blood', y0=9)
    return s


def vask():
    """The Toll King: a crown of coins, a coat of black fur, rings on every finger."""
    s = Skin(49)
    s.head('skin', 'hair_gray', '#c8952c', (2, 2, 1, 1, 1, 1, 2, 2))
    beard(s, 'hair_gray', ['b......b', 'bbllllbb', 'bbbllbbb'])
    s.px('head', 'front', 1, 4, '#8f4a3c')  # one eye is gone
    s.px('head', 'front', 2, 4, '#26180f')
    s.px('head', 'front', 1, 5, '#8f4a3c')
    band(s, 'hat', 1, 'gold')
    for face in SIDES:
        for x in range(0, 8, 2):
            s.px('hat', face, x, 0, 'gold', 2)
    s.px('hat', 'front', 4, 1, 'red', 2)
    s.fill('body', 'blood')
    for x, y in ((1, 3), (2, 4), (3, 5), (4, 5), (5, 4), (6, 3), (2, 6), (3, 7), (4, 7), (5, 6)):
        s.px('body', 'front', x, y, 'gold', 2 - y % 2)
    s.fill('jacket', 'soot', faces=('right', 'left', 'back'))
    s.fill('jacket', 'soot', y1=1)
    for y in range(12):
        s.px('jacket', 'front', 0, y, 'soot', 2)
        s.px('jacket', 'front', 7, y, 'soot', 1)
    s.belt('black', 'gold', 9)
    s.both('leg', 'black')
    s.boots('leather', 7)
    band(s, 'rleg', 7, 'gold')
    band(s, 'lleg', 7, 'gold')
    dress(s, 'soot', 6)
    s.both('arm', 'soot')
    s.both('sleeve', 'soot', y1=4)
    s.both('arm', 'skin', y0=10)
    band(s, 'rarm', 9, 'gold', 2)
    band(s, 'larm', 9, 'gold', 2)
    for arm in ('rarm', 'larm'):
        s.px(arm, 'front', 1, 11, 'gold', 2)
        s.px(arm, 'front', 3, 11, 'gold', 2)
    return s


SKINS = {f.__name__: f for f in (isolde, corin, nessa, garrick, wenna, osric, maud, piers, tally, runa, aldous, zahra, warden,
                                 guard, tollman, archer, brute, captain, vask)}


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new('RGBA', (7 * 40, 3 * 36), (120, 150, 110, 255))
    for i, (name, draw) in enumerate(SKINS.items()):
        image = draw().img
        image.save(os.path.join(OUT, name + '.png'))
        for k, back in enumerate((False, True)):
            view = figure(image, back)
            sheet.paste(view, (i % 7 * 40 + 2 + k * 18, i // 7 * 36 + 2), view)
    if len(sys.argv) > 1:
        sheet.resize((sheet.width * 5, sheet.height * 5), Image.NEAREST).save(sys.argv[1])
