# Genera il manuale d'uso di RadioSDR in PDF
import sys
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.lib import colors
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.enums import TA_CENTER, TA_LEFT
from reportlab.platypus import (BaseDocTemplate, PageTemplate, Frame, Paragraph, Spacer, Table, TableStyle,
                                PageBreak, KeepTogether, NextPageTemplate, CondPageBreak)
from reportlab.platypus.tableofcontents import TableOfContents
from reportlab.graphics.shapes import Drawing, Line, String, Rect, Circle, Polygon
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.lib.fonts import addMapping

OUT = sys.argv[1]
F = "/usr/share/fonts/truetype/dejavu/"
pdfmetrics.registerFont(TTFont("Sans", F + "DejaVuSans.ttf"))
pdfmetrics.registerFont(TTFont("Sans-B", F + "DejaVuSans-Bold.ttf"))
pdfmetrics.registerFont(TTFont("Mono", F + "DejaVuSansMono.ttf"))
addMapping("Sans", 0, 0, "Sans"); addMapping("Sans", 1, 0, "Sans-B")
addMapping("Sans", 0, 1, "Sans"); addMapping("Sans", 1, 1, "Sans-B")

INK = colors.HexColor("#1B2733")
ACC = colors.HexColor("#0B6FA4")
ACC2 = colors.HexColor("#E08A00")
SOFT = colors.HexColor("#EEF4F8")
WARN = colors.HexColor("#FFF4E0")
GRID = colors.HexColor("#C9D6E0")
MUTED = colors.HexColor("#5B6B78")

ss = {
    "body": ParagraphStyle("body", fontName="Sans", fontSize=10, leading=14.5, textColor=INK, spaceAfter=5),
    "small": ParagraphStyle("small", fontName="Sans", fontSize=8.5, leading=11.5, textColor=MUTED),
    "h1": ParagraphStyle("h1", fontName="Sans-B", fontSize=20, leading=25, textColor=ACC, spaceBefore=4, spaceAfter=10),
    "h2": ParagraphStyle("h2", fontName="Sans-B", fontSize=13, leading=17, textColor=INK, spaceBefore=10, spaceAfter=5),
    "h3": ParagraphStyle("h3", fontName="Sans-B", fontSize=10.5, leading=14, textColor=ACC, spaceBefore=6, spaceAfter=3),
    "cell": ParagraphStyle("cell", fontName="Sans", fontSize=8.8, leading=11.5, textColor=INK),
    "cellb": ParagraphStyle("cellb", fontName="Sans-B", fontSize=8.8, leading=11.5, textColor=colors.white),
    "bul": ParagraphStyle("bul", fontName="Sans", fontSize=10, leading=14.5, textColor=INK, leftIndent=14, bulletIndent=3, spaceAfter=2.5),
    "toc1": ParagraphStyle("toc1", fontName="Sans", fontSize=11, leading=17, leftIndent=8, textColor=INK),
}

story = []
def P(t, s="body"): story.append(Paragraph(t, ss[s]))
def H1(t):
    story.append(CondPageBreak(80 * mm))
    story.append(Paragraph(t, ss["h1"]))
def H2(t): story.append(CondPageBreak(40 * mm)); story.append(Paragraph(t, ss["h2"]))
def H3(t): story.append(Paragraph(t, ss["h3"]))
def B(items):
    for t in items: story.append(Paragraph(t, ss["bul"], bulletText="•"))
def SP(h=4): story.append(Spacer(1, h * mm))

def box(text, kind="tip"):
    bg = SOFT if kind == "tip" else WARN
    bar = ACC if kind == "tip" else ACC2
    title = {"tip": "Consiglio", "warn": "Attenzione", "note": "Nota"}[kind]
    p = Paragraph(f"<b>{title}.</b> {text}", ss["body"])
    t = Table([[p]], colWidths=[170 * mm])
    t.setStyle(TableStyle([("BACKGROUND", (0, 0), (-1, -1), bg), ("LINEBEFORE", (0, 0), (0, -1), 3, bar),
                           ("LEFTPADDING", (0, 0), (-1, -1), 9), ("RIGHTPADDING", (0, 0), (-1, -1), 8),
                           ("TOPPADDING", (0, 0), (-1, -1), 6), ("BOTTOMPADDING", (0, 0), (-1, -1), 4)]))
    story.append(t); SP(2)

def table(rows, widths, header=True, zebra=True):
    data = []
    for i, r in enumerate(rows):
        st = ss["cellb"] if (header and i == 0) else ss["cell"]
        data.append([Paragraph(str(c), st) for c in r])
    t = Table(data, colWidths=[w * mm for w in widths], repeatRows=1 if header else 0)
    style = [("GRID", (0, 0), (-1, -1), 0.4, GRID), ("VALIGN", (0, 0), (-1, -1), "TOP"),
             ("LEFTPADDING", (0, 0), (-1, -1), 5), ("RIGHTPADDING", (0, 0), (-1, -1), 5),
             ("TOPPADDING", (0, 0), (-1, -1), 3), ("BOTTOMPADDING", (0, 0), (-1, -1), 3)]
    if header: style.append(("BACKGROUND", (0, 0), (-1, 0), ACC))
    if zebra:
        for i in range(1 if header else 0, len(rows)):
            if i % 2 == 0: style.append(("BACKGROUND", (0, i), (-1, i), SOFT))
    t.setStyle(TableStyle(style))
    story.append(t); SP(3)

# ------------------------------------------------------------------ pagine
class Doc(BaseDocTemplate):
    def afterFlowable(self, f):
        if isinstance(f, Paragraph) and f.style.name == "h1":
            self.notify("TOCEntry", (0, f.getPlainText(), self.page))

def cover(c, d):
    w, h = A4
    c.setFillColor(INK); c.rect(0, 0, w, h, fill=1, stroke=0)
    c.setStrokeColor(ACC); c.setLineWidth(3)
    import math
    p = c.beginPath(); x0 = 30 * mm
    for i in range(0, 151):
        x = x0 + i * (w - 60 * mm) / 150
        y = h * 0.55 + 18 * mm * math.sin(i / 6.0) * math.exp(-((i - 75) ** 2) / 1800)
        if i == 0: p.moveTo(x, y)
        else: p.lineTo(x, y)
    c.drawPath(p, stroke=1, fill=0)
    c.setFillColor(colors.white); c.setFont("Sans-B", 40); c.drawString(30 * mm, h * 0.36, "RadioSDR")
    c.setFont("Sans", 17); c.drawString(30 * mm, h * 0.36 - 12 * mm, "Manuale d'uso")
    c.setFillColor(colors.HexColor("#9FB3C2")); c.setFont("Sans", 11)
    c.drawString(30 * mm, h * 0.36 - 22 * mm, "Ricevitore radio per Android con chiavetta RTL-SDR")
    c.drawString(30 * mm, h * 0.36 - 29 * mm, "Versione dell'app: 4.4 (fase 4) · Samsung Galaxy S24 Ultra")
    c.setFont("Sans", 9); c.drawString(30 * mm, 20 * mm, "Guida pensata per chi non è del settore: niente prerequisiti tecnici.")

