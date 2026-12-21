import random, math
from PIL import Image
random.seed(7)
def hx(h): h = h.lstrip('#'); return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))
def jitter(c, a=8): return tuple(max(0, min(255, v + random.randint(-a, a))) for v in c)
def mix(a, b, t): return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))

N = 64

def bricks(img, x0, y0, x1, y1, base, mortar, bw=8, bh=4, noise=10, shade=True):
    px = img.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            row = (y - y0) // bh
            off = (bw // 2) * (row % 2)
            bx = (x - x0 + off) % bw
            by = (y - y0) % bh
            if by == bh - 1 or bx == bw - 1:
                c = mortar
            else:
                c = base
                if shade and by == 0: c = mix(base, (255, 255, 255), .10)
                if shade and by == bh - 2: c = mix(base, (0, 0, 0), .12)
            px[x, y] = jitter(c, noise)

def glow(img, cx, cy, r, col, strength=.6):
    px = img.load()
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - cx, y - cy)
            if d < r:
                t = (1 - d / r) ** 2 * strength
                px[x, y] = mix(px[x, y], col, t)

def rect(img, x0, y0, x1, y1, c, noise=0):
    px = img.load()
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if 0 <= x < N and 0 <= y < N: px[x, y] = jitter(c, noise) if noise else c

def grid(img, x0, y0, rows, key, scale=1):
    px = img.load()
    for j, r in enumerate(rows):
        for i, ch in enumerate(r):
            if ch in key:
                for a in range(scale):
                    for b in range(scale):
                        X, Y = x0 + i * scale + a, y0 + j * scale + b
                        if 0 <= X < N and 0 <= Y < N: px[X, Y] = key[ch]

def badge(img, cx, cy, r, rim, fill):
    px = img.load()
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - cx + .5, y - cy + .5)
            if d <= r:
                if d > r - 1: c = hx('#1a1208')
                elif d > r - 3: c = rim if (x - cx) + (y - cy) < 0 else mix(rim, (0, 0, 0), .35)
                else: c = fill
                px[x, y] = c

# ---------------------------------------------------------------- Dungeon World
def dungeon_world():
    img = Image.new('RGB', (N, N))
    bricks(img, 0, 0, N, N, hx('#3b3d47'), hx('#1f2027'), noise=7)
    # arch frame of lighter, mossy stone bricks
    px = img.load()
    cx, top, bot = 31.5, 10, 58
    def in_arch(x, y, pad):
        hw = 15 + pad
        if y < top + hw:
            return math.hypot(x - cx, y - (top + hw)) <= hw and y >= top - pad
        return abs(x - cx) <= hw and y <= bot
    frame = Image.new('RGB', (N, N)); bricks(frame, 0, 0, N, N, hx('#a3a6ad'), hx('#4a4c55'), bw=5, bh=3, noise=8)
    fp = frame.load()
    for y in range(N):
        for x in range(N):
            if in_arch(x, y, 8) and not in_arch(x, y, 7):
                px[x, y] = hx('#15161b')
            elif in_arch(x, y, 7) and not in_arch(x, y, 0):
                c = fp[x, y]
                if not in_arch(x, y, 6): c = mix(c, (255, 255, 255), .15)
                if in_arch(x, y, 1): c = mix(c, (0, 0, 0), .35)
                if random.random() < .12: c = mix(c, hx('#4f7a3a'), .6)   # moss
                px[x, y] = c
    # portal interior: swirling purple
    for y in range(N):
        for x in range(N):
            if in_arch(x, y, 0):
                a = math.atan2(y - 36, x - cx); d = math.hypot(x - cx, y - 36)
                v = (math.sin(d * .55 - a * 3) + 1) / 2
                c = mix(hx('#2a0b4f'), hx('#b04cff'), v * .8 + random.random() * .2)
                if random.random() < .03: c = hx('#f2d6ff')
                px[x, y] = c
    # inner edge shadow / glow
    for y in range(N):
        for x in range(N):
            if in_arch(x, y, 0) and not in_arch(x, y, -1): px[x, y] = mix(px[x, y], hx('#e8b6ff'), .6)
    glow(img, cx, 36, 30, hx('#9a3cff'), .35)
    # floor
    rect(img, 0, 59, N - 1, N - 1, hx('#24252c'), 6)
    for x in range(N): px[x, 59] = jitter(hx('#5a5d68'), 6)
    # wall torches
    for tx in (5, 56):
        rect(img, tx, 26, tx + 2, 33, hx('#5a3b1e')); rect(img, tx, 26, tx, 33, hx('#7a5230'))
        grid(img, tx - 1, 20, ['.y.', 'yoy', 'oOo', '.o.', '.y.', '...'],
             {'y': hx('#ffd25a'), 'o': hx('#ff8a1e'), 'O': hx('#fff3b0')})
        glow(img, tx + 1, 22, 14, hx('#ffb040'), .45)
    # hourglass badge (timed raids)
    badge(img, 51, 51, 12, hx('#e2b738'), hx('#1d2238'))
    grid(img, 45, 43, [
        'WWWWWWWWWWWW',
        '.G........G.',
        '.GSSSSSSSSG.',
        '..GSSSSSSG..',
        '...GSSSSG...',
        '....GSSG....',
        '.....GG.....',
        '....G.SG....',
        '...G..S.G...',
        '..G..SSS.G..',
        '.G.SSSSSSSG.',
        '.GSSSSSSSSG.',
        'WWWWWWWWWWWW',
    ], {'W': hx('#c48f1f'), 'G': hx('#d8e6ee'), 'S': hx('#f2cf6a')})
    return img

