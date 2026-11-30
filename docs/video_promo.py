# Genera il video promozionale verticale di RadioSDR (1080x1920, 30 s) per WhatsApp.
# Grafica ricostruita nello stile dell'app (non sono registrazioni dello schermo).
# Uso: python3 video_promo.py output.mp4
import math, random, subprocess, sys, wave
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = sys.argv[1]
W, H, FPS, DUR = 1080, 1920, 30, 30.0
F = "/usr/share/fonts/truetype/dejavu/"
_FC = {}
def font(sz, bold=True, mono=False):
    k = (sz, bold, mono)
    if k not in _FC:
        name = "DejaVuSansMono-Bold.ttf" if mono else ("DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf")
        _FC[k] = ImageFont.truetype(F + name, sz)
    return _FC[k]

BG = (9, 13, 20); CARD = (22, 32, 41); CYAN = (79, 195, 247); AMBER = (255, 193, 7)
YEL = (255, 224, 130); GREEN = (102, 187, 106); LCD = (14, 42, 30); LCDT = (185, 246, 202)
GREY = (144, 164, 174); WHITE = (240, 244, 246); RED = (255, 82, 82); PINK = (234, 128, 252)

def ease(x): x = max(0.0, min(1.0, x)); return x * x * (3 - 2 * x)
def back(x):   # ingresso con piccolo rimbalzo
    x = max(0.0, min(1.0, x)); c = 1.7
    return 1 + (c + 1) * (x - 1) ** 3 + c * (x - 1) ** 2
def mix(c1, c2, a): return tuple(int(c1[i] + (c2[i] - c1[i]) * a) for i in range(3))