def page(c, d):
    w, h = A4
    c.setFont("Sans", 8); c.setFillColor(MUTED)
    c.drawString(20 * mm, 12 * mm, "RadioSDR – Manuale d'uso")
    c.drawRightString(w - 20 * mm, 12 * mm, str(d.page))
    c.setStrokeColor(GRID); c.setLineWidth(0.5); c.line(20 * mm, 16 * mm, w - 20 * mm, 16 * mm)

doc = Doc(OUT, pagesize=A4, leftMargin=20 * mm, rightMargin=20 * mm, topMargin=18 * mm, bottomMargin=22 * mm,
          title="RadioSDR – Manuale d'uso", author="RadioSDR", subject="Istruzioni, frequenze e antenne")
frame = Frame(doc.leftMargin, doc.bottomMargin, doc.width, doc.height, id="f")
doc.addPageTemplates([PageTemplate("cover", frames=[frame], onPage=cover), PageTemplate("page", frames=[frame], onPage=page)])

story.append(NextPageTemplate("page")); story.append(PageBreak())

# ------------------------------------------------------------------ indice
story.append(Paragraph("Indice", ParagraphStyle("idx", parent=ss["h1"])))
toc = TableOfContents(); toc.levelStyles = [ss["toc1"]]; toc.dotsMinLevel = 0
story.append(toc); story.append(PageBreak())

# ------------------------------------------------------------------ 1
H1("1. Che cos'è e cosa serve")
P("RadioSDR trasforma il telefono in un ricevitore radio molto versatile. Il lavoro \"radio\" lo fa una piccola chiavetta USB "
  "(chiamata <b>RTL-SDR</b>); il telefono la comanda, ne elabora il segnale e lo trasforma in audio, mappe e dati. "
  "<b>L'app riceve soltanto: non trasmette mai</b>, quindi non può disturbare nessuno.")
H2("Cosa puoi fare")
table([
    ["Scheda", "A cosa serve"],
    ["Radio FM", "Ascoltare le radio commerciali in stereo, con nome della stazione e titoli (RDS)."],
    ["Palmare", "Ascoltare radioamatori, aerei (torre di controllo), PMR446, canali nautici e CB, come una ricetrasmittente portatile."],
    ["Decoder", "Vedere su mappa gli aerei (ADS-B) e le stazioni APRS, leggere i sensori a 433/868 MHz, seguire la Stazione Spaziale."],
    ["Spettro", "Vedere graficamente \"cosa c'è nell'aria\": ogni segnale è un picco; la cascata ne mostra la storia."],
    ["Impost.", "Regolazioni del ricevitore, della grafica e della registrazione."],
], [32, 138])
H2("Cosa ti serve")
B(["Il telefono (Android 9 o successivo; l'app è ottimizzata per il Galaxy S24 Ultra).",
   "Una chiavetta <b>RTL-SDR</b> con chip RTL2832U e sintonizzatore R820T/R820T2 (es. RTL-SDR Blog V3/V4, NooElec NESDR).",
   "Un <b>adattatore OTG</b> da USB-C (telefono) a USB-A (chiavetta). Meglio ancora un cavetto OTG + una prolunga USB da 1-2 m: "
   "allontanare la chiavetta dal telefono riduce molto i disturbi.",
   "Un'<b>antenna</b>: quella in dotazione va bene per iniziare; nel capitolo 9 trovi come regolarla per ogni uso.",
   "Per mappe e satelliti serve la connessione internet del telefono (solo per scaricare mappe e orbite)."])
box("La chiavetta assorbe corrente dal telefono (circa 0,3 W) e scalda: è normale che sia tiepida. Per ascolti lunghi tieni il telefono in carica "
    "con un caricatore che abbia anche la presa USB, oppure usa un hub USB-C alimentato.", "tip")
H2("Che sintonizzatore ha la tua chiavetta?")
P("Il nome compare nella barra verde in alto (e in Impost.). Fa una grande differenza:")
table([
    ["Sintonizzatore", "Guadagno max", "Giudizio"],
    ["Rafael Micro R820T / R820T2 / R828D", "49,6 dB", "Ottimo: tutte le funzioni dell'app. È quello delle RTL-SDR Blog V3/V4 e NooElec NESDR."],
    ["Fitipower FC0012 / FC0013", "19,2 / 19,7 dB", "Economico, da vecchie chiavette TV: radio FM ok, segnali deboli (aerei, satelliti, ADS-B lontani) difficili. Serve antenna esterna, meglio con preamplificatore LNA."],
    ["Elonics E4000", "42 dB", "Buono ma raro; non riceve tra circa 1100 e 1250 MHz."],
], [52, 26, 92])
box("Con un sintonizzatore Fitipower l'app imposta da sola il guadagno manuale al massimo. Se vuoi migliorare davvero la ricezione, "
    "una chiavetta RTL-SDR Blog V4 (circa 40 €) è molto più sensibile, non richiede calibrazione e riceve anche le onde corte.", "note")

# ------------------------------------------------------------------ 2
H1("2. Installazione e primo avvio")
H2("Installare l'app")
B(["Scarica sul telefono il file <b>RadioSDR-fase4-v1.apk</b> (o la versione più recente) e aprilo dalla notifica o dall'app <i>File</i>.",
   "Android chiede di consentire l'installazione da quella fonte: tocca <b>Impostazioni → Consenti da questa fonte</b>, poi torna indietro e tocca <b>Installa</b>.",
   "Se compare Play Protect, scegli <b>Installa comunque</b>: l'app non è sul Play Store ma è firmata sempre con la stessa chiave.",
   "Gli aggiornamenti si installano sopra la versione precedente senza perdere preferiti e memorie."])
H2("Collegare la chiavetta")
B(["Inserisci la chiavetta nell'adattatore OTG e collegalo al telefono.",
   "Android mostra: <i>\"Aprire RadioSDR per gestire RTL2838UHIDIR?\"</i>. Metti la spunta su <b>Apri sempre</b> e tocca <b>OK</b>: "
   "da quel momento basta inserire la chiavetta per far partire l'app.",
   "Se l'app era già aperta tocca <b>Connetti</b> e concedi il permesso USB.",
   "In alto compare una barra verde: <i>RTL-SDR · Rafael Micro R820T · 2,40 MS/s</i>. Sei pronto."])
H2("Permessi che l'app può chiedere")
table([
    ["Permesso", "Perché", "Se rifiuti"],
    ["Notifiche", "Mostra la notifica di ricezione e il pulsante Stop quando lo schermo è spento.", "L'ascolto funziona lo stesso, ma senza notifica."],
    ["Posizione", "Centra le mappe su di te e calcola i passaggi dei satelliti sulla tua posizione.", "Viene usata Verona come posizione predefinita."],
    ["File (al salvataggio)", "Scegliere dove importare/esportare le memorie.", "Nessun problema: lo chiede solo quando serve."],
], [32, 80, 58])
box("La ricezione continua anche con lo schermo spento o con l'app in secondo piano (lo indica la notifica \"RadioSDR\"). "
    "Per fermare tutto tocca <b>Stop</b> nella notifica oppure <b>Disconnetti</b> nell'app.", "note")

