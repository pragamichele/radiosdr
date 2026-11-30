# Genera un video promozionale verticale (1080x1920, 30 s) per WhatsApp.
# Grafica ricostruita nello stile dell'app (non sono registrazioni dello schermo).
# Uso: python3 video_promo.py output.mp4
import math, random, subprocess, sys, wave
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = sys.argv[1]
W, H, FPS, DUR = 1080, 1920, 30, 30.0
F = "/usr/share/fonts/truetype/dejavu/"
def font(sz, bold=True, mono=False):
    name = "DejaVuSansMono-Bold.ttf" if mono else ("DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf")
    return ImageFont.truetype(F + name, sz)

BG = (14, 19, 24); CARD = (22, 32, 41); CYAN = (79, 195, 247); AMBER = (255, 193, 7)
YEL = (255, 224, 130); GREEN = (102, 187, 106); LCD = (14, 42, 30); LCDT = (185, 246, 202)
GREY = (144, 164, 174); WHITE = (240, 244, 246); RED = (255, 82, 82)

def ease(x): x = max(0.0, min(1.0, x)); return x * x * (3 - 2 * x)

def base(caption, sub, t, idx):
    im = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(im)
    # leggero gradiente
    for y in range(0, H, 8):
        c = int(10 * y / H)
        d.rectangle([0, y, W, y + 8], fill=(14 + c, 19 + c, 26 + c))
    a = ease(t / 0.4)
    dy = int((1 - a) * 40)
    if caption:
        sz = 76
        while d.textlength(caption, font=font(sz)) > W - 100: sz -= 2
        tw = d.textlength(caption, font=font(sz))
        d.text(((W - tw) / 2, 170 + dy + (76 - sz) / 2), caption, font=font(sz), fill=WHITE)
    if sub:
        f = font(40, bold=False)
        lines = wrap(d, sub, f, W - 140)
        for i, l in enumerate(lines):
            tw = d.textlength(l, font=f)
            d.text(((W - tw) / 2, 275 + dy + i * 52), l, font=f, fill=GREY)
    # piè di pagina: logo e avanzamento
    d.text((70, H - 130), "RadioSDR", font=font(40), fill=CYAN)
    for k in range(8):
        x = W - 70 - (7 - k) * 30
        d.ellipse([x - 7, H - 112, x + 7, H - 98], fill=CYAN if k == idx else (55, 71, 79))
    return im, d