# ------------------------------------------------------------------ sfondo animato
rs = np.random.default_rng(7)
STARS = [(rs.uniform(0, W), rs.uniform(0, H), rs.uniform(0.5, 2.6), rs.uniform(4, 22)) for _ in range(140)]
VIGN = None
def background(t):
    global VIGN
    if VIGN is None:
        y, x = np.mgrid[0:H, 0:W]
        r = np.sqrt(((x - W / 2) / W) ** 2 + ((y - H * 0.45) / H) ** 2)
        g = np.clip(1 - r * 1.3, 0, 1)
        arr = np.zeros((H, W, 3), np.uint8)
        arr[..., 0] = (9 + 14 * g).astype(np.uint8); arr[..., 1] = (13 + 26 * g).astype(np.uint8); arr[..., 2] = (20 + 44 * g).astype(np.uint8)
        VIGN = Image.fromarray(arr)
    im = VIGN.copy()
    d = ImageDraw.Draw(im)
    for (x, y, s, v) in STARS:
        yy = (y - t * v) % H
        b = int(90 + 120 * (0.5 + 0.5 * math.sin(t * 2 + x)))
        d.ellipse([x - s, yy - s, x + s, yy + s], fill=(b // 2, int(b / 1.6), b))
    return im

def glow_line(im, pts, color, width=6, blur=10):
    if len(pts) < 2: return
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    ld.line(pts, fill=color + (200,), width=width * 3, joint="curve")
    layer = layer.filter(ImageFilter.GaussianBlur(blur))
    im.paste(layer, (0, 0), layer)
    ImageDraw.Draw(im).line(pts, fill=color, width=width, joint="curve")

def waves(im, cx, cy, t, color, n=3, maxr=220, speed=0.9, width=5):
    """Onde radio: cerchi che si allargano e svaniscono."""
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    for k in range(n):
        p = (t * speed + k / n) % 1.0
        r = 20 + p * maxr
        a = int(230 * (1 - p))
        ld.ellipse([cx - r, cy - r, cx + r, cy + r], outline=color + (a,), width=width)
    im.paste(layer, (0, 0), layer)

def arcs(im, cx, cy, t, color, direction=0, n=3, maxr=140):
    """Archi tipo simbolo wi-fi verso una direzione (gradi, 0 = su)."""
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    for k in range(n):
        p = (t * 1.1 + k / n) % 1.0
        r = 20 + p * maxr
        a = int(240 * (1 - p))
        ld.arc([cx - r, cy - r, cx + r, cy + r], direction - 90 - 40, direction - 90 + 40, fill=color + (a,), width=6)
    im.paste(layer, (0, 0), layer)

def caption(im, title, sub, t, y=140):
    """Titolo che entra parola per parola."""
    d = ImageDraw.Draw(im)
    sz = 78
    while d.textlength(title, font=font(sz)) > W - 90: sz -= 2
    f = font(sz)
    words = title.split()
    x = (W - d.textlength(title, font=f)) / 2
    for i, w in enumerate(words):
        a = ease((t - i * 0.09) / 0.35)
        if a > 0:
            dy = int((1 - back((t - i * 0.09) / 0.35)) * 50)
            d.text((x, y + dy), w, font=f, fill=mix(BG, WHITE, a))
        x += d.textlength(w + " ", font=f)
    if sub:
        a = ease((t - 0.35) / 0.4)
        fs = font(40, bold=False)
        lines = wrap(d, sub, fs, W - 140)
        for i, l in enumerate(lines):
            tw = d.textlength(l, font=fs)
            d.text(((W - tw) / 2, y + sz + 30 + i * 52), l, font=fs, fill=mix(BG, (176, 196, 206), a))

def wrap(d, text, f, maxw):
    words, lines, cur = text.split(), [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if d.textlength(t, font=f) > maxw and cur: lines.append(cur); cur = w
        else: cur = t
    if cur: lines.append(cur)
    return lines

def footer(im, idx, total=9):
    d = ImageDraw.Draw(im)
    d.text((70, H - 120), "RadioSDR", font=font(38), fill=CYAN)
    for k in range(total):
        x = W - 70 - (total - 1 - k) * 28
        d.ellipse([x - 7, H - 104, x + 7, H - 90], fill=CYAN if k == idx else (55, 71, 79))

def rrect(d, box, r, fill, outline=None, width=0):
    d.rounded_rectangle(box, r, fill=fill, outline=outline, width=width)

def zoom_in(im, t, s0=1.06):
    """Effetto 'camera' che si avvicina all'ingresso della scena."""
    s = s0 - (s0 - 1) * ease(t / 0.6)
    if s <= 1.001: return im
    w2, h2 = int(W / s), int(H / s)
    x0, y0 = (W - w2) // 2, (H - h2) // 2
    return im.crop((x0, y0, x0 + w2, y0 + h2)).resize((W, H), Image.BILINEAR)

rng = np.random.default_rng(3)
def spectrum_row(n, peaks):
    x = np.arange(n)
    v = -95 + rng.normal(0, 3.0, n)
    for (p, h, w) in peaks:
        v = np.maximum(v, -95 + h * np.exp(-((x - p) / w) ** 2) + rng.normal(0, 1.5, n))
    return v

PAL = None
def palette():
    global PAL
    if PAL is None:
        stops = [(0, (0, 0, 20)), (.15, (0, 0, 120)), (.35, (0, 120, 220)), (.5, (0, 200, 120)), (.65, (240, 230, 0)), (.82, (255, 60, 0)), (1, (255, 255, 255))]
        PAL = np.zeros((256, 3), np.uint8)
        for i in range(256):
            tt = i / 255
            for k in range(len(stops) - 1):
                if stops[k][0] <= tt <= stops[k + 1][0]:
                    f = (tt - stops[k][0]) / (stops[k + 1][0] - stops[k][0])
                    PAL[i] = [int(stops[k][1][j] + (stops[k + 1][1][j] - stops[k][1][j]) * f) for j in range(3)]
                    break
    return PAL

# ------------------------------------------------------------------ 0. introduzione
def s_intro(t, dur):
    im = background(t)
    d = ImageDraw.Draw(im)
    # telefono
    a = ease(t / 0.6)
    px0, py0, px1, py1 = 330, 360 + int((1 - a) * 120), 750, 1180 + int((1 - a) * 120)
    rrect(d, [px0, py0, px1, py1], 60, (30, 40, 52), outline=(90, 110, 125), width=6)
    rrect(d, [px0 + 22, py0 + 40, px1 - 22, py1 - 40], 40, (12, 18, 24))
    # mini spettro sullo schermo
    pts = []
    for i in range(60):
        x = px0 + 40 + i * (px1 - px0 - 80) / 59
        v = 0.15 + 0.7 * math.exp(-((i - 20) / 3) ** 2) + 0.5 * math.exp(-((i - 42) / 2.5) ** 2) + 0.08 * math.sin(i * 1.7 + t * 9)
        pts.append((x, py0 + 520 - v * 220 * ease((t - 1.0) / 0.5)))
    if t > 1.0: glow_line(im, pts, CYAN, 5, 8)
    d = ImageDraw.Draw(im)
    # chiavetta che si inserisce
    b = ease((t - 0.5) / 0.5)
    dy = int((1 - b) * 200)
    cx = (px0 + px1) / 2
    rrect(d, [cx - 50, py1 + 30 + dy, cx + 50, py1 + 190 + dy], 16, (60, 70, 80))
    d.rectangle([cx - 22, py1 + 2 + dy, cx + 22, py1 + 32 + dy], fill=(170, 175, 180))
    d.line([cx + 30, py1 + 190 + dy, cx + 30, py1 + 330 + dy], fill=(200, 205, 210), width=7)
    if t > 1.0: waves(im, cx + 30, py1 + 330, t, CYAN, n=4, maxr=330)
    # titolo
    c = ease((t - 1.4) / 0.6)
    if c > 0:
        layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
        ld = ImageDraw.Draw(layer)
        f = font(150); tw = ld.textlength("RadioSDR", font=f)
        ld.text(((W - tw) / 2, 120), "RadioSDR", font=f, fill=CYAN + (int(255 * c),))
        im.paste(layer.filter(ImageFilter.GaussianBlur(14)), (0, 0), layer.filter(ImageFilter.GaussianBlur(14)))
        im.paste(layer, (0, 0), layer)
        d = ImageDraw.Draw(im)
        txt = "Il telefono diventa un ricevitore radio"
        fs = font(46); tw = d.textlength(txt, font=fs)
        d.text(((W - tw) / 2, 300), txt, font=fs, fill=mix(BG, WHITE, c))
    return im

# ------------------------------------------------------------------ 1. radio FM
def s_fm(t, dur):
    im = background(t)
    caption(im, "Radio FM stereo", "nome della stazione e testi RDS, preferiti a un tocco", t)
    d = ImageDraw.Draw(im)
    x0, y0, x1, y1 = 60, 430, W - 60, 1660
    rrect(d, [x0, y0, x1, y1], 44, CARD)
    x0 += 40; x1 -= 40; y0 += 40
    for i, (b, c) in enumerate([("STEREO", GREEN), ("RDS", CYAN), ("TP", AMBER)]):
        bx = x0 + i * 190
        rrect(d, [bx, y0, bx + 170, y0 + 56], 10, c)
        d.text((bx + 18, y0 + 8), b, font=font(34), fill=(0, 0, 0))
    sw = t >= 1.7
    freq = "104,75" if sw else "101,30"
    d.text((x0, y0 + 90), freq, font=font(170, mono=True), fill=YEL)
    d.text((x0 + 690, y0 + 200), "MHz", font=font(50), fill=WHITE)
    d.text((x0, y0 + 300), "MUSICA 1" if sw else "RADIO IT", font=font(96, mono=True), fill=WHITE)
    d.text((x0, y0 + 420), "♪  Titolo del brano – Artista", font=font(40, bold=False), fill=(207, 216, 220))
    favs = [("RADIO IT", "101,30"), ("MUSICA 1", "104,75"), ("NEWS 24", "95,10"), ("CLASSICA", "88,40")]
    sx = int(-ease((t - 1.4) / 0.4) * 230)
    for i, (n, f) in enumerate(favs):
        bx = x0 + sx + i * 300
        sel = (i == 1) if sw else (i == 0)
        rrect(d, [bx, y0 + 510, bx + 280, y0 + 640], 24, (2, 119, 189) if sel else (38, 53, 68))
        d.text((bx + 22, y0 + 530), n, font=font(38), fill=WHITE)
        d.text((bx + 22, y0 + 585), f, font=font(32, bold=False), fill=(176, 190, 197))
    if 1.3 < t < 1.9:
        cx = x0 + sx + 300 + 140; cy = y0 + 590; r = int(25 + 40 * (t - 1.3) / 0.6)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=WHITE, width=5)
    # visualizzatore audio
    bars = 24; bw = (x1 - x0) / bars
    for i in range(bars):
        h = 40 + 380 * abs(math.sin(t * 6 + i * 0.7) * math.sin(t * 2.3 + i * 0.31)) * (0.4 + 0.6 * math.exp(-((i - 9) / 9) ** 2))
        bx = x0 + i * bw
        col = mix(CYAN, PINK, i / bars)
        rrect(d, [bx + 4, y1 - 60 - h, bx + bw - 4, y1 - 60], 8, col)
    footer(im, 1)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 2. aerei in ascolto
DIALOG = [(0.35, 1.95, "PILOTA", "Villafranca Tower, RSD101, ready for departure runway 04"),
          (2.05, 3.85, "TORRE", "RSD101, wind 040 degrees 6 knots, runway 04 cleared for take-off"),
          (3.95, 5.6, "PILOTA", "Cleared for take-off runway 04, RSD101")]
def s_atc(t, dur):
    im = background(t)
    caption(im, "Ascolta gli aerei", "torre di controllo, avvicinamento e ATIS in AM", t)
    d = ImageDraw.Draw(im)
    # scena: cielo al tramonto, pista in prospettiva, torre, aereo che decolla
    sx0, sy0, sx1, sy1 = 60, 400, W - 60, 1010
    sky = Image.new("RGB", (sx1 - sx0, sy1 - sy0))
    arr = np.zeros((sy1 - sy0, sx1 - sx0, 3), np.uint8)
    yy = np.linspace(0, 1, sy1 - sy0)[:, None]
    arr[..., 0] = (20 + 160 * yy ** 2).astype(np.uint8); arr[..., 1] = (30 + 70 * yy ** 2).astype(np.uint8); arr[..., 2] = (70 + 40 * (1 - yy)).astype(np.uint8)
    sky = Image.fromarray(arr)
    sd = ImageDraw.Draw(sky)
    sw, shh = sky.size
    hor = int(shh * 0.72)
    sd.rectangle([0, hor, sw, shh], fill=(26, 32, 30))
    # montagne lontane
    sd.polygon([(0, hor), (120, hor - 60), (260, hor - 20), (420, hor - 95), (600, hor - 30), (760, hor - 80), (sw, hor - 25), (sw, hor)], fill=(40, 40, 70))
    # pista in prospettiva
    vx = sw * 0.62
    sd.polygon([(vx - 8, hor), (vx + 8, hor), (sw * 0.95, shh), (sw * 0.30, shh)], fill=(55, 58, 62))
    for k in range(7):
        q = (k / 7 + t * 0.35) % 1.0
        ya = hor + (shh - hor) * q ** 2; yb = hor + (shh - hor) * min(1, (q + 0.05)) ** 2
        xa = vx + (sw * 0.625 - vx) * q ** 2
        sd.line([xa, ya, vx + (sw * 0.625 - vx) * min(1, q + 0.05) ** 2, yb], fill=(230, 230, 230), width=max(1, int(6 * q)))
    # torre di controllo
    tx = 150
    sd.rectangle([tx - 18, hor - 150, tx + 18, hor], fill=(70, 78, 88))
    sd.polygon([(tx - 55, hor - 150), (tx + 55, hor - 150), (tx + 42, hor - 205), (tx - 42, hor - 205)], fill=(90, 160, 200))
    sd.rectangle([tx - 48, hor - 215, tx + 48, hor - 205], fill=(70, 78, 88))
    # aereo che decolla
    p = ease((t - 2.2) / 3.0)
    ax = sw * 0.70 + p * sw * 0.45; ay = hor + 30 - p * shh * 0.75
    sc = 1.0 - 0.45 * p
    ang = -math.radians(12 + 8 * p)
    body = [(-90, -8), (70, -10), (95, 0), (70, 10), (-90, 8)]
    wing = [(-10, 0), (25, 0), (-30, 70), (-50, 70)]
    wing2 = [(-10, 0), (25, 0), (-30, -55), (-50, -55)]
    tail = [(-90, 0), (-70, 0), (-95, -40), (-105, -40)]
    def tr(poly): return [(ax + sc * (x * math.cos(ang) - y * math.sin(ang)), ay + sc * (x * math.sin(ang) + y * math.cos(ang))) for x, y in poly]
    for poly in (wing2, body, wing, tail): sd.polygon(tr(poly), fill=(235, 238, 242))
    mask = Image.new("L", sky.size, 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, sw, shh], 36, fill=255)
    im.paste(sky, (sx0, sy0), mask)
    # onde radio da chi sta parlando
    speaker = None
    for (a0, a1, who, _) in DIALOG:
        if a0 <= t <= a1: speaker = who
    if speaker == "TORRE": arcs(im, sx0 + tx, sy0 + hor - 230, t, (120, 220, 255), 30, maxr=180)
    if speaker == "PILOTA": arcs(im, sx0 + ax, sy0 + ay - 30, t, YEL, -40, maxr=170)
    d = ImageDraw.Draw(im)
    # display del palmare
    by0 = 1040
    rrect(d, [60, by0, W - 60, by0 + 200], 26, LCD, outline=AMBER, width=5)
    rx = speaker is not None
    d.text((95, by0 + 25), "A", font=font(64), fill=LCDT)
    d.ellipse([100, by0 + 112, 128, by0 + 140], fill=(0, 230, 118) if rx else (27, 59, 44))
    d.text((180, by0 + 20), "AEREO CH-001 · AM · 8,33 kHz", font=font(30), fill=(150, 210, 170))
    d.text((180, by0 + 58), "118,650", font=font(92, mono=True), fill=LCDT)
    d.text((640, by0 + 90), "VRN TWR", font=font(46), fill=LCDT)
    # forma d'onda della voce
    wy = by0 + 270
    rrect(d, [60, wy - 50, W - 60, wy + 50], 20, (16, 24, 32))
    pts = []
    for i in range(200):
        x = 80 + i * (W - 160) / 199
        amp = 40 if rx else 3
        v = amp * math.sin(i * 0.9 + t * 30) * abs(math.sin(i * 0.13 + t * 7)) * (0.5 + 0.5 * math.sin(i * 0.05 + t * 3))
        pts.append((x, wy + v))
    d.line(pts, fill=YEL if speaker == "PILOTA" else (CYAN if speaker else (60, 80, 90)), width=4)
    # fumetti del dialogo
    yb = 1380
    shown = [x for x in DIALOG if t >= x[0]][-2:]
    cy_ = yb
    for (a0, a1, who, txt) in shown:
        a = back((t - a0) / 0.35)
        left = who == "PILOTA"
        col = (70, 55, 10) if left else (10, 45, 70)
        edge = YEL if left else CYAN
        f = font(34, bold=False)
        lines = wrap(d, txt, f, 760)
        hh = 70 + 46 * len(lines)
        bx0 = 70 if left else W - 70 - 860
        by = cy_ + int((1 - a) * 40)
        cy_ += hh + 24
        if a <= 0: continue
        rrect(d, [bx0, by, bx0 + 860, by + hh], 28, col, outline=edge, width=3)
        d.text((bx0 + 26, by + 14), "✈ PILOTA" if left else "TORRE", font=font(30), fill=edge)
        for i, l in enumerate(lines):
            d.text((bx0 + 26, by + 58 + i * 46), l, font=f, fill=WHITE)
    d.text((70, H - 175), "dialogo dimostrativo · TWR 118,650 · GND 121,750 · ATIS 124,130 · APP 118,550", font=font(24, bold=False), fill=GREY)
    footer(im, 2)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 3. ADS-B con radar
PLANES = [((-0.1, 0.25), (1.1, 0.55), "RSD101", "FL350"), ((0.2, 1.1), (0.75, -0.1), "RSD202", "FL120"),
          ((1.1, 0.15), (-0.1, 0.75), "RSD303", "FL380"), ((0.9, 1.1), (0.35, 0.0), "RSD404", "FL060")]
MAPBASE = None
def s_adsb(t, dur):
    global MAPBASE
    im = background(t)
    caption(im, "Aerei sulla mappa", "ADS-B in tempo reale: rotta, quota e velocità", t)
    x0, y0, x1, y1 = 60, 400, W - 60, 1660
    mw, mh = x1 - x0, 920
    if MAPBASE is None:
        MAPBASE = Image.new("RGB", (mw, mh), (18, 26, 32))
        md = ImageDraw.Draw(MAPBASE)
        random.seed(4)
        for _ in range(30):
            a = (random.random() * mw, random.random() * mh); b = (a[0] + random.uniform(-500, 500), a[1] + random.uniform(-500, 500))
            md.line([a, b], fill=(40, 52, 60), width=random.choice([2, 3, 5]))
        md.ellipse([40, 420, 240, 840], fill=(24, 52, 80))
        cx, cy = mw / 2, mh / 2
        for r in (140, 280, 420):
            md.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(40, 90, 70), width=2)
        md.line([cx, 0, cx, mh], fill=(35, 70, 55), width=1); md.line([0, cy, mw, cy], fill=(35, 70, 55), width=1)
    m = MAPBASE.copy().convert("RGBA")
    cx, cy = mw / 2, mh / 2
    # fascio radar che ruota
    sweep = Image.new("RGBA", (mw, mh), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sweep)
    ang = (t * 140) % 360
    for k in range(30):
        a2 = ang - k * 1.5
        sd.pieslice([cx - 700, cy - 700, cx + 700, cy + 700], a2 - 1.5, a2, fill=(80, 255, 140, int(70 * (1 - k / 30))))
    m = Image.alpha_composite(m, sweep)
    md = ImageDraw.Draw(m)
    md.ellipse([cx - 14, cy - 14, cx + 14, cy + 14], fill=GREEN)
    for i, (a, b, cs, fl) in enumerate(PLANES):
        p = ((t * 0.11 + i * 0.23) % 1.0)
        px = (a[0] + (b[0] - a[0]) * p) * mw; py = (a[1] + (b[1] - a[1]) * p) * mh
        hdg = math.atan2(b[0] - a[0], -(b[1] - a[1]))
        trl = [((a[0] + (b[0] - a[0]) * q) * mw, (a[1] + (b[1] - a[1]) * q) * mh) for q in np.linspace(max(0, p - 0.18), p, 12)]
        md.line(trl, fill=(200, 160, 20), width=4)
        s = 28 if i else 34
        shape = [(0, -s), (s * 0.25, -s * 0.2), (s, s * 0.25), (s * 0.2, s * 0.15), (s * 0.15, s * 0.7), (s * 0.45, s), (0, s * 0.85),
                 (-s * 0.45, s), (-s * 0.15, s * 0.7), (-s * 0.2, s * 0.15), (-s, s * 0.25), (-s * 0.25, -s * 0.2)]
        rot = [(px + x * math.cos(hdg) - y * math.sin(hdg), py + x * math.sin(hdg) + y * math.cos(hdg)) for x, y in shape]
        if i == 0: md.ellipse([px - 46, py - 46, px + 46, py + 46], outline=CYAN, width=4)
        md.polygon(rot, fill=AMBER, outline=(0, 0, 0))
        md.text((px - 50, py + 38), cs, font=font(30), fill=WHITE)
        md.text((px - 44, py + 72), fl, font=font(26, bold=False), fill=(220, 220, 220))
    md.text((mw - 210, mh - 40), "illustrazione", font=font(24, bold=False), fill=(100, 110, 120))
    mask = Image.new("L", (mw, mh), 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, mw, mh], 36, fill=255)
    im.paste(m.convert("RGB"), (x0, y0), mask)
    d = ImageDraw.Draw(im)
    a = back((t - 0.6) / 0.4)
    if a > 0:
        yy = y0 + mh + 30 + int((1 - a) * 60)
        rrect(d, [x0, yy, x1, y1], 30, (22, 49, 74), outline=CYAN, width=3)
        d.text((x0 + 30, yy + 22), "RSD101", font=font(56), fill=YEL)
        d.text((x0 + 300, yy + 38), "Info volo ›", font=font(32), fill=CYAN)
        d.text((x0 + 30, yy + 105), "Quota 10.668 m · 860 km/h", font=font(38, bold=False), fill=WHITE)
        d.text((x0 + 30, yy + 160), "42 km verso NE · in salita", font=font(34, bold=False), fill=GREY)
    footer(im, 3)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 4. TPMS