# ------------------------------------------------------------------ 3
H1("3. Radio FM")
P("È la scheda più semplice: funziona come l'autoradio.")
B(["La <b>frequenza</b> è il numero grande in giallo. Sotto compare il nome della stazione (<b>PS</b>) e il testo scorrevole (<b>RadioText</b>), "
   "ad esempio titolo e artista del brano.",
   "I riquadri in alto si accendono quando: <b>STEREO</b> (trasmissione stereo ricevuta bene), <b>RDS</b> (dati della stazione ricevuti), "
   "<b>TP/TA</b> (stazione con notiziari sul traffico). La barra colorata indica la forza del segnale.",
   "<b>Cambiare stazione velocemente</b>: i <b>preferiti</b> sono pulsanti grandi subito sotto il nome della stazione (scorri la fila con il dito e tocca); "
   "<b>◀ ★ / ★ ▶</b> passano al preferito precedente/successivo; puoi anche <b>far scorrere il dito</b> a destra o a sinistra sopra la frequenza grande.",
   "<b>Scala di sintonia</b>: trascina il cursore come la manopola di una vecchia radio (passi di 50 kHz); le tacche gialle indicano i preferiti.",
   "<b>◀◀ ▶▶</b> cercano automaticamente la stazione precedente o successiva. <b>−0,1 / +0,1</b> spostano di 100 kHz.",
   "<b>Freq.</b> permette di scrivere direttamente un valore (es. 101,3). <b>★ Salva</b> aggiunge la stazione ai preferiti.",
   "<b>Memorizzazione automatica</b>: scansiona tutta la banda 87,5-108 MHz e salva ogni stazione col suo nome RDS (circa 4 secondi per stazione). "
   "Puoi aggiungerle a quelle esistenti o sostituirle tutte.",
   "Tieni premuto un preferito per <b>rinominarlo</b> o <b>eliminarlo</b>.",
   "<b>Stereo</b> si può spegnere: con segnale debole il mono è meno fruscioso. <b>Audio OFF</b> silenzia ma lascia attivo lo spettro.",
   "Puoi toccare lo spettro sotto il display per sintonizzarti su un picco."])
box("Se una stazione molto forte \"sporca\" le altre o senti distorsione, abbassa il guadagno (Impost. → disattiva <i>Guadagno automatico</i> "
    "e scegli 20-30 dB). Vicino ai ripetitori FM la chiavetta può saturare.", "tip")
H2("Calibrare la chiavetta (importante!)")
P("Il quarzo delle chiavette economiche non è preciso: la frequenza reale può essere sbagliata di 10-15 kHz. Per la radio FM non importa, "
  "ma per <b>aerei, PMR, radioamatori e nautica</b> il canale è stretto e la voce finisce fuori dal filtro: <b>non senti niente</b>. "
  "In fondo alla scheda Radio FM l'app mostra l'<i>Errore di frequenza chiavetta</i> misurato sulla stazione che stai ascoltando "
  "(le stazioni FM sono precisissime e fanno da riferimento).")
B(["Sintonizza una stazione FM <b>forte</b> e pulita.",
   "Tocca <b>Calibra</b> in fondo alla scheda Radio FM (usa la stazione che stai ascoltando), oppure in <b>Impost. → Calibrazione automatica</b>: "
   "da lì basta un tocco da qualunque schermata, l'app cerca da sola la stazione FM più forte e poi torna dov'eri. Dopo 10-15 secondi compare la correzione in ppm, che viene salvata e vale per tutte le funzioni.",
   "Va fatto una volta; ripetilo se cambi chiavetta. Con le chiavette con TCXO (RTL-SDR Blog V3/V4) l'errore è già quasi zero."])

# ------------------------------------------------------------------ 4
H1("4. Palmare (VHF/UHF, aereo, PMR, nautica, CB)")
P("Questa scheda imita una ricetrasmittente portatile, tipo Baofeng, ma solo in ricezione. Ci sono due \"lati\", <b>A</b> e <b>B</b>: "
  "ognuno è una piccola radio. Il lato selezionato ha la cornice gialla; tocca un display per selezionarlo.")
H2("I concetti di base")
table([
    ["Termine", "Significato pratico"],
    ["VFO", "Modo libero: scegli tu la frequenza e la cambi a passi con ▲ ▼."],
    ["MR (memorie)", "Modo canali: ▲ ▼ scorrono i canali salvati, ognuno con nome e impostazioni."],
    ["Banco", "Un gruppo di memorie: Personali, Aereo, PMR446, Nautica, CB 27 MHz. Ogni banco ha canali già pronti."],
    ["Squelch (SQL)", "Il \"silenziatore\": tiene muto il fruscio finché non arriva una trasmissione. 0 = sempre aperto, 1 = apre con segnali deboli, 9 = solo segnali forti. Di solito 2-4."],
    ["Tono CTCSS / DCS", "Un codice \"invisibile\" usato da ripetitori e gruppi. Se lo imposti, lo squelch si apre solo quando c'è quel codice. Il display mostra anche il tono ricevuto (Rx CT/DCS)."],
    ["NFM / AM", "Tipo di modulazione. NFM per radioamatori, PMR e nautica; AM per aerei e CB. L'app sceglie quella giusta per ogni banda."],
    ["Passo", "La distanza tra un canale e l'altro: 12,5 kHz (radioamatori, PMR), 25 kHz (nautica), 8,33 kHz (aerei), 10 kHz (CB)."],
], [32, 138])
H2("I pulsanti")
table([
    ["Pulsante", "Funzione"],
    ["▲ ▼", "Frequenza o canale successivo/precedente."],
    ["A/B", "Passa dal lato A al lato B e viceversa."],
    ["VFO / MR", "Alterna modo libero e modo memorie."],
    ["SCAN", "Scansione: cerca attività tra le memorie del banco (in MR) o su tutta la banda (in VFO). Si ferma su ogni trasmissione e riparte 2 secondi dopo la fine. Usa sempre il lato A."],
    ["DW", "Doppio ascolto: ascolta A e B contemporaneamente; senti quello che trasmette per primo. A e B devono stare entro circa 2,2 MHz."],
    ["PRI", "Canale prioritario: controlla periodicamente un canale importante e lo fa sentire appena è attivo. Si imposta dall'elenco memorie."],
    ["BANDA / BANCO", "In VFO cambia banda (2 m, 70 cm, Aereo, PMR446, Nautica, CB); in MR cambia banco."],
    ["SQL− SQL+", "Regola lo squelch."],
    ["TONO", "Imposta CTCSS o DCS (solo NFM)."],
    ["MONI", "Apre temporaneamente lo squelch per sentire anche i segnali debolissimi."],
    ["FREQ", "Scrivi una frequenza a mano."],
    ["PASSO", "Cambia modulazione (NFM/AM) e passo."],
    ["SALVA", "Salva la frequenza attuale in un banco/canale, con un nome."],
    ["MEMORIE", "Elenco dei canali: tocca per scegliere, matita per modificare; Importa/Esporta CSV e Ripristina preset."],
], [34, 136])
H2("Canali già pronti (preset)")
P("Ogni banco nasce con canali utili, che puoi modificare, cancellare o ripristinare con <b>Ripristina preset</b>:")
B(["<b>Personali</b> (128 canali): chiamata 2 m 145,500 · APRS 144,800 · ISS voce 145,800 · ISS APRS 145,825 · chiamata 70 cm 433,500.",
   "<b>Aereo</b>: aeroporto di Verona Villafranca (torre 118,650, ground 121,750, ATIS, avvicinamento 118,550 e altri), emergenza 121,500, aria-aria 123,450. "
   "Se avevi già installato l'app, tocca <b>Ripristina preset</b> nel banco Aereo per avere l'elenco aggiornato.",
   "<b>PMR446</b>: i 16 canali dei walkie-talkie senza licenza.",
   "<b>Nautica</b>: canale 16 (soccorso e chiamata) e i principali canali VHF marini.",
   "<b>CB 27 MHz</b>: i 40 canali in AM."])
