# Video promozionale verticale di RadioSDR (1080x1920) con le SCHERMATE REALI dell'app.
# Le schermate si generano con docs/screenshot.sh (interfaccia vera, dati dimostrativi).
# Uso: python3 video_promo.py output.mp4 [cartella_screenshot]
import math, subprocess, sys, wave, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = sys.argv[1]
SHOTS = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), "..", "app", "build", "screens")
W, H, FPS = 1080, 1920, 30
F = "/usr/share/fonts/truetype/dejavu/"
_FC = {}
def font(sz, bold=True):
    k = (sz, bold)
    if k not in _FC: _FC[k] = ImageFont.truetype(F + ("DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"), sz)
    return _FC[k]

BG = (9, 13, 20); CYAN = (79, 195, 247); AMBER = (255, 193, 7); GREEN = (102, 187, 106); PINK = (234, 128, 252)
WHITE = (240, 244, 246); GREY = (150, 168, 178); YEL = (255, 224, 130)

def ease(x): x = max(0.0, min(1.0, x)); return x * x * (3 - 2 * x)
def back(x):
    x = max(0.0, min(1.0, x)); c = 1.7
    return 1 + (c + 1) * (x - 1) ** 3 + c * (x - 1) ** 2
def mix(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

def wrap(d, text, f, maxw):
    words, lines, cur = text.split(), [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if d.textlength(t, font=f) > maxw and cur: lines.append(cur); cur = w
        else: cur = t
    if cur: lines.append(cur)
    return lines

# ------------------------------------------------------------------ sfondo
rs = np.random.default_rng(7)
STARS = [(rs.uniform(0, W), rs.uniform(0, H), rs.uniform(0.6, 2.4), rs.uniform(4, 20)) for _ in range(120)]
VIGN = None
def background(t):
    global VIGN
    if VIGN is None:
        y, x = np.mgrid[0:H, 0:W]
        r = np.sqrt(((x - W * 0.3) / W) ** 2 + ((y - H * 0.5) / H) ** 2)
        g = np.clip(1 - r * 1.4, 0, 1)
        arr = np.zeros((H, W, 3), np.uint8)
        arr[..., 0] = (9 + 12 * g); arr[..., 1] = (13 + 24 * g); arr[..., 2] = (20 + 42 * g)
        VIGN = Image.fromarray(arr.astype(np.uint8))
    im = VIGN.copy(); d = ImageDraw.Draw(im)
    for (x, y, s, v) in STARS:
        yy = (y - t * v) % H
        b = int(80 + 110 * (0.5 + 0.5 * math.sin(t * 2 + x)))
        d.ellipse([x - s, yy - s, x + s, yy + s], fill=(b // 2, int(b / 1.6), b))
    return im

def glow_text(im, xy, text, f, color, blur=12):
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).text(xy, text, font=f, fill=color + (255,))
    g = layer.filter(ImageFilter.GaussianBlur(blur))
    im.paste(g, (0, 0), g); im.paste(layer, (0, 0), layer)

# ------------------------------------------------------------------ telefono con screenshot
SHOT_CACHE = {}
PHW = 610                       # larghezza dello schermo del telefono nel video
def shot(name):
    if name not in SHOT_CACHE:
        s = Image.open(os.path.join(SHOTS, name)).convert("RGB")
        h = int(s.height * PHW / s.width)
        s = s.resize((PHW, h), Image.LANCZOS)
        mask = Image.new("L", s.size, 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, s.width, s.height], 46, fill=255)
        SHOT_CACHE[name] = (s, mask)
    return SHOT_CACHE[name]

def phone(im, name, t, x0=38, y0=330, accent=CYAN):
    s, mask = shot(name)
    a = ease(t / 0.5)
    dx = int((1 - back(t / 0.55)) * -160)
    x = x0 + dx; y = y0
    glow = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ImageDraw.Draw(glow).rounded_rectangle([x - 14, y - 14, x + s.width + 14, y + s.height + 14], 64, fill=accent + (int(90 * a),))
    glow = glow.filter(ImageFilter.GaussianBlur(30))
    im.paste(glow, (0, 0), glow)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([x - 14, y - 14, x + s.width + 14, y + s.height + 14], 62, fill=(28, 34, 42), outline=(95, 110, 122), width=4)
    if a < 1:
        tmp = mask.point(lambda v: int(v * a))
        im.paste(s, (x, y), tmp)
    else:
        im.paste(s, (x, y), mask)
    d.rounded_rectangle([x + s.width / 2 - 60, y - 6, x + s.width / 2 + 60, y + 6], 6, fill=(28, 34, 42))

def title(im, text, sub, t, color=CYAN):
    d = ImageDraw.Draw(im)
    sz = 72
    while d.textlength(text, font=font(sz)) > W - 80: sz -= 2
    f = font(sz)
    words = text.split(); x = (W - d.textlength(text, font=f)) / 2
    for i, w in enumerate(words):
        a = ease((t - i * 0.07) / 0.3)
        if a > 0:
            dy = int((1 - back((t - i * 0.07) / 0.3)) * 40)
            d.text((x, 110 + dy), w, font=f, fill=mix(BG, WHITE, a))
        x += d.textlength(w + " ", font=f)
    if sub:
        a = ease((t - 0.25) / 0.35)
        fs = font(36, bold=False)
        for i, l in enumerate(wrap(d, sub, fs, W - 120)):
            tw = d.textlength(l, font=fs)
            d.text(((W - tw) / 2, 110 + sz + 22 + i * 46), l, font=fs, fill=mix(BG, color, a))

def bullets(im, items, t, x0=686, y0=420, color=CYAN):
    """Punti chiave a destra del telefono, uno alla volta."""
    d = ImageDraw.Draw(im)
    y = y0
    for i, (head, body) in enumerate(items):
        a = back((t - 0.45 - i * 0.42) / 0.35)
        fh = font(31); fb = font(25, bold=False)
        hl = wrap(d, head, fh, W - x0 - 90)
        bl = wrap(d, body, fb, W - x0 - 90) if body else []
        hh = 26 + 42 * len(hl) + 36 * len(bl) + 18
        if a > 0:
            dx = int((1 - a) * 120)
            d.rounded_rectangle([x0 + dx, y, W - 30 + dx, y + hh], 24, fill=(20, 30, 42), outline=color, width=3)
            d.ellipse([x0 + 18 + dx, y + 26, x0 + 34 + dx, y + 42], fill=color)
            for k, l in enumerate(hl): d.text((x0 + 46 + dx, y + 16 + k * 42), l, font=fh, fill=WHITE)
            for k, l in enumerate(bl): d.text((x0 + 46 + dx, y + 20 + 42 * len(hl) + k * 36), l, font=fb, fill=(190, 205, 214))
        y += hh + 22

def footer(im, idx, n):
    d = ImageDraw.Draw(im)
    note = "Schermate reali dell'app · dati dimostrativi"
    tw = d.textlength(note, font=font(26, bold=False))
    d.text(((W - tw) / 2, H - 165), note, font=font(26, bold=False), fill=(110, 125, 135))
    d.text((60, H - 112), "RadioSDR", font=font(38), fill=CYAN)
    for k in range(n):
        x = W - 60 - (n - 1 - k) * 26
        d.ellipse([x - 7, H - 96, x + 7, H - 82], fill=CYAN if k == idx else (55, 71, 79))

# ------------------------------------------------------------------ contenuti
SCENES = [
    ("01_fm.png", "Radio FM stereo", "Le radio di sempre, con tutte le informazioni", CYAN, [
        ("RDS", "nome della stazione, titoli dei brani, genere e ora"),
        ("Preferiti a pulsante", "scorri col dito o usa la scala di sintonia"),
        ("Memorizzazione automatica", "trova e salva tutte le stazioni con il loro nome"),
        ("Registra", "salva l'audio in WAV")]),
    ("02_aereo.png", "Banda aerea", "Torre di controllo, avvicinamento e ATIS in AM", AMBER, [
        ("Preset di Verona Villafranca", "torre 118,650 · ground · ATIS · avvicinamento"),
        ("Canali a 8,33 kHz", "filtro AM stretto, squelch e S/N sul display"),
        ("Scansione 118-137 MHz", "si ferma da sola dove c'è attività"),
        ("Registra solo le comunicazioni", "niente minuti di silenzio")]),
    ("03_pmr.png", "Walkie-talkie PMR446", "I 16 canali delle radio senza licenza", GREEN, [
        ("16 canali pronti", "basta scegliere il numero"),
        ("Toni CTCSS / DCS", "riconosce il tono usato (qui 88,5 Hz)"),
        ("Doppio ascolto A + B", "due canali insieme, senti chi parla"),
        ("Squelch come un walkie-talkie", "silenzio finché qualcuno non trasmette")]),
    ("04_nautica.png", "VHF nautico", "Mare e laghi: Capitaneria, porti, diportisti", CYAN, [
        ("Canale 16", "soccorso e chiamata, sempre a portata"),
        ("Canali 6, 8, 9, 12, 13, 14, 67, 72…", "già memorizzati"),
        ("Scansione dei canali", "trova subito quelli attivi")]),
    ("05_cb.png", "CB 27 MHz", "La banda cittadina, in AM", AMBER, [
        ("40 canali in memoria", "canale 9 emergenza, 19 strada"),
        ("AM con filtro dedicato", "e squelch regolabile"),
        ("Antenna", "per la CB serve un'antenna esterna")]),
    ("06_radioamatori.png", "Radioamatori", "2 m e 70 cm, come un palmare Baofeng", PINK, [
        ("VFO e memorie", "passi da 12,5 o 25 kHz, 128 canali personali"),
        ("Doppio ascolto (DW)", "A e B in parallelo, senza perdere nulla"),
        ("Canale prioritario e scansione", "PRI, SCAN, MONI, SQL, TONO"),
        ("Ripetitori", "toni CTCSS e DCS in ricezione")]),
    ("07_memorie.png", "Memorie e preset", "Tutto già pronto, tutto modificabile", AMBER, [
        ("5 banchi", "Personali · Aereo · PMR446 · Nautica · CB"),
        ("Importa da CHIRP", "le memorie del tuo Baofeng in un tocco"),
        ("Esporta e ripristina", "CSV e preset originali")]),
    ("08_spettro.png", "Spettro e cascata", "Vedi tutti i segnali da 24 a 1766 MHz", CYAN, [
        ("Tocca per sintonizzare", "pizzica per lo zoom"),
        ("Marker, picchi, max hold", "misure di frequenza e livello"),
        ("Segnalibri", "frequenze utili pronte"),
        ("Registrazione IQ", "per SDR#, SDR++, GQRX")]),
    ("09_adsb.png", "Aerei ADS-B", "Gli aerei intorno a te in tempo reale", AMBER, [
        ("Quota, velocità, rotta", "in metri e km/h, con distanza e direzione"),
        ("Mappa con scie", "vista mappa, elenco o entrambe"),
        ("Info volo", "tratta e tipo di aereo online")]),
    ("10_aprs.png", "APRS", "Radioamatori, auto e stazioni meteo sulla mappa", GREEN, [
        ("Posizioni in tempo reale", "su 144,800 MHz"),
        ("Distanza e direzione", "per ogni stazione"),
        ("Dalla Stazione Spaziale", "anche su 145,825 MHz")]),
    ("11_sensori.png", "Sensori 433 / 868 MHz", "Pneumatici, meteo e dispositivi di casa", CYAN, [
        ("TPMS", "pressione delle gomme in bar e temperatura"),
        ("Stazioni meteo e barometri", "temperatura, umidità, vento, pioggia, hPa"),
        ("Oltre 300 modelli", "riconosciuti con rtl_433")]),
    ("12_satelliti.png", "Satelliti e ISS", "La Stazione Spaziale sopra di te", PINK, [
        ("Passaggi previsti", "orari ed elevazione per le prossime 48 ore"),
        ("Doppler automatico", "la frequenza segue il satellite"),
        ("Voce, SSTV e APRS", "dalla ISS, più i Meteor-M")]),
    ("13_impostazioni.png", "Facile da usare", "Pensata anche per chi non è del settore", GREEN, [
        ("Riconosce la chiavetta", "e consiglia il guadagno giusto"),
        ("Calibrazione automatica", "corregge l'errore del quarzo in un tocco"),
        ("In background", "ascolta anche con lo schermo spento"),
        ("Manuale in italiano", "con frequenze e antenne")]),
]
INTRO, SCENE_D, OUTRO, XF = 3.0, 3.6, 3.4, 0.3
DUR = INTRO + SCENE_D * len(SCENES) + OUTRO

def s_intro(t):
    im = background(t); d = ImageDraw.Draw(im)
    names = [s[0] for s in SCENES]
    for k in range(9):
        s, mask = shot(names[k % len(names)])
        th = s.resize((s.width // 3, s.height // 3)); tm = mask.resize(th.size)
        col, row = k % 3, k // 3
        x = int(40 + col * 345 - (t * 40) % 345 + (row % 2) * 120)
        y = int(560 + row * 420 - t * 25)
        a = ease((t - 0.1 * k) / 0.5)
        if a > 0:
            dim = Image.blend(Image.new("RGB", th.size, BG), th, 0.45 * a)
            im.paste(dim, (x, y), tm)
    c = ease((t - 0.3) / 0.6)
    f = font(150); tw = d.textlength("RadioSDR", font=f)
    glow_text(im, ((W - tw) / 2, 150), "RadioSDR", f, mix(BG, CYAN, c), 16)
    d = ImageDraw.Draw(im)
    for i, (txt, sz, col) in enumerate([("Il telefono diventa", 54, WHITE), ("un ricevitore radio multifunzione", 46, WHITE),
                                         ("Android + chiavetta USB RTL-SDR", 34, GREY)]):
        b = ease((t - 0.7 - i * 0.2) / 0.4)
        ff = font(sz, bold=i < 2); tw = d.textlength(txt, font=ff)
        d.text(((W - tw) / 2, 350 + i * 70), txt, font=ff, fill=mix(BG, col, b))
    return im

TILES = [("FM", "Radio FM", CYAN), ("AM", "Aerei", AMBER), ("PMR", "PMR446", GREEN), ("VHF", "Nautica", CYAN), ("CB", "CB 27 MHz", AMBER),
         ("2m", "Radioamatori", PINK), ("ADS-B", "Aerei mappa", AMBER), ("APRS", "APRS", GREEN), ("433", "Sensori", CYAN),
         ("bar", "TPMS", AMBER), ("hPa", "Meteo", GREEN), ("ISS", "Satelliti", PINK)]
def s_outro(t):
    im = background(t); d = ImageDraw.Draw(im)
    if t < 1.7:
        f = font(72); txt = "Tutto in un'app"
        tw = d.textlength(txt, font=f); d.text(((W - tw) / 2, 130), txt, font=f, fill=mix(BG, WHITE, ease(t / 0.3)))
        gw = (W - 100 - 3 * 24) / 4
        for i, (ic, lab, col) in enumerate(TILES):
            a = back((t - i * 0.05) / 0.25)
            if a <= 0: continue
            r, c = divmod(i, 4)
            bx = 50 + c * (gw + 24); by = 330 + r * (gw + 110)
            s = max(0.2, a); cx, cy = bx + gw / 2, by + gw / 2; hw = gw * s / 2
            d.rounded_rectangle([cx - hw, cy - hw, cx + hw, cy + hw], 34, fill=(24, 34, 46), outline=col, width=5)
            ff = font(int((64 if len(ic) <= 3 else 46) * s)); tw = d.textlength(ic, font=ff)
            d.text((cx - tw / 2, cy - 36 * s), ic, font=ff, fill=col)
            fl = font(30, bold=False); tw = d.textlength(lab, font=fl)
            d.text((cx - tw / 2, by + gw + 14), lab, font=fl, fill=WHITE)
        return im
    tt = t - 1.7
    a = ease(tt / 0.35)
    f = font(150); tw = d.textlength("RadioSDR", font=f)
    glow_text(im, ((W - tw) / 2, 700), "RadioSDR", f, mix(BG, CYAN, a), 18)
    d = ImageDraw.Draw(im)
    for i, (txt, sz, col) in enumerate([("Un solo telefono,", 56, WHITE), ("decine di modi di ascoltare la radio", 46, WHITE),
                                         ("Open source · solo ricezione", 40, CYAN), ("Android + chiavetta USB RTL-SDR", 36, GREY)]):
        b = ease((tt - 0.1 - i * 0.08) / 0.25)
        ff = font(sz, bold=i < 2); tw = d.textlength(txt, font=ff)
        d.text(((W - tw) / 2, 930 + i * 80 + (i >= 2) * 40), txt, font=ff, fill=mix(BG, col, b))
    return im

def s_scene(i, t):
    name, ttl, sub, col, items = SCENES[i]
    im = background(t)
    title(im, ttl, sub, t, col)
    phone(im, name, t, accent=col)
    bullets(im, items, t, color=col)
    footer(im, i, len(SCENES))
    return im

SEGS = [(0, INTRO, s_intro)]
for _i in range(len(SCENES)):
    _s0 = INTRO + _i * SCENE_D
    SEGS.append((_s0, _s0 + SCENE_D, (lambda k: (lambda tt: s_scene(k, tt)))(_i)))
SEGS.append((DUR - OUTRO, DUR, s_outro))

def frame_at(t):
    for k, (s, e, fn) in enumerate(SEGS):
        if s <= t < e:
            img = fn(t - s)
            if k + 1 < len(SEGS) and t > e - XF:
                img = Image.blend(img, SEGS[k + 1][2](0.0), ease((t - (e - XF)) / XF))
            return img
    return SEGS[-1][2](OUTRO - 0.01)

# ------------------------------------------------------------------ musica (nessun effetto tra le scene)
def make_audio(path):
    sr = 44100; n = int(sr * DUR); tt = np.arange(n) / sr
    out = np.zeros(n)
    chords = [[261.6, 329.6, 392.0], [220.0, 261.6, 329.6], [174.6, 220.0, 261.6], [196.0, 246.9, 293.7]]
    beat = 0.45
    for k in range(int(DUR / (8 * beat)) + 1):
        s0 = int(k * 8 * beat * sr); s1 = min(n, s0 + int((8 * beat + 0.6) * sr))
        if s0 >= n: break
        seg = tt[s0:s1] - tt[s0]
        env = np.minimum(1, seg / 0.8) * np.exp(-seg / 6)
        for f in chords[k % 4]:
            for det in (-0.6, 0.6): out[s0:s1] += 0.03 * env * np.sin(2 * np.pi * (f / 2 + det) * seg)
        out[s0:s1] += 0.05 * env * np.sin(2 * np.pi * chords[k % 4][0] / 4 * seg)
        for j in range(8):
            p0 = s0 + int(j * beat * sr)
            if p0 >= n: break
            ln = min(int(0.42 * sr), n - p0); st = np.arange(ln) / sr
            f = chords[k % 4][j % 3] * (2 if j % 4 < 2 else 1)
            out[p0:p0 + ln] += 0.048 * np.exp(-st * 7) * np.sin(2 * np.pi * f * st)
            if j % 2 == 0:
                kl = min(int(0.18 * sr), n - p0); ks = np.arange(kl) / sr
                out[p0:p0 + kl] += 0.10 * np.exp(-ks * 25) * np.sin(2 * np.pi * (55 + 60 * np.exp(-ks * 40)) * ks)
    out *= np.clip((DUR - tt) / 1.8, 0, 1) * np.minimum(1, tt / 0.3)
    out = out / np.max(np.abs(out)) * 0.6
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((out * 32767).astype(np.int16).tobytes())

if __name__ == "__main__":
    wav = OUT + ".wav"
    make_audio(wav)
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
           "-i", wav, "-c:v", "libx264", "-preset", "medium", "-crf", "21", "-maxrate", "5M", "-bufsize", "10M",
           "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.1", "-c:a", "aac", "-b:a", "128k",
           "-movflags", "+faststart", "-shortest", OUT]
    p = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    for k in range(int(DUR * FPS)):
        p.stdin.write(frame_at(k / FPS).tobytes())
    p.stdin.close(); p.wait()
    os.remove(wav)
    print("ok", OUT, f"{DUR:.1f} s")
