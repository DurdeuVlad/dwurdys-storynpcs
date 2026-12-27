"""StoryNPCs item textures (original pixel art, purple + gold family). Regenerate with:
    python3 tools/item_art/storynpcs_items.py
"""
import os, sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from px import S, sheet, hotbar, RAMPS, hexrgb

SPR = {}
def spr(f): SPR[f.__name__] = f; return f

def stick(s, x1=8):
    s.diag(1, 14, x1, 'dwood', w=3)
    s.c(1, 14, ('gold', 2)); s.c(2, 14, ('gold', 1))

@spr
def npc_wand():
    s = S()
    stick(s, 8)
    s.diag(8, 7, 9, 'gold', w=3)              # gold ferrule
    s.rows(9, 1, [
        '..P...',
        '.PPP..',
        'PPPPP.',
        '.PPPPP',
        '..PPP.',
        '...P..',
    ], {'P': 'purple'})
    s.c(11, 2, ('purple', 4)); s.c(10, 3, ('purple', 4)); s.c(11, 3, ('purple', 3))
    s.c(14, 1, ('gold', 4)); s.c(15, 1, None)
    s.p(14, 0, 'gold'); s.p(13, 1, 'gold'); s.p(15, 1, 'gold'); s.p(14, 2, 'gold')
    s.c(14, 1, ('gold', 4))
    return s.render()

@spr
def npc_dialogue_wand():
    s = S()
    stick(s, 6)
    s.diag(6, 9, 7, 'gold', w=3)
    s.rows(6, 1, [
        '.WWWWWWWW.',
        'WWWWWWWWWW',
        'WWWWWWWWWW',
        'WWWWWWWWWW',
        'WWWWWWWWWW',
        '.WWWWWWWW.',
        '..WW......',
        '.WW.......',
    ], {'W': 'white'})
    for x in (8, 10, 12): s.c(x, 3, ('purple', 2)); s.c(x, 4, ('purple', 1))
    return s.render()

@spr
def npc_cloner():
    s = S()
    s.rect(6, 1, 14, 11, 'purple')            # back card (the copy)
    s.rect(1, 4, 10, 14, 'white')             # front card
    s.rect(3, 6, 7, 9, 'paper')               # face
    s.rect(3, 5, 7, 6, 'wood')                # hair
    s.rect(2, 11, 8, 13, 'purple')            # shirt
    s.c(4, 8, ('black', 1)); s.c(6, 8, ('black', 1))
    s.c(3, 10, ('paper', 2)); s.c(7, 10, ('paper', 2))
    s.p(4, 10, 'paper'); s.p(5, 10, 'paper'); s.p(6, 10, 'paper')
    for x in range(11, 14): s.c(x, 3, ('purple', 4))
    s.p(13, 12, 'gold'); s.p(12, 13, 'gold'); s.p(14, 13, 'gold'); s.p(13, 14, 'gold'); s.p(13, 13, 'gold')
    s.c(13, 13, ('gold', 4))
    return s.render()
@spr
def npc_path():
    s = S()
    s.line(10, 1, 10, 12, 'dwood', w=2)       # pole
    s.rows(4, 1, [
        '......',
        'PPPPPP',
        '.PPPPP',
        '..PPPP',
        '.PPPPP',
        'PPPPPP',
    ], {'P': 'purple'})
    s.rect(8, 13, 13, 14, 'steel')            # base stone
    for x, y in ((1, 14), (3, 13), (5, 14), (2, 11), (4, 9)):
        s.p(x, y, 'gold')
    s.c(5, 3, ('purple', 4)); s.c(6, 3, ('purple', 4))
    return s.render()

@spr
def npc_mounter():
    s = S()
    s.rows(0, 2, [
        '................',
        '..LLL......LLL..',
        '..LLLL....LLLL..',
        '...LLLLLLLLLL...',
        '..PPPPPPPPPPPP..',
        '.PPPPPPPPPPPPPP.',
        '.PPPPPPPPPPPPPP.',
        '..PP...GG...PP..',
        '.......GG.......',
        '......GGGG......',
        '......G..G......',
        '......GGGG......',
    ], {'L': 'wood', 'P': 'purple', 'G': 'gold'})
    for x in range(3, 13, 2): s.c(x, 7, ('gold', 3))
    return s.render()

@spr
def nbt_book():
    s = S()
    s.rect(3, 1, 13, 14, 'white')
    s.rect(2, 1, 12, 14, 'black')
    for y in range(2, 14): s.c(13, y, ('white', 2) if y % 2 else ('white', 3))
    for y in range(1, 15): s.c(3, y, ('black', 1))
    s.rows(5, 4, [
        '.G...G.',
        'G.....G',
        'G.....G',
        '.G...G.',
        'G.....G',
        'G.....G',
        '.G...G.',
    ], {'G': 'gold'})
    for y in range(4, 11): s.c(8, y, ('purple', 3)) if y in (6, 8) else None
    return s.render()