box("Le frequenze di avvicinamento di Verona (nomi con il punto interrogativo) non sono confermate da tutte le fonti: verificale e correggile "
    "dall'elenco memorie. L'ATIS si chiama \"124,130\" ma, per come funziona la spaziatura a 8,33 kHz, la frequenza reale è 124,1250 MHz: è normale.", "note")
H2("Importare le memorie del tuo Baofeng")
P("Se usi <b>CHIRP</b> sul computer per programmare la radio: in CHIRP scegli <i>File → Esporta → CSV</i>, copia il file sul telefono, "
  "poi in RadioSDR apri <b>MEMORIE</b>, scegli il banco e tocca <b>Importa CSV</b>. Vengono letti nome, frequenza, modulazione e toni.")

# ------------------------------------------------------------------ 5
H1("5. Decoder: aerei, APRS, sensori, satelliti")
P("Qui la radio non serve ad \"ascoltare\" ma a <b>leggere dati</b>. Si usa un decoder alla volta: tocca <b>Avvia</b> nella sezione desiderata. "
  "Se passi a Radio FM o al Palmare il decoder si ferma.")
H2("ADS-B: gli aerei sulla mappa")
B(["Gli aerei trasmettono continuamente posizione, quota, velocità e nome del volo sulla frequenza 1090 MHz.",
   "Tocca <b>Avvia ADS-B</b>: compaiono sulla mappa (icona orientata secondo la rotta, con nome del volo e livello di volo) e nell'elenco, ordinato per distanza.",
   "Scegli la vista: <b>Mappa</b>, <b>Mappa + elenco</b> (divisa a metà) o <b>Elenco</b>. <b>Centra su di me</b> riporta la mappa sulla tua posizione.",
   "<b>Tocca un aereo</b> (sulla mappa o nell'elenco): si evidenzia, la mappa lo centra e compare una scheda con quota in metri, velocità in km/h, "
   "direzione, se sale o scende, distanza e direzione da te. <b>Info volo</b> apre la pagina online con tratta e tipo di aereo.",
   "<i>FL350</i> significa \"livello di volo 350\" = 35.000 piedi, circa 10.700 m. <i>kt</i> = nodi (1 nodo = 1,85 km/h).",
   "Antenna: accorciala a circa <b>6,5 cm</b> e mettila vicino a una finestra o all'aperto, il più in alto possibile. Con l'antenna giusta si vedono aerei a 200-300 km."])
H2("APRS: stazioni radioamatoriali")
B(["APRS è un sistema con cui radioamatori, auto e stazioni meteo inviano la propria posizione su 144,800 MHz.",
   "Tocca <b>Avvia APRS</b>: le stazioni compaiono sulla mappa e i pacchetti nell'elenco (posizione, distanza, velocità, commento).",
   "Scegli <b>145,825 ISS</b> per ricevere il ripetitore digitale della Stazione Spaziale (vedi più avanti).",
   "Antenna: circa <b>49 cm</b>, verticale."])
H2("Sensori 433 / 868 MHz")
B(["Molti oggetti di casa trasmettono brevi messaggi: termometri da esterno, stazioni meteo, sensori di porte e finestre, campanelli, telecomandi, sensori di pressione pneumatici.",
   "Scegli <b>433,92</b> (il più diffuso) o <b>868,3</b> e tocca <b>Avvia Sensori</b>. Ogni dispositivo diventa una scheda con le sue letture (temperatura, umidità, batteria…).",
   "Tocca una scheda per vedere i dati completi. Il riconoscimento è fatto da <b>rtl_433</b>, che conosce oltre 300 modelli.",
   "Antenna: <b>16,5 cm</b> per 433 MHz, <b>8 cm</b> per 868 MHz."])
H3("Sensori pressione pneumatici (TPMS)")
B(["Le auto moderne hanno in ogni ruota un sensore che trasmette pressione e temperatura, quasi sempre su <b>433,92 MHz</b> in Europa. "
   "Sono riconosciuti oltre 30 sistemi (Toyota, Renault, Citroën/Peugeot, Ford, Hyundai/Kia, BMW, Mercedes, Nissan, Schrader, TRW e molti TPMS aftermarket).",
   "Con il filtro <b>TPMS</b> vedi solo questi. La pressione è mostrata in <b>bar</b> (es. \"2,35 bar\"), come sul manometro del gommista.",
   "I sensori trasmettono soprattutto <b>quando l'auto si muove</b> (circa ogni minuto) e quando la pressione cambia: da ferma spesso tacciono. "
   "Per provare: tieni il telefono in auto durante un tragitto, oppure al bordo di una strada trafficata.",
   "Ogni sensore ha un <b>ID</b> univoco: annota quelli delle tue ruote per riconoscerle tra le auto che passano.",
   "Alcuni TPMS (Kia di nuova generazione, modelli USA a 315 MHz) usano parametri diversi e potrebbero non comparire."])
H3("Stazioni meteo e barometri")
B(["Con il filtro <b>Meteo</b> vedi termometri, igrometri, pluviometri, anemometri e <b>barometri</b>. La pressione atmosferica è in <b>hPa</b> (1013 hPa = media al livello del mare).",
   "Trasmettono la pressione, ad esempio: Fine Offset/Ecowitt/Froggit <b>WH25</b> e <b>WH32B</b> (sensore interno temperatura-umidità-pressione), WS90, "
   "Oregon Scientific BTHR918/BTHGN129, Alecto WS1200, LaCrosse WS7000, Telldus FT0385R.",
   "Attenzione: in molte stazioni il barometro è dentro il <b>display da tavolo</b> e non viene trasmesso via radio; in quel caso vedrai solo temperatura, umidità, vento e pioggia del sensore esterno.",
   "Le stazioni Ecowitt/Froggit vendute in Italia lavorano di solito su <b>868 MHz</b>: se a 433,92 non compaiono, prova 868,3.",
   "L'interruttore <b>Decoder aggiuntivi</b> (acceso di base) abilita anche Jansite TY02S, Jeep TPMS ed ELV WS 2000, che rtl_433 tiene spenti perché a volte danno letture fasulle."])