def wrap(d, text, f, maxw):
    words, lines, cur = text.split(), [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if d.textlength(t, font=f) > maxw and cur: lines.append(cur); cur = w
        else: cur = t
    if cur: lines.append(cur)
    return lines

def rrect(d, box, r, fill, outline=None, width=0):
    d.rounded_rectangle(box, r, fill=fill, outline=outline, width=width)

def card(d, y0=430, y1=1640):
    rrect(d, [60, y0, W - 60, y1], 44, CARD)
    return (90, y0 + 30, W - 90, y1 - 30)

rng = np.random.default_rng(3)
def spectrum_row(n, t, peaks):
    x = np.arange(n)
    v = -95 + rng.normal(0, 3.2, n)
    for (p, h, w) in peaks:
        v = np.maximum(v, -95 + h * np.exp(-((x - p) / w) ** 2) + rng.normal(0, 1.5, n))
    return v

def draw_spectrum(d, box, t, peaks, color=CYAN, vfo=None):
    x0, y0, x1, y1 = box
    rrect(d, box, 18, (11, 15, 20))
    for k in range(1, 6):
        y = y0 + (y1 - y0) * k / 6
        d.line([x0 + 8, y, x1 - 8, y], fill=(40, 52, 60), width=1)
    n = int(x1 - x0)
    v = spectrum_row(n, t, peaks)
    pts = [(x0 + i, y1 - (v[i] + 100) / 70 * (y1 - y0)) for i in range(n)]
    pts = [(x, max(y0 + 4, min(y1 - 4, y))) for x, y in pts]
    d.polygon(pts + [(x1, y1), (x0, y1)], fill=(23, 52, 70))
    d.line(pts, fill=color, width=3)
    if vfo is not None:
        vx = x0 + vfo * n
        d.rectangle([vx - 14, y0, vx + 14, y1], fill=(90, 40, 46))
        d.line([vx, y0, vx, y1], fill=RED, width=3)
        d.line(pts, fill=color, width=3)

PAL = None
def palette():
    global PAL
    if PAL is None:
        stops = [(0, (0, 0, 0)), (.15, (0, 0, 120)), (.35, (0, 120, 220)), (.5, (0, 200, 120)), (.65, (240, 230, 0)), (.82, (255, 60, 0)), (1, (255, 255, 255))]
        PAL = np.zeros((256, 3), np.uint8)
        for i in range(256):
            t = i / 255
            for k in range(len(stops) - 1):
                if stops[k][0] <= t <= stops[k + 1][0]:
                    f = (t - stops[k][0]) / (stops[k + 1][0] - stops[k][0])
                    PAL[i] = [int(stops[k][1][j] + (stops[k + 1][1][j] - stops[k][1][j]) * f) for j in range(3)]
                    break
    return PAL

WF = {}
def waterfall(key, w, h, t, peaks):
    """Cascata che scorre: una riga nuova per fotogramma."""
    st = WF.get(key)
    if st is None:
        st = np.zeros((h, w), np.float32) - 95
        WF[key] = st
        for k in range(h):   # storia già presente all'inizio della scena
            st[k] = spectrum_row(w, t - k / 30, [(p + 6 * math.sin((t - k / 30) * 2 + i), hh * (0.6 + 0.4 * abs(math.sin((t - k / 30) * 1.3 + i))), ww)
                                                 for i, (p, hh, ww) in enumerate(peaks)])
            if int((t - k / 30) * 2.3) % 3 == 0: st[k] = np.maximum(st[k], -95 + 40 * np.exp(-((np.arange(w) - w * 0.72) / 5) ** 2))
    row = spectrum_row(w, t, [(p + 6 * math.sin(t * 2 + i), hh * (0.6 + 0.4 * abs(math.sin(t * 1.3 + i))), ww) for i, (p, hh, ww) in enumerate(peaks)])
    # trasmissioni intermittenti
    if int(t * 2.3) % 3 == 0: row = np.maximum(row, -95 + 40 * np.exp(-((np.arange(w) - w * 0.72) / 5) ** 2))
    st[1:] = st[:-1]; st[0] = row
    idx = np.clip((st + 100) / 55 * 255, 0, 255).astype(np.uint8)
    return Image.fromarray(palette()[idx])

# ------------------------------------------------------------------ scene
def s_intro(t, dur):
    im, d = base("", "", t, 0)
    a = ease(t / 0.8)
    # onda che si disegna
    n = int(160 * ease(t / 1.6))
    pts = []
    for i in range(n):
        x = 90 + i * (W - 180) / 160
        env = math.exp(-((i - 80) ** 2) / 900)
        y = 760 + 140 * math.sin(i / 5.0 + t * 3) * env
        pts.append((x, y))
    if len(pts) > 1: d.line(pts, fill=CYAN, width=8, joint="curve")
    f = font(150)
    tw = d.textlength("RadioSDR", font=f)
    d.text(((W - tw) / 2, 960 + (1 - a) * 60), "RadioSDR", font=f, fill=(int(255 * a), int(255 * a), int(255 * a)))
    b = ease((t - 0.7) / 0.6)
    for i, (txt, sz, col) in enumerate([("Il telefono diventa", 56, WHITE), ("un ricevitore radio", 56, WHITE), ("Android + chiavetta USB RTL-SDR", 38, GREY)]):
        ff = font(sz, bold=i < 2)
        tw = d.textlength(txt, font=ff)
        c = tuple(int(BG[j] + (col[j] - BG[j]) * b) for j in range(3))
        d.text(((W - tw) / 2, 1170 + i * 78), txt, font=ff, fill=c)
    return im

def s_fm(t, dur):
    im, d = base("Radio FM stereo", "con nome della stazione, testi RDS e preferiti a portata di dito", t, 1)
    x0, y0, x1, y1 = card(d)
    for i, (b, c) in enumerate([("STEREO", GREEN), ("RDS", CYAN), ("TP", AMBER)]):
        bx = x0 + i * 190
        rrect(d, [bx, y0, bx + 170, y0 + 56], 10, c)
        d.text((bx + 18, y0 + 8), b, font=font(34), fill=(0, 0, 0))
    freq = 101.30 if t < 1.9 else 104.75
    d.text((x0, y0 + 90), f"{freq:.2f}".replace(".", ","), font=font(170, mono=True), fill=YEL)
    d.text((x0 + 690, y0 + 200), "MHz", font=font(50), fill=WHITE)
    ps = "RADIO IT" if t < 1.9 else "MUSICA 1"
    d.text((x0, y0 + 300), ps, font=font(96, mono=True), fill=WHITE)
    rt = "In onda: musica e notizie da tutta Italia   ·   Meteo alle 12:00   ·   "
    off = int(t * 260) % int(d.textlength(rt, font=font(40, bold=False)))
    rti = Image.new("RGB", (x1 - x0, 60), CARD)
    rd = ImageDraw.Draw(rti)
    rd.text((-off, 0), rt * 3, font=font(40, bold=False), fill=(207, 216, 220))
    im.paste(rti, (x0, y0 + 425))
    # preferiti
    favs = [("RADIO IT", "101,30"), ("MUSICA 1", "104,75"), ("NEWS 24", "95,10"), ("CLASSICA", "88,40")]
    sx = int(-ease((t - 1.6) / 0.5) * 230)
    for i, (n, f) in enumerate(favs):
        bx = x0 + sx + i * 300
        sel = (i == 0 and t < 1.9) or (i == 1 and t >= 1.9)
        rrect(d, [bx, y0 + 520, bx + 280, y0 + 650], 24, (2, 119, 189) if sel else (38, 53, 68))
        d.text((bx + 22, y0 + 540), n, font=font(38), fill=WHITE)
        d.text((bx + 22, y0 + 595), f, font=font(32, bold=False), fill=(176, 190, 197))
    # dito che tocca
    if 1.5 < t < 2.1:
        cx = x0 + sx + 300 + 140; cy = y0 + 600
        r = int(30 + 30 * ((t - 1.5) / 0.6))
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=WHITE, width=5)
    draw_spectrum(d, (x0, y0 + 690, x1, y1 - 20), t, [(200, 55, 22), (420, 42, 18), (610, 50, 20), (780, 35, 15)], vfo=0.47 if t < 1.9 else 0.67)
    return im