TYRES = [(-1, -1, "2,4 bar", "22 °C", False), (1, -1, "2,4 bar", "23 °C", False), (-1, 1, "2,3 bar", "24 °C", False), (1, 1, "1,9 bar", "25 °C", True)]
def s_tpms(t, dur):
    im = background(t)
    caption(im, "Pressione pneumatici", "i sensori TPMS delle ruote trasmettono a 433 MHz", t)
    d = ImageDraw.Draw(im)
    cx, cy = W / 2, 1000
    # auto vista dall'alto
    a = ease(t / 0.5)
    bw, bh = 300, 620
    oy = int((1 - a) * 200)
    rrect(d, [cx - bw / 2, cy - bh / 2 + oy, cx + bw / 2, cy + bh / 2 + oy], 110, (200, 40, 55))
    rrect(d, [cx - bw / 2 + 30, cy - 170 + oy, cx + bw / 2 - 30, cy - 50 + oy], 30, (40, 60, 80))     # parabrezza
    rrect(d, [cx - bw / 2 + 40, cy + 150 + oy, cx + bw / 2 - 40, cy + 230 + oy], 26, (40, 60, 80))    # lunotto
    rrect(d, [cx - bw / 2 + 40, cy - 40 + oy, cx + bw / 2 - 40, cy + 130 + oy], 20, (170, 30, 45))    # tetto
    for (sx, sy, pr, tc, warn) in TYRES:
        tx = cx + sx * (bw / 2 + 8); ty = cy + sy * 190 + oy
        rrect(d, [tx - 32, ty - 70, tx + 32, ty + 70], 14, (25, 25, 28))
    # ogni ruota trasmette e mostra la sua pressione
    for i, (sx, sy, pr, tc, warn) in enumerate(TYRES):
        t0 = 0.5 + i * 0.45
        if t < t0: continue
        tx = cx + sx * (bw / 2 + 8); ty = cy + sy * 190 + oy
        waves(im, tx, ty, t - t0, AMBER if warn else CYAN, n=2, maxr=110, speed=1.4, width=4)
        b = back((t - t0 - 0.15) / 0.35)
        if b <= 0: continue
        d = ImageDraw.Draw(im)
        bx = tx + sx * 60 - (270 if sx < 0 else 0)
        by = ty - 70
        col = (90, 60, 10) if warn else (22, 49, 74)
        edge = AMBER if warn else CYAN
        w_ = 270 * b
        rrect(d, [bx + (270 - w_) * (sx < 0), by, bx + (270 - w_) * (sx < 0) + w_, by + 140], 24, col, outline=edge, width=3)
        if b > 0.8:
            d.text((bx + 22, by + 14), pr, font=font(54), fill=YEL if not warn else AMBER)
            d.text((bx + 22, by + 82), ("⚠ bassa · " if warn else "") + tc, font=font(32, bold=False), fill=WHITE)
    d = ImageDraw.Draw(im)
    txt = "Toyota · Renault · Citroën · Ford · Hyundai · BMW · Mercedes … oltre 30 sistemi"
    for i, l in enumerate(wrap(d, txt, font(34, bold=False), W - 160)):
        tw = d.textlength(l, font=font(34, bold=False))
        d.text(((W - tw) / 2, 1480 + i * 48), l, font=font(34, bold=False), fill=GREY)
    footer(im, 4)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 5. stazione meteo e barometro
