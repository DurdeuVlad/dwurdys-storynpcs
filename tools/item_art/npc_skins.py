"""Draws the bundled 64x64 NPC skins (standard player layout, wide arms).

Run: python3 tools/item_art/npc_skins.py [preview.png]
Every material is a small ramp; faces are shaded from the top left and the
sides are one step darker, so the figure reads well at a distance.
"""
import os
import random
import sys

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '..', '..', 'src', 'main', 'resources',
                   'assets', 'storynpcs', 'textures', 'entity')

RAMP = {  # dark, mid, light
    'skin': ('#a8714f', '#c98d66', '#dca27a'), 'tan': ('#8a5638', '#a86d49', '#bf835b'),
    'pale': ('#c39a80', '#e0b699', '#efcbb0'), 'goblin': ('#4d6b2c', '#678b3a', '#82a64b'),
    'hair_br': ('#2f1d10', '#452b18', '#5b3a22'), 'hair_red': ('#6b2a12', '#8d3b1a', '#ad4f25'),
    'hair_bl': ('#17171c', '#24242c', '#33333e'), 'hair_gray': ('#7c7a78', '#9b9896', '#b8b5b2'),
    'steel': ('#5d636e', '#838a96', '#aab1bc'), 'dsteel': ('#33363e', '#484c56', '#606571'),
    'gold': ('#97691a', '#c8952c', '#ebc454'), 'navy': ('#1b2747', '#273963', '#354c80'),
    'red': ('#6a1a1a', '#8f2626', '#b03732'), 'green': ('#23402a', '#30573a', '#41704c'),
    'cream': ('#b3a184', '#d2c2a4', '#e7dabf'), 'brown': ('#3f2918', '#573a23', '#6f4c30'),
    'leather': ('#5a3a1f', '#75502d', '#91673d'), 'black': ('#17161a', '#232227', '#313036'),
    'rag': ('#4c3b28', '#665036', '#7d6546'), 'purple': ('#3a2350', '#513270', '#6b4590'),
    'bone': ('#a89f86', '#cfc6ab', '#e8e0c9'),
}


def rgb(value, shift=0):
    value = value.lstrip('#')
    return tuple(max(0, min(255, int(value[i:i + 2], 16) + shift)) for i in (0, 2, 4)) + (255,)


# part: (u, v, width, height, depth); the *2 parts are the outer layer.
PARTS = {
    'head': (0, 0, 8, 8, 8), 'hat': (32, 0, 8, 8, 8),
    'body': (16, 16, 8, 12, 4), 'jacket': (16, 32, 8, 12, 4),
    'rarm': (40, 16, 4, 12, 4), 'rsleeve': (40, 32, 4, 12, 4),
    'larm': (32, 48, 4, 12, 4), 'lsleeve': (48, 48, 4, 12, 4),
    'rleg': (0, 16, 4, 12, 4), 'rpants': (0, 32, 4, 12, 4),
    'lleg': (16, 48, 4, 12, 4), 'lpants': (0, 48, 4, 12, 4),
}