def s_spectrum(t, dur):
    im, d = base("Spettro e cascata", "tutti i segnali nell'aria, da 24 a 1766 MHz", t, 2)
    x0, y0, x1, y1 = card(d)
    d.text((x0, y0), "433,9200 MHz", font=font(64, mono=True), fill=YEL)
    d.text((x0, y0 + 80), "Picchi · Max hold · Marker · Zoom", font=font(34, bold=False), fill=GREY)
    peaks = [(150, 40, 6), (330, 55, 10), (520, 30, 5), (690, 48, 8)]
    draw_spectrum(d, (x0, y0 + 150, x1, y0 + 520), t, peaks, vfo=0.36)
    # marker
    mx = x0 + 330
    d.line([mx, y0 + 150, mx, y0 + 520], fill=(105, 240, 174), width=3)
    d.text((mx + 10, y0 + 160), "M1  −42 dB", font=font(32), fill=(105, 240, 174))
    wf = waterfall("spec", (x1 - x0) // 2, (y1 - y0 - 560) // 2, t, peaks and [(p / 2, h, w / 2) for p, h, w in peaks])
    im.paste(wf.resize((x1 - x0, y1 - y0 - 560), Image.NEAREST), (x0, y0 + 540))
    return im

def lcd(d, box, side, tag, freq, name, rx, sn):
    x0, y0, x1, y1 = box
    rrect(d, box, 26, LCD, outline=AMBER if side == "A" else None, width=5)
    d.text((x0 + 28, y0 + 30), side, font=font(70), fill=LCDT)
    col = (0, 230, 118) if rx else (27, 59, 44)
    d.ellipse([x0 + 40, y0 + 125, x0 + 70, y0 + 155], fill=col)
    if rx: d.text((x0 + 28, y0 + 165), "RX", font=font(30), fill=(0, 230, 118))
    d.text((x0 + 130, y0 + 26), tag, font=font(32), fill=(150, 210, 170))
    d.text((x0 + 130, y0 + 70), freq, font=font(96, mono=True), fill=LCDT)
    d.text((x0 + 130, y0 + 180), name, font=font(40), fill=LCDT)
    w = int((x1 - x0 - 330) * sn)
    rrect(d, [x0 + 130, y1 - 50, x1 - 200, y1 - 32], 6, (27, 59, 44))
    if w > 0: rrect(d, [x0 + 130, y1 - 50, x0 + 130 + w, y1 - 32], 6, LCDT)

def s_trx(t, dur):
    im, d = base("Palmare VHF / UHF", "aerei · PMR446 · radioamatori · nautica · CB", t, 3)
    x0, y0, x1, y1 = card(d)
    rx = (t % 1.2) < 0.75
    lcd(d, (x0, y0, x1, y0 + 270), "A", "AEREO CH-001 · AM", "118,650", "VRN TWR", rx, 0.75 if rx else 0.1)
    lcd(d, (x0, y0 + 290, x1, y0 + 560), "B", "PMR446 CH-003 · NFM", "446,031", "PMR 3", False, 0.08)
    labels = ["▲", "▼", "A/B", "MR", "SCAN", "DW", "PRI", "TONO"]
    bw = (x1 - x0 - 3 * 24) / 4
    for i, l in enumerate(labels):
        r, c = divmod(i, 4)
        bx = x0 + c * (bw + 24); by = y0 + 610 + r * 160
        hl = (l == "SCAN" and int(t * 3) % 2 == 0) or l == "MR" or l == "DW"
        rrect(d, [bx, by, bx + bw, by + 135], 26, AMBER if hl else (38, 53, 68))
        f = font(48 if len(l) < 4 else 40)
        tw = d.textlength(l, font=f)
        d.text((bx + (bw - tw) / 2, by + 40), l, font=f, fill=(0, 0, 0) if hl else WHITE)
    chips = ["Personali", "Aereo", "PMR446", "Nautica", "CB 27 MHz"]
    cx = x0
    for i, c in enumerate(chips):
        f = font(30, bold=False); tw = d.textlength(c, font=f)
        sel = i == 1
        rrect(d, [cx, y0 + 945, cx + tw + 40, y0 + 1005], 14, (2, 119, 189) if sel else (38, 53, 68))
        d.text((cx + 20, y0 + 957), c, font=f, fill=WHITE)
        cx += tw + 56
    d.text((x0, y0 + 1040), "CTCSS/DCS · scansione · doppio ascolto · 128 memorie", font=font(30, bold=False), fill=GREY)
    return im

PLANES = [((-0.1, 0.25), (1.1, 0.55), "RSD101", "FL350"), ((0.2, 1.1), (0.75, -0.1), "RSD202", "FL120"),
          ((1.1, 0.15), (-0.1, 0.75), "RSD303", "FL380"), ((0.9, 1.1), (0.35, 0.0), "RSD404", "FL060")]
def s_adsb(t, dur):
    im, d = base("Aerei in tempo reale", "ADS-B: posizione, quota e velocità sulla mappa", t, 4)
    x0, y0, x1, y1 = card(d)
    mh = 820
    m = Image.new("RGB", (x1 - x0, mh), (24, 30, 36))
    md = ImageDraw.Draw(m)
    random.seed(4)
    for _ in range(26):   # strade stilizzate
        a = (random.random() * m.width, random.random() * mh); b = (a[0] + random.uniform(-500, 500), a[1] + random.uniform(-500, 500))
        md.line([a, b], fill=(44, 54, 62), width=random.choice([2, 3, 5]))
    md.ellipse([40, 380, 230, 760], fill=(28, 58, 86))   # lago
    cx, cy = m.width / 2, mh / 2
    for r in (120, 240, 360):
        md.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(55, 71, 79), width=2)
    md.ellipse([cx - 14, cy - 14, cx + 14, cy + 14], fill=GREEN)
    for i, (a, b, cs, fl) in enumerate(PLANES):
        p = ((t * 0.12 + i * 0.23) % 1.0)
        px = (a[0] + (b[0] - a[0]) * p) * m.width; py = (a[1] + (b[1] - a[1]) * p) * mh
        hdg = math.atan2(b[0] - a[0], -(b[1] - a[1]))
        tr = [((a[0] + (b[0] - a[0]) * q) * m.width, (a[1] + (b[1] - a[1]) * q) * mh) for q in np.linspace(max(0, p - 0.15), p, 10)]
        md.line(tr, fill=(160, 130, 20), width=4)
        s = 26
        shape = [(0, -s), (s * 0.25, -s * 0.2), (s, s * 0.25), (s * 0.2, s * 0.15), (s * 0.15, s * 0.7), (s * 0.45, s), (0, s * 0.85),
                 (-s * 0.45, s), (-s * 0.15, s * 0.7), (-s * 0.2, s * 0.15), (-s, s * 0.25), (-s * 0.25, -s * 0.2)]
        rot = [(px + x * math.cos(hdg) - y * math.sin(hdg), py + x * math.sin(hdg) + y * math.cos(hdg)) for x, y in shape]
        md.polygon(rot, fill=AMBER, outline=(0, 0, 0))
        md.text((px - 50, py + 34), cs, font=font(30), fill=WHITE)
        md.text((px - 44, py + 68), fl, font=font(26, bold=False), fill=(220, 220, 220))
    md.text((m.width - 330, mh - 40), "illustrazione", font=font(24, bold=False), fill=(100, 110, 120))
    mask = Image.new("L", m.size, 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, m.width, mh], 22, fill=255)
    im.paste(m, (x0, y0), mask)
    yy = y0 + mh + 30
    rrect(d, [x0, yy, x1, y1], 22, (22, 49, 74))
    d.text((x0 + 30, yy + 20), "RSD101", font=font(52), fill=YEL)
    d.text((x0 + 30, yy + 95), "Quota 10.668 m · 860 km/h · 42 km verso NE", font=font(32, bold=False), fill=WHITE)
    d.text((x0 + 30, yy + 145), "Mappa · elenco · scie · info volo", font=font(30, bold=False), fill=GREY)
    return im