H2("Satelliti e Stazione Spaziale (ISS)")
B(["Scegli il satellite: <b>ISS</b>, <b>Meteor-M N2-3</b>, <b>Meteor-M N2-4</b>. L'app scarica le orbite da internet (una volta al giorno) e mostra i <b>prossimi passaggi</b>: orario, durata, direzione di comparsa e scomparsa, elevazione massima.",
   "<b>Elevazione</b>: quanto sale il satellite sull'orizzonte (0° = orizzonte, 90° = sopra la testa). I passaggi sopra 30° (in verde) sono i migliori; sotto 15° si riceve a fatica.",
   "Un passaggio della ISS dura circa 10 minuti. Durante il passaggio la frequenza si sposta leggermente (<b>effetto Doppler</b>): attiva <b>Correzione Doppler automatica</b> e l'app la insegue da sola.",
   "<b>Ascolta</b> su <i>Voce/SSTV</i> (145,800 FM) apre il Palmare già sintonizzato; su <i>APRS</i> (145,825) avvia il decoder APRS.",
   "La voce degli astronauti si sente solo durante i collegamenti programmati con le scuole (programma ARISS); l'APRS è attivo quasi sempre.",
   "I satelliti Meteor trasmettono immagini meteo: per ora vedi il segnale nello spettro; la decodifica delle immagini arriverà in un aggiornamento successivo."])
box("Per la ISS va bene l'antenna regolata a 49 cm, tenuta verticale e all'aperto. Meglio ancora un dipolo a V (capitolo 9). "
    "I NOAA 15, 18 e 19, i vecchi satelliti meteo, sono stati spenti nel 2025: non cercarli.", "tip")

# ------------------------------------------------------------------ 6
H1("6. Spettro e cascata")
P("Lo <b>spettro</b> è un grafico: in orizzontale le frequenze, in verticale la forza del segnale. Ogni trasmissione è un picco. "
  "La <b>cascata</b> (la parte colorata sotto) è la storia degli ultimi secondi: i segnali appaiono come strisce, che scendono verso il basso. "
  "Blu scuro = niente, giallo/rosso = segnale forte.")
table([
    ["Gesto o comando", "Effetto"],
    ["Tocco", "Sintonizza la frequenza toccata (in FM, o nel modo del Palmare se era attivo)."],
    ["Pressione lunga", "Mette un marker (al massimo 2): mostra frequenza e livello, e la differenza tra i due."],
    ["Pizzico con due dita", "Ingrandisce o rimpicciolisce; trascinando ti sposti."],
    ["Doppio tocco", "Torna alla vista completa."],
    ["Picchi", "Evidenzia e elenca i segnali più forti visibili."],
    ["Max hold", "Mantiene il massimo raggiunto da ogni frequenza: utile per scovare segnali brevi."],
    ["Segnalibri", "Elenco di frequenze interessanti (ADS-B, APRS, ISS, Meteor, sensori, radiosonde…): tocca per andarci; puoi aggiungere le tue."],
    ["Frequenza", "Vai a una frequenza qualsiasi da 24 a 1766 MHz."],
], [42, 128])
box("Una sottile linea fissa al centro dello spettro è normale: è un difetto tipico di queste chiavette (\"spike DC\"). "
    "L'app si sintonizza sempre un po' di lato per evitarlo.", "note")

# ------------------------------------------------------------------ 7
H1("7. Registrare")
B(["<b>● REC audio</b> (FM, Palmare, Spettro): salva ciò che senti in un file WAV nella cartella <b>Musica/RadioSDR</b>. "
   "Nel Palmare, con l'opzione attiva (Impost. → Registrazione), vengono registrati solo i momenti in cui lo squelch è aperto: niente minuti di silenzio.",
   "<b>● REC IQ</b>: salva il segnale radio \"grezzo\" di tutta la banda visibile, nella cartella <b>Download/RadioSDR</b>. Serve a chi vuole rianalizzarlo dopo "
   "con programmi per PC (SDR#, SDR++, GQRX). Occupa molto spazio: circa <b>4,8 MB al secondo</b> (17 GB all'ora); si ferma da solo a 4 GB.",
   "Il nome del file contiene data, ora e frequenza, quindi è facile ritrovarlo. Tocca di nuovo il pulsante per fermare."])
box("Registrare e conservare conversazioni private altrui può essere illecito. Registra liberamente radio commerciali e radioamatori; per il resto vedi il capitolo 12.", "warn")

# ------------------------------------------------------------------ 8
H1("8. Impostazioni consigliate")
table([
    ["Voce", "Cosa fa", "Consiglio"],
    ["Frequenza di campionamento", "Quanta banda vede la chiavetta alla volta.", "2,40 MS/s. Se compare \"persi …k\" nella barra in alto, scendi a 1,92."],
    ["Guadagno automatico", "Amplificazione regolata dalla chiavetta.", "Va bene per iniziare. Con R820T: manuale 35-45 dB (fino a 49,6), più basso se la FM distorce. Con Fitipower: manuale al massimo (19,7 dB). In Impost. il riquadro \"La tua chiavetta\" ha il pulsante <b>Applica guadagno consigliato</b>."],
    ["AGC digitale RTL2832U", "Seconda regolazione automatica.", "Spento."],
    ["Correzione ppm", "Corregge l'errore di frequenza del quarzo della chiavetta.", "Usa <b>Calibra</b> (calibrazione automatica su una stazione FM forte, cap. 3). Indispensabile per aerei, PMR e 2 m."],
    ["Bias-T", "Manda corrente sul cavo d'antenna per amplificatori esterni.", "Spento! Accendilo solo con antenne attive o LNA che lo richiedono."],
    ["Dimensione FFT", "Dettaglio dello spettro.", "2048. Valori alti = più dettaglio ma più lento."],
    ["Media spettro", "Rende la traccia più calma.", "50%."],
    ["Schermo sempre acceso", "Impedisce lo spegnimento dello schermo.", "Utile mentre guardi spettro e mappe."],
], [36, 62, 72])

# ------------------------------------------------------------------ 9 antenne
H1("9. Antenne: quale usare e quanto allungarla")
P("L'antenna è la parte più importante: una buona antenna vale più di qualunque regolazione. La regola semplice è che "
  "<b>ogni frequenza ha una lunghezza \"giusta\"</b>: un'antenna verticale (\"stilo\") riceve al meglio quando è lunga un quarto dell'onda radio. "
  "Formula: <b>lunghezza in cm ≈ 7125 ÷ frequenza in MHz</b>.")