# ---------------------------------------------------------------- StoryNPCs
def storynpcs():
    img = Image.new('RGB', (N, N))
    px = img.load()
    # dark spruce plank wall
    for y in range(N):
        for x in range(N):
            plank = y // 8
            c = hx('#3b2a1e') if plank % 2 else hx('#352519')
            if y % 8 == 7: c = hx('#1e140d')
            if (x + plank * 13) % 32 == 0 and y % 8 != 7: c = hx('#24180f')
            px[x, y] = jitter(c, 5)
    glow(img, 24, 40, 40, hx('#6a35a3'), .45)
    # NPC: 8x8 face scaled x4, hood + shoulders
    S = {'h': hx('#5a2d8c'), 'H': hx('#3f1d66'), 'k': hx('#7a46b8'),
         's': hx('#e0ac82'), 'S': hx('#c48b63'), 'e': hx('#ffffff'), 'p': hx('#3b6fd6'),
         'b': hx('#6b4226'), 'B': hx('#4d2f1b'), 'm': hx('#8c4a3a'), 'g': hx('#e2b738')}
    grid(img, 6, 16, [
        '.hkkkkkkh.',
        'hkhhhhhhkh',
        'hhssssssHh',
        'hsssssssSH',
        'hsepsepsSH',
        'hssssssSSH',
        'hsbbmbbSSH',
        'hbbbbbbbBH',
        'Hbbbbbbbb.',
        '.HbbbbbB..',
    ], S, scale=4)
    # shoulders / robe
    grid(img, 2, 54, [
        '..hhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhh....',
        '.hhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhhh..',
        'hhhhhhhhhhhhhhhhhhggghhhhhhhhhhhhhhhhhhhhhh.',
        'hhhhhhhhhhhhhhhhhhgggHhhhhhhhhhhhhhhhhhhhhhh',
        'HHHHHHHHHHHHHHHHHHHgHHHHHHHHHHHHHHHHHHHHHHHH',
        'HHHHHHHHHHHHHHHHHHHgHHHHHHHHHHHHHHHHHHHHHHHH',
        'HHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHH',
        'HHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHH',
        'HHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHH',
        'HHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHHH',
    ], S)
    # speech bubble with a gold "!"
    W, w, o = hx('#fbf6e6'), hx('#d7c9a2'), hx('#2a1a3a')
    bx0, by0, bx1, by1 = 36, 3, 61, 26
    for y in range(by0, by1 + 1):
        for x in range(bx0, bx1 + 1):
            corner = (x in (bx0, bx1) and y in (by0, by1))
            if corner: continue
            edge = x in (bx0, bx1) or y in (by0, by1) or (x in (bx0 + 1, bx1 - 1) and y in (by0 + 1, by1 - 1))
            if x in (bx0, bx1) or y in (by0, by1): px[x, y] = o
            else: px[x, y] = w if (y >= by1 - 2 or x >= bx1 - 2) else W
    for x, y in ((bx0 + 1, by0 + 1), (bx1 - 1, by0 + 1), (bx0 + 1, by1 - 1), (bx1 - 1, by1 - 1)): px[x, y] = o
    grid(img, 38, 26, ['oWWWo', 'oWWo.', 'oWo..', 'oo...', 'o....'], {'o': o, 'W': W})
    grid(img, 45, 5, [
        'oooo',
        'oGgo',
        'oGgo',
        'oGgo',
        'oggo',
        'oggo',
        'oooo',
        '....',
        'oooo',
        'oGgo',
        'oooo',
    ], {'o': hx('#6b4a08'), 'g': hx('#e2a92a'), 'G': hx('#ffe27a')}, scale=2)
    # scale the "!" up by redrawing at x2 for weight
    return img

def up(img, s=8): return img.resize((N * s, N * s), Image.NEAREST)

if __name__ == '__main__':
    import sys
    out = sys.argv[1] if len(sys.argv) > 1 else '.'
    up(dungeon_world()).save(f'{out}/logo-dungeonworld.png')
    up(storynpcs()).save(f'{out}/logo-storynpcs.png')