def s_sensors(t, dur):
    im, d = base("Sensori 433 / 868 MHz", "stazioni meteo, barometri e pressione pneumatici", t, 5)
    x0, y0, x1, y1 = card(d)
    items = [("M", CYAN, "Stazione meteo", ["18,4 °C", "62 %", "1013,2 hPa"]),
             ("T", AMBER, "TPMS pneumatico", ["2,35 bar", "24 °C", "ID 1a2b3c"]),
             ("V", GREEN, "Vento e pioggia", ["12 km/h NE", "0,4 mm"]),
             ("P", (234, 128, 252), "Sensore porta", ["aperta", "batteria OK"])]
    for i, (ic, col, name, vals) in enumerate(items):
        a = ease((t - 0.25 - i * 0.45) / 0.35)
        if a <= 0: continue
        by = y0 + i * 285 + int((1 - a) * 60)
        rrect(d, [x0, by, x1, by + 255], 26, (30, 42, 54))
        d.ellipse([x0 + 28, by + 40, x0 + 128, by + 140], fill=col)
        tw = d.textlength(ic, font=font(56))
        d.text((x0 + 78 - tw / 2, by + 56), ic, font=font(56), fill=(0, 0, 0))
        d.text((x0 + 160, by + 34), name, font=font(46), fill=WHITE)
        d.text((x0 + 160, by + 110), "   ·   ".join(vals), font=font(40, bold=False), fill=YEL)
        d.text((x0 + 160, by + 175), "oltre 300 modelli riconosciuti (rtl_433)" if i == 0 else "", font=font(28, bold=False), fill=GREY)
    return im