def s_baro(t, dur):
    im = background(t)
    caption(im, "Meteo e barometri", "temperatura, umidità, vento, pioggia e pressione dai sensori di casa", t)
    d = ImageDraw.Draw(im)
    cx, cy, r = W / 2, 860, 330
    # quadrante del barometro
    d.ellipse([cx - r - 18, cy - r - 18, cx + r + 18, cy + r + 18], fill=(150, 120, 60))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(245, 238, 220))
    lo, hi, a0, a1 = 960, 1060, 150, 390   # angoli in gradi (0 = destra)
    for v in range(lo, hi + 1, 5):
        ang = math.radians(a0 + (v - lo) / (hi - lo) * (a1 - a0))
        l = 40 if v % 20 == 0 else 20
        d.line([cx + (r - 15) * math.cos(ang), cy + (r - 15) * math.sin(ang), cx + (r - 15 - l) * math.cos(ang), cy + (r - 15 - l) * math.sin(ang)],
               fill=(40, 40, 40), width=4 if v % 20 == 0 else 2)
        if v % 20 == 0:
            f = font(28); s = str(v); tw = d.textlength(s, font=f)
            d.text((cx + (r - 95) * math.cos(ang) - tw / 2, cy + (r - 95) * math.sin(ang) - 16), s, font=f, fill=(40, 40, 40))
    for lab, v in (("TEMPESTA", 965), ("PIOGGIA", 990), ("VARIABILE", 1010), ("BEL TEMPO", 1030), ("SECCO", 1052)):
        ang = math.radians(a0 + (v - lo) / (hi - lo) * (a1 - a0))
        f = font(20); tw = d.textlength(lab, font=f)
        d.text((cx + (r - 175) * math.cos(ang) - tw / 2, cy + (r - 175) * math.sin(ang) - 10), lab, font=f, fill=(120, 90, 40))
    val = 975 + (1013.2 - 975) * back(t / 1.4) if t < 1.4 else 1013.2 + 0.6 * math.sin(t * 3) * math.exp(-(t - 1.4))
    ang = math.radians(a0 + (val - lo) / (hi - lo) * (a1 - a0))
    d.line([cx - 40 * math.cos(ang), cy - 40 * math.sin(ang), cx + (r - 50) * math.cos(ang), cy + (r - 50) * math.sin(ang)], fill=(170, 30, 30), width=9)
    d.ellipse([cx - 22, cy - 22, cx + 22, cy + 22], fill=(60, 50, 40))
    s = f"{val:.1f} hPa".replace(".", ",")
    tw = d.textlength(s, font=font(50)); d.text((cx - tw / 2, cy + 120), s, font=font(50), fill=(40, 40, 40))
    # sensore che trasmette
    waves(im, W - 150, 470, t, CYAN, n=3, maxr=120)
    d = ImageDraw.Draw(im)
    rrect(d, [W - 185, 440, W - 115, 520], 14, (220, 225, 230))
    d.text((W - 172, 455), "°C", font=font(34), fill=(40, 60, 80))
    # andamento della pressione nelle ultime 24 ore
    gy0, gy1 = 1240, 1420
    rrect(d, [60, gy0 - 20, W - 60, gy1 + 50], 26, CARD)
    d.text((90, gy0 - 8), "Pressione ultime 24 ore", font=font(28, bold=False), fill=GREY)
    n = int(120 * ease((t - 0.4) / 1.6))
    pts = [(100 + i * (W - 200) / 119, gy1 - 20 - (40 + 60 * math.sin(i / 22) + 25 * math.sin(i / 7)) ) for i in range(n)]
    if len(pts) > 1: glow_line(im, pts, CYAN, 5, 8)
    d = ImageDraw.Draw(im)
    # valori
    vals = [("18,4 °C", "temperatura", AMBER), ("62 %", "umidità", CYAN), ("12 km/h NE", "vento", GREEN), ("0,4 mm", "pioggia", PINK)]
    cw = (W - 120 - 3 * 20) / 4
    for i, (v, l, c) in enumerate(vals):
        a = back((t - 0.6 - i * 0.18) / 0.35)
        if a <= 0: continue
        bx = 60 + i * (cw + 20); by = 1510 + int((1 - a) * 50)
        rrect(d, [bx, by, bx + cw, by + 150], 22, (30, 42, 54), outline=c, width=3)
        f = font(36 if len(v) < 8 else 28); tw = d.textlength(v, font=f)
        d.text((bx + (cw - tw) / 2, by + 28), v, font=f, fill=c)
        tw = d.textlength(l, font=font(26, bold=False)); d.text((bx + (cw - tw) / 2, by + 95), l, font=font(26, bold=False), fill=GREY)
    footer(im, 5)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 6. spettro e cascata