@spr
def npc_teleporter():
    s = S()
    s.disc(7.5, 7.5, 6.6, 'gold', ring=5.0)
    s.disc(7.5, 7.5, 4.6, 'purple')
    s.c(5, 5, ('purple', 4)); s.c(6, 4, ('purple', 4)); s.c(5, 6, ('purple', 3))
    s.c(9, 9, ('cyan', 3)); s.c(8, 8, ('cyan', 4)); s.c(10, 10, ('cyan', 2))
    for x, y in ((14, 6), (14, 7), (1, 8), (1, 9)): s.c(x, y, None)  # ring breaks = motion
    s.p(15, 5, 'gold'); s.p(0, 10, 'gold')
    return s.render()

@spr
def npc_remover():
    s = S()
    s.rows(1, 2, [
        '.........PPP..',
        '........PPPPP.',
        '.......PPPPPPP',
        '......BBPPPPP.',
        '.....BBBBPPP..',
        '....BBBBBBP...',
        '...BBBBBBB....',
        '..BBBBBBB.....',
        '.BBBBBBB......',
        'BBBBBBB.......',
        '.BBBBB........',
        '..BBB.........',
    ], {'P': 'pink', 'B': 'navy'})
    for (x, y) in ((4, 11), (6, 9), (8, 7)): s.c(x, y, ('white', 3))
    return s.render()

@spr
def npc_soulstone():
    s = S()
    s.rows(3, 1, [
        '....GG....',
        '...GCCG...',
        '..GCCCCG..',
        '.GCCCCCCG.',
        'GCCCCCCCCG',
        'GCCCCCCCCG',
        'GCCCCCCCCG',
        '.GCCCCCCG.',
        '..GCCCCG..',
        '...GCCG...',
        '....GG....',
    ], {'G': 'gold', 'C': 'cyan'})
    s.c(6, 4, ('cyan', 4)); s.c(7, 3, ('cyan', 4)); s.c(6, 5, ('cyan', 4))
    s.c(8, 8, ('cyan', 1)); s.c(7, 8, ('cyan', 1)); s.c(9, 8, ('cyan', 1)); s.c(8, 7, ('cyan', 1))
    s.c(8, 9, ('cyan', 1))
    return s.render()

@spr
def region_wand():
    s = S()
    stick(s, 6)
    s.diag(6, 9, 7, 'gold', w=3)
    # The corners of a marked area.
    s.rows(6, 0, [
        'CC.....CC',
        'C.......C',
        '..PPPPP..',
        '..PPPPP..',
        '..PPPPP..',
        '..PPPPP..',
        '..PPPPP..',
        'C.......C',
        'CC.....CC',
    ], {'C': 'cyan', 'P': 'purple'})
    s.c(9, 3, ('purple', 4)); s.c(10, 3, ('purple', 4)); s.c(9, 4, ('purple', 4))
    return s.render()

@spr
def coin():
    s = S()
    # With a speech bubble in the middle, the mark of the mod.
    s.rows(2, 2, [
        '...GGGGGG...',
        '.GGGGGGGGGG.',
        '.GGGGGGGGGG.',
        'GGGPPPPPPGGG',
        'GGGPPPPPPGGG',
        'GGGPPPPPPGGG',
        'GGGPPPPPPGGG',
        'GGGGPPGGGGGG',
        'GGGGPGGGGGGG',
        '.GGGGGGGGGG.',
        '.GGGGGGGGGG.',
        '...GGGGGG...',
    ], {'G': 'gold', 'P': 'purple'})
    s.c(4, 4, ('gold', 4)); s.c(5, 3, ('gold', 4)); s.c(3, 6, ('gold', 4)); s.c(4, 5, ('gold', 4))
    s.c(6, 6, ('white', 4)); s.c(9, 6, ('white', 4))
    return s.render()

@spr
def coin_pouch():
    s = S()
    s.rows(2, 1, [
        '..BB.BB.BB..',
        '..BBBBBBBB..',
        '...BBBBBB...',
        '...RRRRRR...',
        '..BBBBBBBB..',
        '.BBBBBBBBBB.',
        'BBBBBBBBBBBB',
        'BBBBBGGBBBBB',
        'BBBBGGGGBBBB',
        'BBBBGGGGBBBB',
        'BBBBBGGBBBBB',
        '.BBBBBBBBBB.',
        '..BBBBBBBB..',
    ], {'B': 'purple', 'R': 'rope', 'G': 'gold'})
    s.c(7, 9, ('gold', 4)); s.c(4, 7, ('purple', 4)); s.c(5, 6, ('purple', 4))
    return s.render()

if __name__ == '__main__':
    root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
    out = os.path.join(root, 'src/main/resources/assets/storynpcs/textures/item')
    os.makedirs(out, exist_ok=True)
    items = [(n, f()) for n, f in SPR.items()]
    for n, img in items:
        img.save(os.path.join(out, n + '.png'))
    print('wrote', len(items), 'textures to', os.path.normpath(out))