def antenna_drawing():
    d = Drawing(170 * mm, 62 * mm)
    # stilo
    d.add(Rect(18 * mm, 6 * mm, 22 * mm, 6 * mm, fillColor=colors.HexColor("#555555"), strokeColor=None))
    d.add(Line(29 * mm, 12 * mm, 29 * mm, 52 * mm, strokeColor=ACC, strokeWidth=3))
    d.add(Line(36 * mm, 12 * mm, 36 * mm, 52 * mm, strokeColor=MUTED, strokeWidth=0.8))
    d.add(Line(34.5 * mm, 12 * mm, 37.5 * mm, 12 * mm, strokeColor=MUTED, strokeWidth=0.8))
    d.add(Line(34.5 * mm, 52 * mm, 37.5 * mm, 52 * mm, strokeColor=MUTED, strokeWidth=0.8))
    d.add(String(39 * mm, 31 * mm, "L (tabella)", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(10 * mm, 1 * mm, "Stilo verticale su base magnetica", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(10 * mm, 57 * mm, "A", fontName="Sans-B", fontSize=11, fillColor=ACC2))
    # dipolo verticale
    x = 85 * mm
    d.add(Circle(x, 31 * mm, 2.5 * mm, fillColor=colors.HexColor("#555555"), strokeColor=None))
    d.add(Line(x, 33.5 * mm, x, 53 * mm, strokeColor=ACC, strokeWidth=3))
    d.add(Line(x, 28.5 * mm, x, 9 * mm, strokeColor=ACC, strokeWidth=3))
    d.add(String(x + 4 * mm, 44 * mm, "L", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(x + 4 * mm, 17 * mm, "L", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(x - 22 * mm, 1 * mm, "Dipolo (due bracci uguali)", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(x - 25 * mm, 57 * mm, "B", fontName="Sans-B", fontSize=11, fillColor=ACC2))
    # dipolo a V orizzontale
    x2 = 140 * mm; y2 = 22 * mm
    d.add(Circle(x2, y2, 2.5 * mm, fillColor=colors.HexColor("#555555"), strokeColor=None))
    import math
    for sgn in (-1, 1):
        a = math.radians(90 - 60) * sgn
        d.add(Line(x2, y2, x2 + sgn * 27 * mm * math.cos(math.radians(30)), y2 + 27 * mm * math.sin(math.radians(30)),
                   strokeColor=ACC, strokeWidth=3))
    d.add(String(x2 - 7 * mm, y2 + 18 * mm, "120°", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(x2 - 26 * mm, 1 * mm, "Dipolo a V orizzontale (satelliti)", fontName="Sans", fontSize=8, fillColor=INK))
    d.add(String(x2 - 30 * mm, 57 * mm, "C", fontName="Sans-B", fontSize=11, fillColor=ACC2))
    return d
story.append(antenna_drawing()); SP(2)
P("<b>A – Stilo</b>: l'antenna telescopica su base magnetica fornita con molte chiavette. Allungala alla lunghezza L della tabella; "
  "appoggiata su una superficie metallica (tetto dell'auto, davanzale in ferro, coperchio di una pentola) funziona molto meglio. "
  "<b>B – Dipolo</b>: due stili uguali in direzioni opposte (kit \"dipolo\" della RTL-SDR Blog): ogni braccio lungo L. Verticale per quasi tutto, "
  "orizzontale per la radio FM in alcune zone. <b>C – Dipolo a V</b>: i due bracci aperti a 120°, sdraiato in orizzontale e orientato nord-sud: è l'antenna classica per satelliti.")

table([
    ["Uso", "Frequenza", "Lunghezza L (stilo o ogni braccio del dipolo)", "Antenna consigliata"],
    ["CB 27 MHz", "27 MHz", "263 cm (troppo lunga per lo stilo)", "Antenna CB esterna; con lo stilo tutto aperto si sente solo il vicino"],
    ["Radio FM", "88-108 MHz", "<b>72 cm</b>", "Stilo tutto aperto o dipolo; spesso basta anche corto"],
    ["Aerei (torre, ATIS)", "118-137 MHz", "<b>56 cm</b>", "Stilo verticale, il più in alto possibile"],
    ["Satelliti Meteor", "137 MHz", "<b>53 cm</b>", "Dipolo a V (C) all'aperto"],
    ["Radioamatori 2 m, APRS, ISS", "144-146 MHz", "<b>49 cm</b>", "Stilo o dipolo verticale; per la ISS anche il dipolo a V"],
    ["Nautica VHF", "156-162 MHz", "<b>45 cm</b>", "Stilo verticale"],
    ["DAB+ (prossimo aggiornamento)", "174-240 MHz", "<b>34 cm</b>", "Stilo verticale"],
    ["Radiosonde meteo", "400-406 MHz", "<b>18 cm</b>", "Stilo verticale all'aperto"],
    ["Radioamatori 70 cm", "430-440 MHz", "<b>16,5 cm</b>", "Stilo verticale"],
    ["Sensori 433", "433,92 MHz", "<b>16,5 cm</b>", "Stilo verticale"],
    ["PMR446", "446 MHz", "<b>16 cm</b>", "Stilo verticale"],
    ["Sensori 868", "868 MHz", "<b>8 cm</b>", "Stilo verticale corto"],
    ["Aerei ADS-B", "1090 MHz", "<b>6,5 cm</b>", "Stilo cortissimo, oppure antenna ADS-B dedicata (collineare) all'esterno"],
], [42, 24, 52, 52])
box("Lo stilo telescopico ha di solito 4-5 elementi: misura dalla base magnetica alla punta con un metro da sarta. Non serve precisione al millimetro: "
    "± 10% va benissimo. Se non vuoi misurare: <b>tutto aperto</b> per FM, aerei e 2 m; <b>chiuso a circa una spanna</b> (16 cm) per 433/446 MHz; "
    "<b>quasi tutto chiuso</b> per ADS-B.", "tip")
H2("Dove mettere l'antenna")
B(["<b>All'aperto o vicino a una finestra</b>: muri, cemento armato e vetri atermici bloccano molto il segnale. Balcone o tetto sono l'ideale.",
   "<b>In alto</b>: ogni metro in più aiuta, soprattutto per aerei e satelliti.",
   "<b>Lontano dai disturbi</b>: telefono, caricatori, PC, LED e TV producono rumore radio. Usa la prolunga USB per allontanare la chiavetta dal telefono.",
   "<b>Verticale</b> per quasi tutti gli usi (aerei, radioamatori, PMR, sensori, ADS-B); <b>orizzontale</b> per i satelliti meteo.",
   "Se usi un cavo d'antenna lungo, scegline uno di buona qualità (es. RG58 per pochi metri, RG6/RG213 oltre): un cavo scadente perde più di quanto guadagni l'antenna."])

# ------------------------------------------------------------------ 10 frequenze
H1("10. Elenco delle frequenze più usate")
P("Frequenze in MHz. \"Mod.\" indica la modulazione da usare (l'app la sceglie da sola nelle bande predefinite). "
  "La maggior parte è già nei preset o nei segnalibri dello spettro.")
H2("Radio e servizi pubblici")
table([
    ["Servizio", "Frequenze", "Mod.", "Note"],
    ["Radio FM commerciali", "87,5 – 108,0", "WFM", "Scheda Radio FM. Usa la memorizzazione automatica."],
    ["Radio digitale DAB+", "174 – 240 (blocchi 5A-13F)", "DAB", "Arriverà nel prossimo aggiornamento."],
    ["Banda aerea civile", "118,000 – 136,975", "AM", "Torri, avvicinamenti, ATIS. Canali a 8,33 o 25 kHz."],
    ["Emergenza aeronautica", "121,500", "AM", "Frequenza di soccorso internazionale."],
    ["Aria-aria", "123,450", "AM", "Comunicazioni tra piloti."],
    ["Verona Villafranca TWR", "118,650", "AM", "Torre di controllo."],
    ["Verona Villafranca GND", "121,750", "AM", "Controllo a terra (piazzali e rullaggio)."],
    ["Verona Villafranca ATIS", "124,130 (= 124,1250)", "AM", "Bollettino meteo e pista in uso, registrato e continuo."],
    ["Verona APP (AIP)", "118,550", "AM", "Avvicinamento: aerei in arrivo e partenza."],
    ["VHF nautico canale 16", "156,800", "NFM", "Soccorso e chiamata (mare, lago di Garda)."],
    ["VHF nautico canali comuni", "156,300 (6) · 156,600 (12) · 156,650 (13) · 156,700 (14)", "NFM", "Porti, navi, Capitaneria."],
    ["Radiosonde meteorologiche", "400 – 406", "–", "Palloni sonda lanciati più volte al giorno; utili per esperimenti."],
], [42, 46, 14, 68])
H2("Radioamatori e satelliti")
table([
    ["Servizio", "Frequenze", "Mod.", "Note"],
    ["Banda 2 m", "144,000 – 146,000", "NFM", "Radioamatori; ripetitori di zona: consulta l'elenco ARI della tua sezione."],
    ["Chiamata 2 m", "145,500", "NFM", "Frequenza di chiamata in FM."],
    ["APRS Europa", "144,800", "NFM", "Posizioni radioamatoriali (scheda Decoder)."],
    ["ISS voce / SSTV", "145,800", "NFM", "Collegamenti ARISS e immagini SSTV durante eventi annunciati."],
    ["ISS APRS digipeater", "145,825", "NFM", "Attivo quasi sempre durante i passaggi."],
    ["Banda 70 cm", "430,000 – 440,000", "NFM", "Radioamatori."],
    ["Chiamata 70 cm", "433,500", "NFM", "Frequenza di chiamata in FM."],
    ["Meteor-M N2-3", "137,900", "LRPT", "Immagini meteo (decoder in arrivo)."],
    ["Meteor-M N2-4", "137,100", "LRPT", "Immagini meteo (decoder in arrivo)."],
    ["Aerei ADS-B", "1090,000", "PPM", "Posizioni degli aerei (scheda Decoder)."],
], [42, 34, 14, 80])
H2("Uso libero e dispositivi")
table([
    ["Servizio", "Frequenze", "Mod.", "Note"],
    ["CB 27 MHz", "26,965 – 27,405 (40 canali)", "AM/FM", "Canale 9 (27,065) emergenza, 19 (27,185) strada. Serve un'antenna CB."],
    ["Dispositivi ISM 433", "433,050 – 434,790 (centro 433,92)", "OOK/FSK", "Termometri, stazioni meteo, telecomandi, sensori."],
    ["Dispositivi SRD 868", "868,0 – 870,0 (es. 868,3)", "FSK", "Sensori di allarme e domotica, contatori."],
], [42, 46, 14, 68])
H3("PMR446 – walkie-talkie senza licenza")
rows = [["Can.", "MHz", "Can.", "MHz", "Can.", "MHz", "Can.", "MHz"]]
for r in range(4):
    row = []
    for col in range(4):
        n = col * 4 + r + 1
        f = 446.00625 + (n - 1) * 0.0125
        row += [str(n), f"{f:.5f}".replace(".", ",")]
    rows.append(row)
table(rows, [12, 30.5, 12, 30.5, 12, 30.5, 12, 30.5])
P("I canali 1-8 sono quelli dei walkie-talkie economici più vecchi; 9-16 sono stati aggiunti più di recente (dal 2016 in poi). Molti apparecchi usano anche un tono CTCSS: "
  "lascia il tono su \"nessuno\" per sentire tutti, e guarda sul display quale tono ricevi (Rx CT).", "small")

# ------------------------------------------------------------------ 11 problemi
H1("11. Se qualcosa non funziona")
table([
    ["Problema", "Cosa fare"],
    ["\"Nessun RTL-SDR trovato\"", "Controlla adattatore OTG e prolunga; prova a scollegare e ricollegare. Alcuni adattatori economici non funzionano: provane un altro. "
     "Verifica che la chiavetta abbia il chip RTL2832U."],
    ["\"Permesso USB negato\"", "Scollega e ricollega la chiavetta; quando compare la richiesta metti la spunta su \"Apri sempre\" e conferma."],
    ["L'app si disconnette da sola", "Il telefono potrebbe non dare abbastanza corrente o il contatto è instabile: usa un altro cavo/adattatore, evita di muovere il connettore."],
    ["Audio a scatti, \"persi …k\" in alto", "Abbassa la frequenza di campionamento a 1,92 MS/s; chiudi app pesanti in secondo piano; disattiva il risparmio energetico per RadioSDR."],
    ["Solo fruscio", "Controlla che l'antenna sia avvitata bene e regolata (cap. 9); avvicinati a una finestra; prova il guadagno automatico o un valore alto (40 dB)."],
    ["Distorsione, segnali \"fantasma\" ovunque", "Guadagno troppo alto: impostalo a mano su 20-30 dB. Succede vicino ad antenne di radio FM o ripetitori telefonici."],
    ["Il guadagno arriva solo a 19,7 dB", "Non è un guasto: la chiavetta ha un sintonizzatore Fitipower FC0013, il cui massimo è proprio 19,7 dB (vedi cap. 1)."],
    ["Stazioni spostate di qualche kHz", "Calibra la chiavetta: Radio FM → stazione forte → Calibra."],
    ["Banda aerea, PMR o 2 m: nessuna voce", "1) <b>Calibra</b> la chiavetta (cap. 3). 2) Guadagno manuale alto: 40-49 dB con R820T, il massimo (19,7 dB) con Fitipower. "
     "3) Premi <b>MONI</b>: se senti fruscio la radio funziona. 4) Guarda <b>S/N</b> sul display: sotto 3 dB il segnale non arriva (antenna/posizione), sopra 6 dB dovresti sentirlo. "
     "5) Antenna 56 cm, verticale, all'aperto: torre, ground e ATIS trasmettono da terra e si ricevono solo con vista libera verso l'aeroporto; "
     "gli aerei in volo si sentono anche a 100-200 km. 6) In <b>VFO</b> banda Aereo usa <b>SCAN</b>: trova da sola le frequenze attive."],
    ["Lo squelch non si apre", "Abbassa SQL (2-3) o premi MONI. Controlla di non avere impostato un tono CTCSS/DCS diverso da quello trasmesso."],
    ["Nessun aereo in ADS-B", "Accorcia l'antenna a 6,5 cm, portala all'aperto o vicino a una finestra; imposta guadagno 40-49 dB. Gli aerei vicini all'orizzonte richiedono vista libera."],
    ["Sensori: errore all'avvio", "Reinstalla l'app (serve per estrarre il decoder rtl_433). Se persiste, annota il messaggio e segnalalo."],
    ["Mappa grigia / passaggi assenti", "Serve internet per scaricare mappe e orbite. Dopo il primo uso le orbite restano in memoria per qualche giorno."],
    ["Il telefono si scalda / batteria", "È normale con chiavetta e decoder attivi. Abbassa la luminosità o usa un hub alimentato."],
], [46, 124])

# ------------------------------------------------------------------ 12 legale
H1("12. Note legali in breve")
B(["RadioSDR <b>riceve soltanto</b>: non emette segnali e non richiede licenze.",
   "Ascoltare le trasmissioni destinate al pubblico (radio FM, DAB) e quelle dei <b>radioamatori</b> è pienamente lecito.",
   "Per le comunicazioni <b>non destinate al pubblico</b> (aeronautiche, marittime, PMR, CB tra privati) la legge italiana tutela la riservatezza: "
   "è vietato divulgarne o usarne il contenuto, e registrarle o diffonderle può costituire reato. Ascoltale per curiosità e studio, senza registrare né condividere.",
   "I dati ADS-B e APRS sono trasmessi apposta per essere ricevuti da chiunque; restano valide le regole sulla privacy se li pubblichi.",
   "Le mappe sono © dei contributori OpenStreetMap; le orbite provengono da CelesTrak.",
   "L'app è software libero (licenza GPL-2.0 o successiva) e include componenti open source: librtlsdr, libusb, KissFFT, Oboe, rtl_433, predict4java, osmdroid."])
P("Queste note sono una sintesi divulgativa e non sostituiscono il parere di un professionista.", "small")

# ------------------------------------------------------------------ 13 glossario
H1("13. Glossario")
table([
    ["Parola", "Significato"],
    ["SDR", "Software Defined Radio: radio in cui gran parte del lavoro è fatto dal software."],
    ["MHz / kHz", "Unità di frequenza. 1 MHz = 1000 kHz. La radio FM \"101,3\" è a 101,3 MHz."],
    ["Modulazione", "Il modo in cui la voce o i dati sono \"caricati\" sull'onda radio: FM, AM, ecc."],
    ["WFM / NFM", "FM larga (radio commerciali) e FM stretta (radioamatori, PMR, nautica)."],
    ["AM", "Modulazione d'ampiezza, usata da aerei e CB."],
    ["RDS", "Dati inviati dalle radio FM: nome della stazione, testo, ora."],
    ["Squelch", "Silenziatore del fruscio quando nessuno trasmette."],
    ["CTCSS / DCS", "Toni o codici subaudio che fanno aprire lo squelch solo per un certo gruppo o ripetitore."],
    ["Ripetitore", "Stazione in alto che riceve e ritrasmette per coprire una zona più ampia."],
    ["Guadagno", "Quanto la chiavetta amplifica i segnali. Troppo poco: si sente poco; troppo: distorsione."],
    ["Spettro / cascata", "Grafico delle frequenze e la sua storia nel tempo."],
    ["IQ", "Il segnale radio grezzo, prima di essere trasformato in audio."],
    ["ADS-B", "Sistema con cui gli aerei trasmettono la propria posizione su 1090 MHz."],
    ["APRS", "Sistema radioamatoriale di posizioni e messaggi su 144,800 MHz."],
    ["Doppler", "Piccolo spostamento di frequenza dovuto alla velocità del satellite."],
    ["Elevazione / Azimut", "Altezza sull'orizzonte e direzione (0° nord, 90° est, 180° sud, 270° ovest)."],
    ["ppm", "Parti per milione: misura del piccolo errore di frequenza della chiavetta."],
    ["OTG", "On-The-Go: la funzione che permette al telefono di usare dispositivi USB."],
], [34, 136])

# ------------------------------------------------------------------ 14 collaudo
H1("14. Lista di controllo per il collaudo")
P("Per provare l'app in modo ordinato. Annota l'esito e mandami le righe che non vanno, con una breve descrizione (e se possibile uno screenshot).")
check = [
    ["#", "Prova", "Come", "Esito atteso", "OK?"],
    ["1", "Collegamento", "Inserisci la chiavetta", "Si apre l'app, barra verde con R820T", ""],
    ["1b", "Calibrazione", "Radio FM, stazione forte → Calibra", "Messaggio con la correzione in ppm; errore poi vicino a 0", ""],
    ["2", "FM stereo", "Sintonizza una radio locale forte", "Audio pulito, badge STEREO", ""],
    ["3", "RDS", "Resta 10 s sulla stazione", "Nome stazione e testo scorrevole", ""],
    ["4", "Ricerca FM", "◀◀ / ▶▶", "Si ferma sulle stazioni", ""],
    ["5", "Memorizzazione automatica", "FM → Memorizzazione automatica", "Preferiti con i nomi RDS", ""],
    ["6", "Schermo spento", "Spegni lo schermo per 5 min", "L'audio continua; Stop nella notifica funziona", ""],
    ["7", "Spettro", "Pizzica, tocca, pressione lunga", "Zoom, sintonia, marker con livello", ""],
    ["8", "Palmare 2 m", "Banco Personali, CHIAM 2M", "Squelch chiuso a riposo, si apre con trasmissioni", ""],
    ["9", "Toni", "Ascolta un ripetitore locale", "Compare \"Rx CT …\" col tono del ripetitore", ""],
    ["10", "Scansione", "Banco PMR446 → SCAN", "Si ferma su un walkie-talkie acceso vicino", ""],
    ["11", "Doppio ascolto", "A e B su due canali 2 m, DW", "Senti chi trasmette su A o B", ""],
    ["12", "Aereo", "Banco Aereo → VRN ATIS", "Bollettino registrato in AM", ""],
    ["13", "Import CHIRP", "MEMORIE → Importa CSV", "Canali del Baofeng presenti", ""],
    ["14", "Registrazione audio", "REC audio 30 s", "File in Musica/RadioSDR riproducibile", ""],
    ["15", "Registrazione IQ", "REC IQ 10 s", "File in Download/RadioSDR (~48 MB)", ""],
    ["16", "ADS-B", "Decoder → ADS-B → Avvia (antenna 6,5 cm)", "Aerei su mappa ed elenco", ""],
    ["17", "APRS", "Decoder → APRS 144,800", "Stazioni sulla mappa", ""],
    ["18", "Sensori", "Decoder → Sensori 433,92", "Schede di sensori/telecomandi vicini", ""],
    ["18b", "TPMS", "Sensori 433,92, filtro TPMS, in auto in movimento", "4 sensori con pressione in bar", ""],
    ["18c", "Barometro", "Sensori 868,3 o 433,92, filtro Meteo", "Pressione in hPa (se il sensore la trasmette)", ""],
    ["19", "Passaggi ISS", "Decoder → Satelliti → ISS", "Orari simili a heavens-above.com", ""],
    ["20", "ISS APRS", "Durante un passaggio alto: Ascolta APRS + Doppler", "Pacchetti dalla ISS (RS0ISS) o da stazioni via ISS", ""],
]
data = []
for i, r in enumerate(check):
    data.append([Paragraph(c, ss["cellb"] if i == 0 else ss["cell"]) for c in r])
t = Table(data, colWidths=[10 * mm, 32 * mm, 52 * mm, 62 * mm, 14 * mm], repeatRows=1)
st = [("GRID", (0, 0), (-1, -1), 0.4, GRID), ("BACKGROUND", (0, 0), (-1, 0), ACC), ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
      ("TOPPADDING", (0, 0), (-1, -1), 4), ("BOTTOMPADDING", (0, 0), (-1, -1), 4)]
for i in range(2, len(check), 2): st.append(("BACKGROUND", (0, i), (-2, i), SOFT))
t.setStyle(TableStyle(st)); story.append(t)

doc.multiBuild(story)
print("ok")