WFS = None
def s_spec(t, dur):
    global WFS
    im = background(t)
    caption(im, "Vedi i segnali nell'aria", "spettro e cascata da 24 a 1766 MHz", t)
    d = ImageDraw.Draw(im)
    x0, y0, x1, y1 = 60, 400, W - 60, 1660
    w = (x1 - x0) // 2; h = (y1 - y0 - 420) // 2
    peaks = [(80, 45, 4), (175, 55, 6), (300, 32, 3), (390, 48, 5)]
    def rowp(tt): return [(p + 5 * math.sin(tt * 2 + i), hh * (0.6 + 0.4 * abs(math.sin(tt * 1.3 + i))), ww) for i, (p, hh, ww) in enumerate(peaks)]
    if WFS is None:
        WFS = np.zeros((h, w), np.float32)
        for k in range(h): WFS[k] = spectrum_row(w, rowp(-k / 30))
    WFS[1:] = WFS[:-1]; WFS[0] = spectrum_row(w, rowp(t))
    if int(t * 2.5) % 3 == 0: WFS[0] = np.maximum(WFS[0], -95 + 42 * np.exp(-((np.arange(w) - w * 0.7) / 3) ** 2))
    idx = np.clip((WFS + 100) / 55 * 255, 0, 255).astype(np.uint8)
    wf = Image.fromarray(palette()[idx]).resize((x1 - x0, h * 2), Image.NEAREST)
    mask = Image.new("L", wf.size, 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, wf.width, wf.height], 30, fill=255)
    im.paste(wf, (x0, y0 + 400), mask)
    rrect(d, [x0, y0, x1, y0 + 380], 30, (11, 15, 20))
    v = WFS[0]
    pts = [(x0 + i * 2, y0 + 370 - (v[i] + 100) / 65 * 360) for i in range(w)]
    pts = [(x, max(y0 + 10, min(y0 + 370, y))) for x, y in pts]
    d.polygon(pts + [(x1, y0 + 370), (x0, y0 + 370)], fill=(20, 50, 70))
    glow_line(im, pts, CYAN, 3, 6)
    d = ImageDraw.Draw(im)
    pk = max(range(w), key=lambda i: v[i])
    px = x0 + pk * 2
    d.polygon([(px, y0 + 20), (px - 16, y0 - 8), (px + 16, y0 - 8)], fill=YEL)
    footer(im, 6)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 7. ISS