def s_sat(t, dur):
    im, d = base("Stazione Spaziale e satelliti", "passaggi previsti, Doppler automatico, APRS dalla ISS", t, 6)
    x0, y0, x1, y1 = card(d)
    cx, cy, r = W / 2, y0 + 560, 420
    d.pieslice([cx - r, cy - r, cx + r, cy + r], 180, 360, fill=(20, 40, 62))
    for k in (1, 2):
        rr = r * k / 3
        d.arc([cx - rr, cy - rr, cx + rr, cy + rr], 180, 360, fill=(55, 80, 100), width=2)
    d.line([cx - r, cy, cx + r, cy], fill=(90, 110, 120), width=3)
    for lab, ang in (("O", 180), ("N", 270), ("E", 360)):
        a = math.radians(ang); d.text((cx + (r + 25) * math.cos(a) - 15, cy + (r + 25) * math.sin(a) - 20), lab, font=font(34), fill=GREY)
    p = ease(t / dur)
    # arco nel cielo: curva di Bézier da ovest-sud-ovest a est, passando alto sopra l'osservatore
    P0 = (cx - r * 0.92, cy - 30); P1 = (cx - r * 0.1, cy - r * 1.45); P2 = (cx + r * 0.9, cy - 70)
    def bz(q): return ((1 - q) ** 2 * P0[0] + 2 * (1 - q) * q * P1[0] + q * q * P2[0], (1 - q) ** 2 * P0[1] + 2 * (1 - q) * q * P1[1] + q * q * P2[1])
    sx, sy = bz(p)
    el = (cy - sy) / r
    trail = [bz(q) for q in np.linspace(0, p, 40)]
    if len(trail) > 1: d.line(trail, fill=(234, 128, 252), width=5)
    d.ellipse([sx - 20, sy - 20, sx + 20, sy + 20], fill=(234, 128, 252))
    d.text((sx + 28, sy - 30), "ISS", font=font(44), fill=WHITE)
    elev = int(max(3, min(67, el * 90)))
    dop = 3.3 * math.cos(math.pi * p)
    d.text((x0, cy + 40), f"Elevazione {elev}°", font=font(50), fill=(102, 187, 106))
    d.text((x0, cy + 110), f"Doppler {dop:+.1f} kHz".replace(".", ","), font=font(44, bold=False), fill=WHITE)
    d.text((x0, cy + 175), "145,800 voce/SSTV · 145,825 APRS", font=font(34, bold=False), fill=GREY)
    yy = cy + 250
    for i, (dt, mx) in enumerate([("mar 21:42 → 21:53", "67°"), ("mer 05:10 → 05:20", "31°"), ("mer 20:55 → 21:05", "48°")]):
        d.text((x0, yy + i * 70), dt, font=font(38, bold=False), fill=WHITE)
        d.text((x1 - 110, yy + i * 70), mx, font=font(40), fill=GREEN if int(mx[:-1]) >= 30 else AMBER)
    return im