def face_box(part, face):
    u, v, w, h, d = PARTS[part]
    return {'right': (u, v + d, d, h), 'front': (u + d, v + d, w, h), 'left': (u + d + w, v + d, d, h),
            'back': (u + 2 * d + w, v + d, w, h), 'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d)}[face]


class Skin:
    def __init__(self, seed):
        self.img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
        self.rnd = random.Random(seed)

    def px(self, part, face, x, y, mat, tone=1, shift=0):
        x0, y0, w, h = face_box(part, face)
        if 0 <= x < w and 0 <= y < h:
            color = rgb(mat, shift) if mat.startswith('#') else rgb(RAMP[mat][tone], shift)
            self.img.putpixel((x0 + x, y0 + y), color)

    def fill(self, part, mat, y0=0, y1=99, faces=('right', 'front', 'left', 'back', 'top', 'bottom')):
        for face in faces:
            _, _, w, h = face_box(part, face)
            if face == 'top' and y0 > 0 or face == 'bottom' and y1 < PARTS[part][3] - 1:
                continue
            rows = range(h) if face in ('top', 'bottom') else range(y0, min(h - 1, y1) + 1)
            for y in rows:
                for x in range(w):
                    tone = 2 if face == 'top' or (face == 'front' and x < w / 2 and y < h * 0.4) else 1
                    if face in ('back', 'bottom') or (face not in ('top',) and y > h * 0.75):
                        tone = 0 if self.rnd.random() < 0.35 or face == 'bottom' else 1
                    if x in (0, w - 1) and face in ('front', 'back') and tone > 0:
                        tone -= 1
                    shift = self.rnd.choice((-5, 0, 0, 4)) - (6 if face in ('left', 'back') else 0)
                    self.px(part, face, x, y, mat, tone, shift)

    def both(self, name, *args, **kw):
        for side in ('r', 'l'):
            self.fill(side + name, *args, **kw)

    def rows(self, part, face, x0, y0, art, key):
        for j, row in enumerate(art):
            for i, c in enumerate(row):
                if c in key:
                    mat, tone = key[c] if isinstance(key[c], tuple) else (key[c], 1)
                    self.px(part, face, x0 + i, y0 + j, mat, tone)

    def head(self, skin, hair, eye, hairline, brow=None, mouth='#7d4336', back=8):
        self.fill('head', skin)
        self.fill('head', hair, faces=('top',))
        for face in ('right', 'left', 'back'):
            _, _, w, h = face_box('head', face)
            for x in range(w):
                front = x if face == 'left' else w - 1 - x
                limit = back if face == 'back' else (3 if front < 3 else back - 2)
                for y in range(min(h, limit)):
                    self.px('head', face, x, y, hair, self.rnd.choice((0, 1, 1, 2)))
        for x, depth in enumerate(hairline):
            for y in range(depth):
                self.px('head', 'front', x, y, hair, 2 if y == 0 else self.rnd.choice((0, 1)))
        for x, c in ((1, '#f3f0ea'), (2, eye), (5, eye), (6, '#f3f0ea')):
            self.px('head', 'front', x, 4, c)
        for x in (1, 2, 5, 6):
            self.px('head', 'front', x, 3, brow or hair, 0)
        self.px('head', 'front', 3, 5, skin, 0)
        self.px('head', 'front', 4, 5, skin, 0)
        self.px('head', 'front', 3, 6, mouth)
        self.px('head', 'front', 4, 6, mouth)

    def boots(self, mat, y):
        self.both('leg', mat, y0=y)

    def belt(self, mat, buckle, y=9):
        self.fill('body', mat, y0=y, y1=y)
        self.px('body', 'front', 3, y, buckle, 2)
        self.px('body', 'front', 4, y, buckle, 1)


def default():
    s = Skin(1)
    s.head('skin', 'hair_br', '#3b5f3a', (3, 2, 2, 2, 1, 2, 2, 3))
    s.fill('body', 'cream')
    s.fill('jacket', 'green', y1=8, faces=('right', 'left', 'back'))
    for y in range(9):
        for x in (0, 1, 6, 7):
            s.px('jacket', 'front', x, y, 'green', 2 if x < 2 else 1)
    s.belt('leather', 'gold')
    s.both('leg', 'brown')
    s.boots('black', 9)
    s.both('arm', 'cream')
    s.both('arm', 'skin', y0=9)
    return s


def captain():
    s = Skin(2)
    s.head('pale', 'hair_red', '#3a5c86', (4, 2, 1, 1, 1, 2, 3, 4), mouth='#a4564c')
    # Long hair falls over the shoulders.
    s.fill('jacket', 'hair_red', y1=3, faces=('back',))
    s.fill('body', 'navy')
    s.rows('body', 'front', 0, 0, ['.dllmd..', 'ddllmmdd', 'dlllmmmd', 'dllggmmd', 'dllggmmd', 'dlllmmmd',
                                   '.dllmmd.', '.dllmmd.'],
           {'d': ('steel', 0), 'l': ('steel', 2), 'm': ('steel', 1), 'g': ('gold', 2)})
    s.fill('body', 'steel', y1=6, faces=('right', 'left', 'back'))
    s.belt('leather', 'gold', 8)
    for y in range(9, 12):
        for x in (3, 4):
            s.px('body', 'front', x, y, 'navy', 2)
    s.both('leg', 'dsteel')
    s.boots('steel', 7)
    for leg in ('rleg', 'lleg'):
        for x in range(4):
            s.px(leg, 'front', x, 7, 'gold', 1)
    s.both('arm', 'navy')
    s.both('sleeve', 'steel', y1=3)
    for arm in ('rsleeve', 'lsleeve'):
        for face in ('right', 'front', 'left', 'back'):
            for x in range(4):
                s.px(arm, face, x, 3, 'gold', 1)
    s.both('arm', 'leather', y0=8)
    s.both('arm', 'pale', y0=11)
    return s


def merchant():
    s = Skin(3)
    s.head('tan', 'hair_gray', '#4a3322', (2, 1, 1, 0, 0, 1, 1, 2), brow='hair_gray')
    s.rows('head', 'front', 0, 5, ['g.....gg', 'gghhhhgg', '.ghhhhg.'], {'g': ('hair_gray', 1), 'h': ('hair_gray', 2)})
    s.px('head', 'front', 3, 6, '#7d4336'); s.px('head', 'front', 4, 6, '#7d4336')
    # A wide felt cap on the outer layer.
    s.fill('hat', 'purple', y1=1)
    for x in range(8):
        s.px('hat', 'front', x, 1, 'gold', 1)
    s.fill('body', 'cream')
    for y in range(12):
        for x in (0, 1, 2, 5, 6, 7):
            s.px('jacket', 'front', x, y, 'purple', 0 if x in (2, 5) else 2 if x < 2 else 1)
    s.fill('jacket', 'purple', faces=('right', 'left', 'back'))
    for y in range(2, 9, 2):
        s.px('body', 'front', 3, y, 'gold', 2)
    s.belt('leather', 'gold')
    s.rows('jacket', 'left', 0, 8, ['.ll.', 'lmml', 'lmml'], {'l': ('leather', 0), 'm': ('leather', 2)})
    s.both('leg', 'brown')
    s.boots('leather', 8)
    s.both('arm', 'purple')
    s.both('arm', 'cream', y0=8, y1=9)
    s.both('arm', 'tan', y0=10)
    return s


def mercenary():
    s = Skin(4)
    s.head('tan', 'hair_bl', '#5a4a2a', (3, 2, 1, 1, 1, 1, 2, 3))
    for x, y in ((5, 5), (6, 5), (6, 6)):
        s.px('head', 'front', x, y, '#8f4a3c')  # an old scar
    s.rows('head', 'front', 0, 6, ['b.b..b.b', 'bbbbbbbb'], {'b': ('hair_bl', 1)})
    s.fill('hat', 'red', y0=1, y1=1, faces=('right', 'front', 'left', 'back'))
    s.fill('body', 'leather')
    for i in range(9):
        for w in (0, 1):
            s.px('body', 'front', 7 - i + w, i, 'dsteel', 2 - w)
            s.px('body', 'back', i + w, i, 'dsteel', 1)
    s.fill('jacket', 'red', y1=1)
    s.belt('black', 'steel')
    s.both('leg', 'black')
    s.boots('leather', 8)
    s.both('arm', 'leather', y1=4)
    s.both('arm', 'tan', y0=5)
    s.both('arm', 'dsteel', y0=7, y1=9)
    s.fill('rsleeve', 'dsteel', y1=3)
    return s


def goblin():
    s = Skin(5)
    s.fill('head', 'goblin')
    s.rows('head', 'front', 0, 0, ['........', '........', 'dd....dd', '.ddd.dd.', 'ryyddyyr', '...dd...', 'dkkkkkkd', '.wdddw..'],
           {'d': ('goblin', 0), 'y': '#f2d13c', 'r': ('goblin', 0), 'k': '#26180f', 'w': ('bone', 2)})
    s.px('head', 'front', 2, 4, '#3a1208'); s.px('head', 'front', 5, 4, '#3a1208')
    # Big ears: bright patches on the sides of the outer layer.
    for face, xs in (('right', (1, 2, 3, 4)), ('left', (3, 4, 5, 6))):
        for x in xs:
            for y in (3, 4, 5):
                s.px('hat', face, x, y, '#b8785a' if y == 4 and x in xs[1:3] else 'goblin', 2)
    s.fill('hat', 'rag', y1=1)
    s.fill('body', 'goblin')
    s.fill('body', 'rag', y0=2)
    for i in range(8):
        s.px('body', 'front', i, 2 + i // 2, 'leather', 0)
        s.px('body', 'back', i, 5 - i // 2, 'leather', 0)
    for x, y in ((2, 6), (5, 8), (3, 9), (6, 5)):
        s.px('body', 'front', x, y, 'red', 0)
    s.belt('leather', 'bone')
    s.both('leg', 'rag', y1=5)
    s.both('leg', 'goblin', y0=6)
    s.both('leg', 'leather', y0=10)
    s.both('arm', 'goblin')
    s.both('arm', 'leather', y0=7, y1=8)
    return s


SKINS = {'default': default, 'captain': captain, 'merchant': merchant, 'mercenary': mercenary, 'goblin': goblin}


def figure(img, back=False):
    """Flat front or back view, for checking the drawing."""
    view = Image.new('RGBA', (16, 32), (0, 0, 0, 0))
    face = 'back' if back else 'front'
    layout = (('head', 'hat', 4, 0), ('body', 'jacket', 4, 8), ('rarm', 'rsleeve', 12 if back else 0, 8),
              ('larm', 'lsleeve', 0 if back else 12, 8), ('rleg', 'rpants', 8 if back else 4, 20),
              ('lleg', 'lpants', 4 if back else 8, 20))
    for base, outer, x, y in layout:
        for part in (base, outer):
            u, v, w, h = face_box(part, face)
            crop = img.crop((u, v, u + w, v + h))
            view.paste(crop, (x, y), crop)
    return view


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new('RGBA', (len(SKINS) * 40, 36), (120, 150, 110, 255))
    for i, (name, draw) in enumerate(SKINS.items()):
        image = draw().img
        image.save(os.path.join(OUT, name + '.png'))
        for k, back in enumerate((False, True)):
            view = figure(image, back)
            sheet.paste(view, (i * 40 + 2 + k * 18, 2), view)
    if len(sys.argv) > 1:
        sheet.resize((sheet.width * 8, sheet.height * 8), Image.NEAREST).save(sys.argv[1])