def s_iss(t, dur):
    im = Image.new("RGB", (W, H), (3, 6, 14))
    d = ImageDraw.Draw(im)
    for (x, y, s, v) in STARS:
        yy = (y - t * v * 0.3) % H
        d.ellipse([x - s * 0.8, yy - s * 0.8, x + s * 0.8, yy + s * 0.8], fill=(200, 210, 230))
    # bordo della Terra con atmosfera
    R = 1500; ex, ey = W / 2, H + 1080
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([ex - R - 40, ey - R - 40, ex + R + 40, ey + R + 40], fill=(60, 150, 255, 140))
    glow = glow.filter(ImageFilter.GaussianBlur(30))
    im.paste(glow, (0, 0), glow)
    d = ImageDraw.Draw(im)
    d.ellipse([ex - R, ey - R, ex + R, ey + R], fill=(16, 60, 120))
    for k in range(6):
        cxk = ex - 600 + k * 260 + t * 15
        d.ellipse([cxk - 120, ey - R + 60 + (k % 2) * 40, cxk + 160, ey - R + 120 + (k % 2) * 40], fill=(40, 110, 80))
    caption(im, "La Stazione Spaziale", "passaggi previsti, Doppler automatico, voce e APRS dalla ISS", t)
    # la ISS che attraversa la scena
    p = t / dur
    ix = -150 + p * (W + 300); iy = 720 + 160 * math.sin(p * math.pi - math.pi / 2) * -1
    trail = [(-150 + q * (W + 300), 720 + 160 * math.sin(q * math.pi - math.pi / 2) * -1) for q in np.linspace(max(0, p - 0.25), p, 20)]
    glow_line(im, trail, PINK, 4, 10)
    d = ImageDraw.Draw(im)
    d.rectangle([ix - 50, iy - 12, ix + 50, iy + 12], fill=(220, 220, 225))
    for sx in (-1, 1):
        for k in (0, 1):
            x0 = ix + sx * (60 + k * 70)
            d.rectangle([min(x0, x0 + sx * 60), iy - 55, max(x0, x0 + sx * 60), iy + 55], fill=(40, 70, 160), outline=(200, 200, 220))
    arcs(im, ix, iy + 70, t, PINK, 180, maxr=160)
    d = ImageDraw.Draw(im)
    el = int(10 + 57 * math.sin(math.pi * p)); dop = 3.3 * math.cos(math.pi * p)
    rrect(d, [70, 1050, W - 70, 1500], 30, (14, 22, 36), outline=PINK, width=3)
    d.text((110, 1080), f"Elevazione {el}°", font=font(58), fill=GREEN)
    d.text((110, 1165), f"Doppler {dop:+.1f} kHz".replace(".", ","), font=font(48, bold=False), fill=WHITE)
    d.text((110, 1240), "145,800 voce / SSTV · 145,825 APRS", font=font(34, bold=False), fill=GREY)
    d.text((110, 1310), "Prossimi passaggi", font=font(32), fill=(176, 196, 206))
    d.text((110, 1360), "mar 21:42  67°   ·   mer 05:10  31°", font=font(36, bold=False), fill=YEL)
    d.text((110, 1420), "+ satelliti meteo Meteor-M", font=font(30, bold=False), fill=GREY)
    footer(im, 7)
    return zoom_in(im, t)

