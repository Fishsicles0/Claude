#!/usr/bin/env python3
"""Draws the store's own 16x16 item pictures into one strip, site/assets/store-items.png. Own pixel art, nothing copied from the game.
Each picture is 14x14 text: a letter = a color, a dot = empty. A dark outline is added around the shape."""
import pathlib
from PIL import Image
C = {'w':'#ffffff','W':'#dfe6ee','g':'#a9b4c0','G':'#6d7884','k':'#2c2f38','K':'#17181f','r':'#ff5562','R':'#d4182a','d':'#8a0f1c','o':'#ffb03b','O':'#ef7a17','y':'#ffe97a','Y':'#f2c029','b':'#6fd0ff','B':'#2c8fe0','n':'#17509c','e':'#6cf0a0','E':'#1fb765','f':'#0d7a45',
     'p':'#d9a0ff','P':'#9a4bea','q':'#5b2199','t':'#c99a62','T':'#94653a','u':'#5f3d20','i':'#ff9bd6','I':'#e04aa2','c':'#a6fff2','C':'#38cfc0'}
A = {
'switcher': """..............
....WWWWWW....
...WwwwwwWW...
..WwwwwwwWWg..
.WwwwwwWWWWgg.
.WwwwWWWWWWgg.
.WwwWWWWWWggg.
.WwWWWWWWWggg.
.WWWWWWWWgggG.
..WWWWWWggGG..
...WWggggGG...
....gggGGG....
..............
..............""",
'grappling-hook': """...........gg.
..........gWWg
.........gW..W
........tT...W
.......tT....W
......tT.....W
.....tT......W
....tT.......W
...tT......g.W
..tT.......gWg
.tT.........g.
tT............
T.............
..............""",
'anti-build-bone': """.........ww...
........wwww..
........wwwwww
.........wwWww
........wwWWw.
.......wwWW...
......wwWW....
.....wwWW.....
....wwWW......
.wwwwWW.......
wwwWWW........
wwwwwW........
..wwwW........
...WW.........""",
'ninja-star': """......WW......
......Wg......
.....WWgg.....
.....WWgg.....
....wWWggG....
.WWWWWkkggggg.
WWWWWWkkgggggG
gggggGkkGWWWWW
.ggggGkkWWWWW.
....GggWWw....
.....ggWW.....
.....ggWW.....
......gW......
......gW......""",
'time-warp': """....YYYYYY....
..YYyyyyyyYY..
.YyywwwwwwyyY.
.YywwwkwwwwyY.
YywwwwkwwwwwyY
YywwwwkwwwwwyY
YywwwwkkkkwwyY
YywwwwwwwwwwyY
YywwwwwwwwwwyY
.YywwwwwwwwyO.
.YyywwwwwwyyO.
..YYyyyyyyOO..
....YYYOOO....
..............""",
'berserk': """...........rr.
..........rRRr
.........rRRd.
........rRRd..
.......rRRd...
......rRRd....
.....rRRd.....
.g..rRRd......
.gg.RRd.......
..ggGd........
...GggG.......
..tT.GGg......
.tT...........
tT............""",
'pocket-bard': """.....YYYYYYYY.
.....YyyyyyyY.
.....YYYYYYYY.
.....Yo....Yo.
.....Yo....Yo.
.....Yo....Yo.
.....Yo....Yo.
.....Yo....Yo.
..YYYYo.YYYYo.
.YyyyYoYyyyYo.
.YyyYYoYyyYYo.
.YYYYO.YYYYO..
..OOO...OOO...
..............""",
'shadow-cloak': """.....pPPq.....
....pPKKPq....
...pPKKKKPq...
...PKKKKKKq...
...PKbKKbKq...
...PKKKKKKq...
..pPPKKKKPqq..
..PPPPKKPPPq..
.pPPPPPPPPPPq.
.PPPPqPPqPPPq.
.PPPqPPPPqPPq.
.PPPqPPPPqPPq.
.PPq.PPPq.PPq.
..q...Pq...q..""",
'rocket': """......rr......
.....rrRR.....
....rrrRRR....
....WWWggg....
....WWWggg....
....WbbBBg....
....WbbBBg....
....WWWggg....
...rWWWgggR...
..rRWWWgggRd..
..rR.kkkk.Rd..
.....yoOo.....
......yo......
......o.......""",
'second-chance': """....CCCCCC....
..CCccccccCC..
.CcwwccccCCCf.
.CcwccccCCCCf.
CccccccCCCCCCf
CcccccCkkCCCCf
CccccCkyykCCCf
CccccCkyykCCCf
CccccCCkkCCCff
.CccCCCCCCCff.
.CCCCCCCCCfff.
..CCCCCCffff..
....fffff.....
..............""",
'antidote': """.....TTTT.....
.....uTTu.....
....WWWWWW....
.....WggW.....
.....W..W.....
....Ww..gW....
...Ww....gW...
..Wweeeeeeg...
..WeewEEEEg...
.WeewEEEEEEg..
.WeeEEEEEffg..
.WEEEEEEfffg..
..WEEEEfffg...
...WWggggg....""",
'focus': """....RRRRRR....
..RR..rr..RR..
.R....rr....R.
.R....rr....R.
R..........  R
R.....rr.....R
Rrrr.rwwr.rrrR
Rrrr.rwwr.rrrR
R.....rr.....R
R............R
.R....rr....R.
.R....rr....R.
..RR..rr..RR..
....RRRRRR....""",
'combo': """.g..........g.
gWg........gWg
gWWg......gWWg
.gWWg....gWWg.
..gWWg..gWWg..
...gWWggWWg...
....gWWWWg....
.....gWWg.....
.Y..gWWWWg..Y.
.YYgWWggWWgYY.
..YYWg..gWYY..
..TYYY..YYYT..
.TT..Y..Y..TT.
TT..........TT""",
'guard-shell': """......EE......
....EEeeEE....
...EeeeeeEE...
..EeefEEfeeE..
.EeefEEEEfeEf.
.EefEEEEEEfEf.
EeeEEffffEEEEf
EefEEfEEfEEfEf
EefEEffffEEfEf
.EEfEEEEEEfEf.
.fEEfEEEEfEff.
..fEEffffEff..
...tttttttt...
....TTTTTT....""",
'web-bomb': """W.....WW.....W
.W....WW....W.
..WWWWWWWWWW..
..WW..WW..WW..
..W.WkkkkW.W..
..W.kkGkkk.W..
WWWWkGkkkkWWWW
WWWWkkkkkkWWWW
..W.kkkkkk.W..
..W.WkkkkW.W..
..WW..WW..WW..
..WWWWWWWWWW..
.W....WW....W.
W.....WW.....W""",
'anti-trap-beacon': """......cc......
......cc......
.bbbbbbbbbbbb.
.bwwbbccbbbbb.
.bwbbccccbbbb.
.bbbccwwccbbb.
.bbbccwwccbbB.
.bbbbccccbbbB.
.bbbbbccbbbBB.
.bbbbbbbbbBBB.
.qqqqqqqqqqqq.
.qPqqPqqPqqPq.
.qqqqqqqqqqqq.
..............""",
'key': """...YYYYY......
..YyyyyyY.....
.YyYOOOYyY....
.YyO...YyO....
.YyO...YyO....
.YyY...YyO....
.YyyYYYyyO....
..YyyyyyyYY...
...OOOOYyyYY..
.......OYyyYY.
......YYOYyyYY
......YyO.OYyO
.......O.YyOO.
..........O...""",
'crate': """..............
.TTTTTTTTTTTT.
TttttttttttttT
TtTTTTTTTTTTtT
TtTTTTyyTTTTtT
TRRRRyYYyRRRRT
TRRRRyYYyRRRRT
TuuuuOYYOuuuuT
TttttttttttttT
TtTTtTTTTtTTtT
TtTTtTTTTtTTtT
TttttttttttttT
uuuuuuuuuuuuuu
..............""",
'kit': """.WWW......WWW.
WwwWWggggWWWgg
WwwwWWWWWWWggg
WwwwwWWWWWgggG
.WwwwWWWWWggG.
..WwwWWWWWgg..
..WwwWWWWWgg..
..WWwWWWWWgg..
..WwwWWWWWgg..
..WwwWWWWWgg..
..WWWWWWWggG..
..WWWWWWgggG..
...WWWWgggG...
.....gggG.....""",
'tag': """......tttttttt
.....tttttttTT
....ttttttuuTT
...tttttttu.uT
..ttttttttuuTT
.tttkktttttTTT
tttttkkttttTT.
tttkkttkttTT..
.tttkkttttT...
..ttttkktT....
...tttttT.....
....tttT......
.....tT.......
..............""",
'look': """......O.......
......OO......
.....OOO......
....OOoO..O...
...OOooOO.OO..
...OoooOOOOO..
..OOooooOooOO.
.OOooyyooooOO.
.OOoyyyyoooOO.
.OooyywyyooOO.
.OooywwwyooOO.
..OOywwwyoOO..
...OOywyoOO...
.....OOOO.....""",
'cape': """..RRRRRRRRRR..
.RrrrrrrrrrRR.
.RrrRRRRRRrRd.
.RrRRRRRRRRRd.
.RrRRRwwRRRRd.
.RrRRwwwwRRRd.
.RrRRRwwRRRRd.
.RrRRRRRRRRRd.
.RrRRRRRRRRRd.
.RrRRdRRRdRRd.
.RrRRdRRRdRRd.
.RRRdRRRRdRdd.
.RR.dRR.dR.dd.
..............""",
'gem': """..............
...rrrrrrrr...
..rwrrRRRrRR..
.rwwrRRRRrRRd.
rrrrrrrrrrrRdd
.rRRrRRRRrRdd.
.rRRrRRRRrRdd.
..rRRrRRrRdd..
...rRrRRrdd...
....rRrrdd....
.....rRdd.....
......dd......
..............
..............""",
}
def draw(txt):
    rows = [r.ljust(14, '.') for r in txt.split('\n')]; assert len(rows) == 14, len(rows)
    im = Image.new('RGBA', (16, 16)); px = im.load()
    for y, r in enumerate(rows):
        for x, c in enumerate(r[:14]):
            if c not in '. ': px[x+1, y+1] = tuple(int(C[c][i:i+2], 16) for i in (1, 3, 5)) + (255,)
    o = im.copy(); q = o.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3] == 0 and any(0 <= x+a < 16 and 0 <= y+b < 16 and px[x+a, y+b][3] for a, b in ((1,0),(-1,0),(0,1),(0,-1))): q[x, y] = (18, 8, 10, 255)
    return o
names = list(A)
if __name__ == '__main__':
    root = pathlib.Path(__file__).resolve().parents[2]
    s = Image.new('RGBA', (16*len(names), 16))
    for i, n in enumerate(names): s.paste(draw(A[n]), (16*i, 0))
    s.save(root/'site/assets/store-items.png', optimize=True); print(len(names), 'items', (root/'site/assets/store-items.png').stat().st_size, 'bytes')
    p = Image.new('RGB', (6*150, 4*150), '#1a1012')
    for i, n in enumerate(names):
        t = draw(A[n]).resize((128,128), 0); p.paste(t, (i%6*150+11, i//6*150+11), t)
    p.save('/tmp/s/icons.png')