TILES = [("FM", "Radio FM + RDS"), ("✈", "Banda aerea"), ("PMR", "PMR446"), ("⚓", "Nautica"), ("CB", "CB 27 MHz"),
         ("APRS", "APRS"), ("°C", "Sensori"), ("ISS", "Satelliti"), ("REC", "Registra")]
def s_grid(t, dur):
    im, d = base("Tutto in un'app", "", t, 7)
    gw = (W - 120 - 2 * 30) / 3
    for i, (ic, lab) in enumerate(TILES):
        a = ease((t - i * 0.12) / 0.3)
        if a <= 0: continue
        r, c = divmod(i, 3)
        bx = 60 + c * (gw + 30); by = 400 + r * (gw + 100)
        s = 0.7 + 0.3 * a
        cxx, cyy = bx + gw / 2, by + gw / 2
        hw = gw * s / 2
        col = [CYAN, AMBER, GREEN][(i + r) % 3]
        rrect(d, [cxx - hw, cyy - hw, cxx + hw, cyy + hw], 40, (30, 42, 54), outline=col, width=5)
        f = font(int(80 * s) if len(ic) <= 2 else int(62 * s))
        tw = d.textlength(ic, font=f)
        d.text((cxx - tw / 2, cyy - 45 * s), ic, font=f, fill=col)
        fl = font(34, bold=False); tw = d.textlength(lab, font=fl)
        d.text((cxx - tw / 2, by + gw + 16), lab, font=fl, fill=WHITE)
    return im