# ------------------------------------------------------------------ 8. tutto in un'app + chiusura
TILES = [("FM", "Radio FM", CYAN), ("✈", "Aerei", AMBER), ("PMR", "PMR446", GREEN), ("⚓", "Nautica", CYAN), ("CB", "CB 27 MHz", AMBER),
         ("APRS", "APRS", GREEN), ("°C", "Meteo", CYAN), ("bar", "TPMS", AMBER), ("ISS", "Satelliti", PINK)]
def s_final(t, dur):
    im = background(t)
    if t < 1.5:
        caption(im, "Tutto in un'app", "", t, y=170)
        d = ImageDraw.Draw(im)
        waves(im, W / 2, 1000, t, (40, 90, 120), n=3, maxr=650, speed=0.5, width=3)
        d = ImageDraw.Draw(im)
        gw = (W - 120 - 2 * 30) / 3
        for i, (ic, lab, col) in enumerate(TILES):
            a = back((t - i * 0.06) / 0.25)
            if a <= 0: continue
            r, c = divmod(i, 3)
            bx = 60 + c * (gw + 30); by = 360 + r * (gw + 110)
            s = max(0.2, a)
            cxx, cyy = bx + gw / 2, by + gw / 2
            hw = gw * s / 2
            rrect(d, [cxx - hw, cyy - hw, cxx + hw, cyy + hw], 40, (30, 42, 54), outline=col, width=5)
            f = font(int(84 * s) if len(ic) <= 2 else int(64 * s))
            tw = d.textlength(ic, font=f)
            d.text((cxx - tw / 2, cyy - 46 * s), ic, font=f, fill=col)
            fl = font(36, bold=False); tw = d.textlength(lab, font=fl)
            d.text((cxx - tw / 2, by + gw + 18), lab, font=fl, fill=WHITE)
        footer(im, 8)
        return im
    # chiusura
    tt = t - 1.5
    a = ease(tt / 0.35)
    pts = [(90 + i * (W - 180) / 160, 640 + 100 * math.sin(i / 5.0 + t * 3) * math.exp(-((i - 80) ** 2) / 900)) for i in range(160)]
    glow_line(im, pts, CYAN, 7, 12)
    d = ImageDraw.Draw(im)
    f = font(150); tw = d.textlength("RadioSDR", font=f)
    d.text(((W - tw) / 2, 800), "RadioSDR", font=f, fill=mix(BG, WHITE, a))
    for i, (txt, sz, col) in enumerate([("Un solo telefono,", 54, WHITE), ("decine di modi di ascoltare la radio", 46, WHITE),
                                         ("Open source · solo ricezione", 40, CYAN), ("Android + chiavetta USB RTL-SDR", 36, GREY)]):
        b = ease((tt - 0.1 - i * 0.08) / 0.25)
        ff = font(sz, bold=i < 2); tw = d.textlength(txt, font=ff)
        d.text(((W - tw) / 2, 1030 + i * 80 + (i >= 2) * 40), txt, font=ff, fill=mix(BG, col, b))
    return im

