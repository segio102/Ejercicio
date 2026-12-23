# python3 circuito.py && node saca.js  ->  fondo.png (res/drawable-nodpi/fondo_chat.webp) y circuitos.txt (res/raw)
# Como la imagen del usuario (original.webp), sin el letrero verde ni los rayones naranjas: así lo pidió.
import random
W,H=720,1600
def L(*p,c='r',w=3,a=0,b=0):
    pts=[p[i:i+2] for i in range(0,len(p),2)]; r=[]
    col={'r':('#FF0A0A','#FF3B30'),'h':('#FF1010','#FFB0A0'),'m':('#8A0030','#B00048')}[c]
    if pts[-1][1]==800: pts[-1]=(pts[-1][0],770-(pts[-1][0]*7)%40); b=1
    if pts[0][1]==790: pts[0]=(pts[0][0],796+(pts[0][0]*5)%34); a=1
    RUTAS.append(pts)
    d='M'+' L'.join(f'{x},{y}' for x,y in pts)
    G.append(f'<path d="{d}" fill="none" stroke="{col[0]}" stroke-width="{w+6}" stroke-linejoin="round" stroke-linecap="round"/>')
    N.append(f'<path d="{d}" fill="none" stroke="{col[0]}" stroke-width="{w}" stroke-linejoin="round" stroke-linecap="round"/><path d="{d}" fill="none" stroke="{col[1]}" stroke-width="{w*.45}" stroke-linejoin="round" stroke-linecap="round"/>')
    for q,s in ((pts[0],a),(pts[-1],b)):
        if s: G.append(f'<circle cx="{q[0]}" cy="{q[1]}" r="8" fill="#FF1010"/>'); N.append(f'<circle cx="{q[0]}" cy="{q[1]}" r="3.4" fill="#FFD9D0"/>')
def barra(x1,y1,x2,y2,w=15,c='#FF0000'):
    G.append(f'<path d="M{x1},{y1} L{x2},{y2}" stroke="{c}" stroke-width="{w+8}" stroke-linecap="round"/>'); N.append(f'<path d="M{x1},{y1} L{x2},{y2}" stroke="{c}" stroke-width="{w}" stroke-linecap="round"/>')
def leds(x,y,co,fi,p=12,s=3.4,cu=0):
    random.seed(x*y)
    for i in range(co):
        for j in range(fi):
            c=random.choice(['#FF3A30','#FFC2B0','#FF1A1A']); X,Y=x+i*p,y+j*p; LUCES.append((X,Y))
            G.append(f'<circle cx="{X}" cy="{Y}" r="{s+3}" fill="#FF1010"/>')
            N.append(f'<rect x="{X-s}" y="{Y-s}" width="{2*s}" height="{2*s}" rx="1.5" fill="{c}"/>' if cu else f'<circle cx="{X}" cy="{Y}" r="{s*.8}" fill="{c}"/>')
def raya(x,y,n=5,w=11,h=17,p=19):
    for i in range(n):
        X=x+i*p; q=f'M{X},{y+h} l{h*.7},-{h} h{w} l-{h*.7},{h} z'; G.append(f'<path d="{q}" fill="#FF1010"/>'); N.append(f'<path d="{q}" fill="#FF2A20"/>')
def codigo(x,y,n=6,h=16):
    for i in range(n): G.append(f'<rect x="{x+i*5.4-1}" y="{y}" width="5" height="{h}" fill="#FF1010"/>'); N.append(f'<rect x="{x+i*5.4}" y="{y}" width="2.6" height="{h}" fill="#FF8A78"/>')