def s_outro(t, dur):
    im, d = base("", "", t, 7)
    a = ease(t / 0.6)
    pts = [(90 + i * (W - 180) / 160, 700 + 90 * math.sin(i / 5.0 + t * 3) * math.exp(-((i - 80) ** 2) / 900)) for i in range(160)]
    d.line(pts, fill=CYAN, width=7)
    f = font(150); tw = d.textlength("RadioSDR", font=f)
    d.text(((W - tw) / 2, 860), "RadioSDR", font=f, fill=WHITE)
    for i, (txt, sz, col) in enumerate([("Un solo telefono,", 54, WHITE), ("decine di modi di ascoltare la radio", 46, WHITE),
                                         ("Open source · solo ricezione", 40, CYAN), ("Android + chiavetta USB RTL-SDR", 36, GREY)]):
        b = ease((t - 0.3 - i * 0.2) / 0.4)
        ff = font(sz, bold=i < 2); tw = d.textlength(txt, font=ff)
        c = tuple(int(BG[j] + (col[j] - BG[j]) * b) for j in range(3))
        d.text(((W - tw) / 2, 1080 + i * 80 + (i >= 2) * 40), txt, font=ff, fill=c)
    return im

SCENES = [(0.0, 3.2, s_intro), (3.2, 7.0, s_fm), (7.0, 10.6, s_spectrum), (10.6, 14.2, s_trx), (14.2, 17.8, s_adsb),
          (17.8, 21.2, s_sensors), (21.2, 24.8, s_sat), (24.8, 27.8, s_grid), (27.8, 30.0, s_outro)]
XF = 0.3   # dissolvenza tra scene

# ------------------------------------------------------------------ audio
def make_audio(path):
    sr = 44100
    n = int(sr * DUR)
    tt = np.arange(n) / sr
    out = np.zeros(n)
    chords = [[261.6, 329.6, 392.0], [220.0, 261.6, 329.6], [174.6, 220.0, 261.6], [196.0, 246.9, 293.7]]
    for k in range(int(DUR / 3.75) + 1):
        s0 = int(k * 3.75 * sr); s1 = min(n, int((k + 1) * 3.75 * sr) + sr // 2)
        if s0 >= n: break
        seg = tt[s0:s1] - tt[s0]
        env = np.minimum(1, seg / 0.8) * np.exp(-seg / 6)
        for f in chords[k % 4]:
            for det in (-0.6, 0.6):
                out[s0:s1] += 0.035 * env * np.sin(2 * np.pi * (f / 2 + det) * seg)
        # arpeggio
        for j in range(8):
            p0 = s0 + int(j * 0.47 * sr)
            if p0 >= n: break
            ln = min(int(0.45 * sr), n - p0)
            st = np.arange(ln) / sr
            f = chords[k % 4][j % 3] * (2 if j % 4 < 2 else 1)
            out[p0:p0 + ln] += 0.05 * np.exp(-st * 7) * np.sin(2 * np.pi * f * st)
    # "fruscio di sintonia" ai cambi di scena
    rs = np.random.default_rng(1)
    for (s, e, _) in SCENES[1:]:
        p0 = int((s - 0.15) * sr); ln = int(0.35 * sr)
        st = np.arange(ln) / sr
        nz = rs.normal(0, 1, ln)
        sweep = np.sin(2 * np.pi * (300 + 2500 * st / 0.35) * st)
        out[p0:p0 + ln] += 0.05 * np.hanning(ln) * (0.6 * nz + 0.4 * sweep)
    fade = np.minimum(1, (DUR - tt) / 1.5)
    out *= np.clip(fade, 0, 1) * np.minimum(1, tt / 0.3)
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
    return SCENES[-1][2](SCENES[-1][1] - SCENES[-1][0], 1)

if __name__ == "__main__":
    wav = OUT + ".wav"
    make_audio(wav)
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
           "-i", wav, "-c:v", "libx264", "-preset", "medium", "-crf", "23", "-maxrate", "3M", "-bufsize", "6M",
           "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.1", "-c:a", "aac", "-b:a", "128k",
           "-movflags", "+faststart", "-shortest", OUT]
    p = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    for k in range(int(DUR * FPS)):
        p.stdin.write(frame_at(k / FPS).tobytes())
    p.stdin.close(); p.wait()
    print("ok", OUT)