SCENES = [(0.0, 3.0, s_intro), (3.0, 6.0, s_fm), (6.0, 11.8, s_atc), (11.8, 15.0, s_adsb), (15.0, 18.4, s_tpms),
          (18.4, 21.8, s_baro), (21.8, 24.2, s_spec), (24.2, 27.0, s_iss), (27.0, 30.0, s_final)]
XF = 0.3

# ------------------------------------------------------------------ musica (nessun effetto tra le scene)
def make_audio(path):
    sr = 44100
    n = int(sr * DUR); tt = np.arange(n) / sr
    out = np.zeros(n)
    chords = [[261.6, 329.6, 392.0], [220.0, 261.6, 329.6], [174.6, 220.0, 261.6], [196.0, 246.9, 293.7]]
    beat = 0.47
    for k in range(int(DUR / (8 * beat)) + 1):
        s0 = int(k * 8 * beat * sr); s1 = min(n, s0 + int((8 * beat + 0.6) * sr))
        if s0 >= n: break
        seg = tt[s0:s1] - tt[s0]
        env = np.minimum(1, seg / 0.8) * np.exp(-seg / 6)
        for f in chords[k % 4]:
            for det in (-0.6, 0.6):
                out[s0:s1] += 0.032 * env * np.sin(2 * np.pi * (f / 2 + det) * seg)
        out[s0:s1] += 0.05 * env * np.sin(2 * np.pi * chords[k % 4][0] / 4 * seg)    # basso
        for j in range(8):
            p0 = s0 + int(j * beat * sr)
            if p0 >= n: break
            ln = min(int(0.45 * sr), n - p0); st = np.arange(ln) / sr
            f = chords[k % 4][j % 3] * (2 if j % 4 < 2 else 1)
            out[p0:p0 + ln] += 0.05 * np.exp(-st * 7) * np.sin(2 * np.pi * f * st)
            # cassa morbida sui tempi forti
            if j % 2 == 0:
                kl = min(int(0.18 * sr), n - p0); ks = np.arange(kl) / sr
                out[p0:p0 + kl] += 0.10 * np.exp(-ks * 25) * np.sin(2 * np.pi * (55 + 60 * np.exp(-ks * 40)) * ks)
    fade = np.clip((DUR - tt) / 1.5, 0, 1) * np.minimum(1, tt / 0.3)
    out *= fade
    out = out / np.max(np.abs(out)) * 0.6
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((out * 32767).astype(np.int16).tobytes())

def frame_at(t):
    for i, (s, e, fn) in enumerate(SCENES):
        if s <= t < e:
            img = fn(t - s, e - s)
            if i + 1 < len(SCENES) and t > e - XF:
                s2, e2, fn2 = SCENES[i + 1]
                img2 = fn2(0.0, e2 - s2)
                img = Image.blend(img, img2, ease((t - (e - XF)) / XF))
            return img
    return SCENES[-1][2](SCENES[-1][1] - SCENES[-1][0] - 0.01, 1)

if __name__ == "__main__":
    wav = OUT + ".wav"
    make_audio(wav)
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
           "-i", wav, "-c:v", "libx264", "-preset", "medium", "-crf", "22", "-maxrate", "4M", "-bufsize", "8M",
           "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.1", "-c:a", "aac", "-b:a", "128k",
           "-movflags", "+faststart", "-shortest", OUT]
    p = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    for k in range(int(DUR * FPS)):
        p.stdin.write(frame_at(k / FPS).tobytes())
    p.stdin.close(); p.wait()
    print("ok", OUT)