G=[];N=[];RUTAS=[];LUCES=[]
def lote(o):
    y=lambda v:v+o
    # izquierda
    L(44,y(-10),44,y(38),0,y(64)); L(10,y(80),10,y(262),126,y(336),144,y(326),144,y(-10)); L(35,y(158),35,y(256),120,y(306),a=1,b=1,c='h')
    barra(114,y(-20),114,y(236),16); L(84,y(108),84,y(-10),a=1); L(86,y(130),86,y(258),122,y(280),a=1); L(0,y(342),26,y(357)); L(0,y(300),88,y(350),b=1)
    # centro izquierda
    L(268,y(18),194,y(62),194,y(150),168,y(166),168,y(320),226,y(354),262,y(334),262,y(78),290,y(62),290,y(-10),a=1)
    L(344,y(-10),344,y(50),318,y(66),318,y(220),c='m'); leds(224,y(108),2,14,8,3); L(364,y(-10),364,y(112),336,y(130),336,y(260),300,y(282),300,y(392),c='h',b=1)
    L(376,y(-10),376,y(104),c='h',b=1); L(391,y(-10),391,y(150),412,y(162),412,y(330),440,y(346),c='h')
    # derecha
    L(498,y(-10),413,y(40),413,y(98),430,y(108),430,y(230),462,y(250)); L(450,y(140),450,y(62),512,y(30),598,y(80),598,y(180),540,y(214),540,y(300),a=1)
    barra(434,y(42),510,y(-2),14,'#D00000'); codigo(474,y(78),3,34); leds(548,y(142),3,6,9,3); L(560,y(-10),560,y(14),648,y(66),648,y(150),670,y(163),670,y(-10)); L(711,y(142),690,y(130),690,y(-10),a=1)
    barra(690,y(154),730,y(176),15); L(616,y(188),482,y(265),482,y(300),528,y(326),590,y(290),a=1); L(633,y(224),633,y(296),655,y(284),672,y(294),720,y(266),a=1)
    # franja media
    L(0,y(384),52,y(414),52,y(470),20,y(488),20,y(600),108,y(652),108,y(740),b=1); L(0,y(410),30,y(428),b=1); L(76,y(372),190,y(438),190,y(560),160,y(578),160,y(700),a=1)
    L(210,y(380),210,y(520),236,y(535),236,y(640),b=1); L(226,y(372),226,y(500),252,y(515),252,y(760),c='m'); barra(134,y(470),134,y(560),13)
    L(282,y(410),282,y(600),306,y(614),306,y(800),c='h',a=1); L(324,y(290),324,y(560),350,y(575),350,y(690),c='h',b=1); leds(330,y(590),1,5,11,3); L(376,y(130),376,y(480),404,y(496),404,y(800),c='h',a=1)
    L(440,y(370),440,y(430),490,y(458),490,y(640),470,y(652),470,y(800),a=1); L(462,y(276),462,y(420),512,y(448),512,y(700),c='m'); leds(428,y(520),2,6,15,5,1)
    L(540,y(326),540,y(400),650,y(464),b=1); L(560,y(330),720,y(422)); L(532,y(470),532,y(560),600,y(600),600,y(720),a=1); raya(606,y(500)); L(586,y(560),612,y(545),655,y(570),686,y(552),703,y(562),b=1); L(720,y(600),640,y(646),640,y(800)); L(700,y(470),700,y(540),a=1,b=1)
    barra(18,y(690),78,y(726),16); L(0,y(640),60,y(674)); L(0,y(760),130,y(836)); codigo(256,y(720),4,26); leds(560,y(640),2,5,14,4.6,1); barra(428,y(700),428,y(790),14,'#E00000'); L(536,y(660),536,y(800),c='m',a=1)
lote(0); lote(800)
# hexágonos tenues y marcas de tablero
HX=[]
import math
a=34
for f in range(0,29):
    for c in range(0,14):
        x=c*a*1.5; y=f*a*math.sqrt(3)+(c%2)*a*math.sqrt(3)/2
        HX.append('M'+' L'.join(f'{x+a*math.cos(math.radians(60*k)):.1f},{y+a*math.sin(math.radians(60*k)):.1f}' for k in range(6))+' z')
AN=[(596,300,58),(92,872,50),(600,1130,64),(120,1400,56)]
HUD=''.join(f'<circle cx="{x}" cy="{y}" r="{r}" fill="#060000" fill-opacity=".72" stroke="#7A0008" stroke-width="1.5"/><circle cx="{x}" cy="{y}" r="{r*.62}" fill="none" stroke="#5A0006" stroke-width="1"/>'+''.join(f'<path d="M{x+math.cos(math.radians(k))*(r-6):.1f},{y+math.sin(math.radians(k))*(r-6):.1f} L{x+math.cos(math.radians(k))*(r-(1 if k%30 else -3)):.1f},{y+math.sin(math.radians(k))*(r-(1 if k%30 else -3)):.1f}" stroke="#C0101A" stroke-width="1.4"/>' for k in range(0,360,10)) for x,y,r in AN)
for x,y,q in ((16,16,1),(704,16,-1)): HUD+=f'<path d="M{x},{y+34} L{x},{y} L{x+34*q},{y}" fill="none" stroke="#FF2A20" stroke-width="2"/>'
# lo que se anima en la app: p = por donde corren los pulsos, l = luces, a = anillos
with open('circuitos.txt','w') as F:
    for q in RUTAS: F.write('p '+' '.join(f'{round(x)},{round(y)}' for x,y in q)+'\n')
    F.write('l '+' '.join(f'{round(x)},{round(y)}' for x,y in LUCES)+'\n'); F.write('a '+' '.join(f'{x},{y},{r}' for x,y,r in AN)+'\n')
svg=f'''<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}"><defs><filter id="g" x="-5%" y="-5%" width="110%" height="110%"><feGaussianBlur stdDeviation="6"/></filter><radialGradient id="f" cx=".5" cy=".4" r=".8"><stop offset="0" stop-color="#1A0002"/><stop offset="1" stop-color="#050000"/></radialGradient></defs>
<rect width="{W}" height="{H}" fill="url(#f)"/><path d="{' '.join(HX)}" fill="none" stroke="#FF1A1A" stroke-width="1" opacity=".13"/><g filter="url(#g)" opacity=".62">{''.join(G)}</g>{''.join(N)}{HUD}</svg>'''
open('f.html','w').write('<body style="margin:0;background:#000">'+svg)
