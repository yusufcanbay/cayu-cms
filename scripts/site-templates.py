"""
Writes the website templates (services/core/src/main/resources/site-templates/<key>/site.json) — easier to read and
change here than in the JSON. Run from the project folder after a change: python3 scripts/site-templates.py
Texts in German; [[Name]], [[Straße und Hausnummer]], [[PLZ]], [[Ort]], [[Telefon]], [[E-Mail]] are filled in from what
is typed before a template is applied. Other [[…]] keep their page offline until filled in — so pages the start page
links to must have none (SiteTemplateTest checks it). Photos and their sources: see LIZENZEN.md beside the templates.
"""
import json, copy, os, sys
ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
T = ROOT + "/services/core/src/main/resources/site-templates"
IMPRINT = json.load(open(ROOT + "/services/core/src/main/resources/page-templates/imprint.json"))
de = lambda s: {"de": s}
uid = iter(range(1, 1000))
def b(type_, data, options=None, id_=None):
    block = {"type": type_, "id": id_ or f"b{next(uid)}", "data": data}
    if options: block["options"] = options
    return block

def contact(heading="So erreichen Sie uns"):
    return b("contact-box", {"heading": de(heading), "name": "[[Name]]", "street": "[[Straße und Hausnummer]]",
             "postalCode": "[[PLZ]]", "city": "[[Ort]]", "phone": "[[Telefon]]", "email": "[[E-Mail]]"})

def hours(heading, days, note):
    return b("opening-hours", {"heading": de(heading), "days": days, "note": de(note)})

WEEK = lambda f, t, f2=None, t2=None, days=("mon","tue","wed","thu","fri"): [
    dict({"day": d, "from": f, "to": t}, **({"from2": f2, "to2": t2} if f2 else {})) for d in days]

def field(id_, type_, label, required=False, **extra):
    f = {"id": id_, "type": type_, "label": de(label), "required": required}
    for k, v in extra.items():
        if k == "hint": f["hint"] = de(v)
        elif k == "options": f["options"] = [{"value": val, "label": de(lab)} for val, lab in v]
        else: f[k] = v
    return f

def imprint(professional):
    """The general legal notice — the address filled from the basics, the professional part per trade."""
    blocks = copy.deepcopy(IMPRINT["blocks"])
    for block in blocks:
        for lang in list(block["data"].get("text", {}).keys()) if isinstance(block["data"].get("text"), dict) else []:
            if lang != "de": del block["data"]["text"][lang]
        t = block["data"].get("text", {}).get("de", "") if isinstance(block["data"].get("text"), dict) else ""
        t = (t.replace("[[Name der Praxis bzw. des Unternehmens, ggf. Rechtsform]]", "[[Name]]")
              .replace("[[Postleitzahl und Ort]]", "[[PLZ]] [[Ort]]")
              .replace("[[Telefonnummer]]", "[[Telefon]]").replace("[[E-Mail-Adresse]]", "[[E-Mail]]"))
        if "Berufsrechtliche Angaben" in json.dumps(block, ensure_ascii=False) and block["type"] == "heading":
            block["data"]["text"] = de(professional[0])
        if t.startswith("<p>[[Nur für Berufe mit Kammer"):
            t = professional[1]
        if isinstance(block["data"].get("text"), dict):
            block["data"]["text"] = de(t)
    return blocks

# "legal": the website goes online only once these are filled in (legal notice and privacy policy are a must)
LEGAL = lambda prof: [
    {"key": "impressum", "slug": "impressum", "title": "Impressum", "legal": True, "blocks": imprint(prof)},
    {"key": "datenschutz", "slug": "datenschutz", "title": "Datenschutz", "legal": True, "template": "privacy"},
    {"key": "barrierefreiheit", "slug": "barrierefreiheit", "title": "Barrierefreiheit", "template": "accessibility"}]
FOOTER = [{"page": "impressum", "label": "Impressum"}, {"page": "datenschutz", "label": "Datenschutz"},
          {"page": "barrierefreiheit", "label": "Barrierefreiheit"}]

# the format of a website template (TemplateFormat.java) — raise both together, with a migration step there
FORMAT = {"format": "cayu-site-template", "version": 1}

def save(key, site):
    site = {**FORMAT, **site}
    os.makedirs(f"{T}/{key}", exist_ok=True)
    json.dump(site, open(f"{T}/{key}/site.json", "w"), ensure_ascii=False, indent=2)
    print("written", key)

# ── 1. Arzt- und Therapiepraxis ────────────────────────────────────────────────────────────────────────────────
PRAXIS_HOURS = hours("Sprechzeiten", WEEK("08:00", "12:00", "15:00", "18:00", ("mon", "tue", "thu")) + WEEK("08:00", "12:00", days=("wed", "fri")),
    "<p>Termine nach Vereinbarung. Telefonisch erreichen Sie uns zu den Sprechzeiten.</p>")
save("praxis", {
  "photo": "hero-sprechstunde.jpg",
  # shown in the preview before the template is applied (the real ones are asked for then)
  "example": {"Name": "Praxis Dr. Sonne", "Straße und Hausnummer": "Lindenstraße 12", "PLZ": "10115", "Ort": "Berlin", "Telefon": "030 123 456 0", "E-Mail": "praxis@beispiel.de"},
  "design": {"color": "blue", "scheme": "calm", "theme": "klar", "font": "atkinson", "corners": "rounded", "nav": "top"},
  "media": [
    {"key": "hero", "file": "hero-sprechstunde.jpg", "alt": "Ein Arzt bespricht mit einer Patientin am Schreibtisch die Behandlung"},
    {"key": "advice", "file": "beratung.jpg", "alt": "Eine Ärztin bespricht mit einem Patienten die Untersuchungsergebnisse"},
    {"key": "pressure", "file": "blutdruck.jpg", "alt": "Eine Fachkraft misst einer Patientin den Blutdruck"},
    {"key": "care", "file": "zuwendung.jpg", "alt": "Ein Pfleger hält einer älteren Patientin lächelnd die Hand"},
    {"key": "doctor", "file": "team-arzt.jpg", "alt": "Porträt eines Arztes im weißen Kittel"},
    {"key": "assistant", "file": "team-kollegin.jpg", "alt": "Porträt einer Praxismitarbeiterin mit Tablet"}],
  "forms": [{"key": "request", "name": "Anfrage", "consentPage": "datenschutz", "definition": {"fields": [
      field("name", "text", "Ihr Name", True, maxLength=200, autocomplete="name"),
      field("birthday", "date", "Geburtsdatum", True, autocomplete="bday"),
      field("phone", "phone", "Telefon (für Rückruf)", True, autocomplete="tel"),
      field("email", "email", "E-Mail", autocomplete="email"),
      field("subject", "select", "Anliegen", True, options=[("termin", "Terminanfrage"), ("rezept", "Folgerezept"),
            ("ueberweisung", "Überweisung"), ("frage", "Sonstige Frage")]),
      field("message", "textarea", "Nachricht", maxLength=2000,
            hint="<p>Bitte schreiben Sie hier <strong>keine Beschwerden oder Diagnosen</strong> — darüber sprechen wir persönlich. Bei Rezepten: Name des Medikaments genügt.</p>")],
    "successMessage": de("Danke! Wir melden uns innerhalb von zwei Werktagen.")}}],
  "home": "start",
  "pages": [
    {"key": "start", "slug": "start", "title": "Willkommen", "description": "[[Name]] in [[Ort]] — Sprechzeiten, Leistungen und Terminanfrage.", "blocks": [
      b("hero", {"heading": de("[[Name]]"), "text": de("<p>Ihre Praxis in [[Ort]] — persönlich, nah und mit Zeit für Sie.</p>"),
        "image": "$media:hero", "buttonLabel": de("Termin anfragen"), "buttonLink": "/kontakt/", "buttonIcon": "calendar"}, {"imageStyle": "cover"}),
      PRAXIS_HOURS,
      b("cards", {"heading": de("Wie können wir helfen?"), "items": [
        {"icon": "stethoscope", "title": de("Leistungen"), "text": de("<p>Vorsorge, Behandlung und Beratung — alles im Überblick.</p>"), "link": "/leistungen/", "linkLabel": de("Zu den Leistungen")},
        {"icon": "prescription", "title": de("Rezept und Überweisung"), "text": de("<p>Folgerezepte und Überweisungen bestellen Sie bequem online oder telefonisch.</p>"), "link": "/kontakt/", "linkLabel": de("Jetzt anfragen")},
        {"icon": "ambulance", "title": de("Notfall"), "text": de("<p>Bei Lebensgefahr: <strong>112</strong>. Außerhalb der Sprechzeiten: ärztlicher Bereitschaftsdienst <strong>116 117</strong>.</p>")}]}),
      b("text-image", {"heading": de("Willkommen in unserer Praxis"), "text": de("<p>Wir nehmen uns Zeit für Sie und Ihre Familie — von der Vorsorge bis zur Begleitung bei chronischen Erkrankungen. Unser Team freut sich auf Sie.</p>"),
        "image": "$media:advice"}),
      contact()]},
    {"key": "leistungen", "slug": "leistungen", "title": "Leistungen", "blocks": [
      b("text", {"text": de("<p>Wir sind Ihre erste Anlaufstelle bei allen Fragen rund um Ihre Gesundheit. Hier finden Sie unsere Leistungen im Überblick.</p>")}),
      b("cards", {"items": [
        {"icon": "clipboard-heart", "title": de("Vorsorge"), "text": de("<p>Gesundheits-Check, Krebsfrüherkennung und Hautkrebs-Screening.</p>")},
        {"icon": "vaccine", "title": de("Impfungen"), "text": de("<p>Standard- und Reiseimpfungen nach den Empfehlungen der STIKO.</p>")},
        {"icon": "heart-rate-monitor", "title": de("Chronische Erkrankungen"), "text": de("<p>Begleitung bei Diabetes, Bluthochdruck und Herzerkrankungen.</p>")},
        {"icon": "microscope", "title": de("Labor und EKG"), "text": de("<p>Blutuntersuchungen, EKG und weitere Diagnostik in der Praxis.</p>")},
        {"icon": "home-heart", "title": de("Hausbesuche"), "text": de("<p>Wenn Sie nicht in die Praxis kommen können, kommen wir zu Ihnen.</p>")},
        {"icon": "messages", "title": de("Beratung"), "text": de("<p>Zeit für Ihre Fragen — zu Befunden, Medikamenten und Ihrer Gesundheit.</p>")}]}, {"columns": 3}),
      b("text-image", {"heading": de("Vorsorge und Früherkennung"), "text": de("<p>Regelmäßige Vorsorge hilft, Krankheiten früh zu erkennen. Wir beraten Sie, welche Untersuchungen für Sie sinnvoll sind und welche Ihre Krankenkasse übernimmt.</p>"),
        "image": "$media:pressure"}, {"imagePosition": "left"}),
      b("faq", {"heading": de("Häufige Fragen"), "items": [
        {"question": de("Brauche ich einen Termin?"), "answer": de("<p>Ja, bitte vereinbaren Sie einen Termin telefonisch oder über das Anfrageformular. Bei akuten Beschwerden rufen Sie uns bitte an.</p>")},
        {"question": de("Was soll ich mitbringen?"), "answer": de("<p>Ihre Versichertenkarte, Ihren Medikamentenplan und — falls vorhanden — Befunde oder Arztbriefe.</p>")},
        {"question": de("Wie bekomme ich ein Folgerezept?"), "answer": de("<p>Über das Anfrageformular oder telefonisch. Das E-Rezept können wir ausstellen, wenn Ihre Versichertenkarte in diesem Quartal bei uns eingelesen wurde.</p>")},
        {"question": de("Nehmen Sie neue Patientinnen und Patienten auf?"), "answer": de("<p>Bitte rufen Sie uns an — wir sagen Ihnen gern, ob wir derzeit neue Patientinnen und Patienten aufnehmen.</p>")}]}),
      b("call-to-action", {"heading": de("Fragen zu einer Leistung?"), "text": de("<p>Rufen Sie uns an — wir beraten Sie gern.</p>"),
        "buttonLabel": de("Jetzt anrufen"), "buttonLink": "tel:[[Telefon]]", "buttonIcon": "phone"}, {"background": "primary"})]},
    {"key": "team", "slug": "team", "title": "Team", "blocks": [
      b("team", {"heading": de("Unser Praxisteam"), "members": [
        {"name": "[[Name, Titel]]", "role": de("[[Fachärztin/Facharzt für …]]"), "image": "$media:doctor"},
        {"name": "[[Name]]", "role": de("Medizinische Fachangestellte, Anmeldung"), "image": "$media:assistant"}]}),
      b("text-image", {"heading": de("Unsere Praxis"), "text": de("<p>Die Praxis liegt im [[Stockwerk]] und ist [[stufenlos / mit Aufzug]] erreichbar.</p>"), "image": "$media:care"})]},
    {"key": "kontakt", "slug": "kontakt", "title": "Kontakt", "blocks": [
      contact(), PRAXIS_HOURS,
      b("call-to-action", {"heading": de("Im Notfall"), "text": de("<p>Bei Lebensgefahr wählen Sie bitte sofort <strong>112</strong>. Außerhalb unserer Sprechzeiten erreichen Sie den ärztlichen Bereitschaftsdienst unter <strong>116 117</strong>.</p>")}, {"background": "accent"}),
      b("form", {"heading": de("Termin, Rezept oder Frage"), "form": "$form:request"})]},
  ] + LEGAL(("Berufsrechtliche Angaben",
      "<p>Gesetzliche Berufsbezeichnung: [[Ärztin/Arzt bzw. Psychotherapeutin/Psychotherapeut]], verliehen in Deutschland<br>Zuständige Kammer: [[Landesärztekammer bzw. Psychotherapeutenkammer]]<br>Zuständige Aufsichtsbehörde: [[Kassenärztliche Vereinigung bzw. Gesundheitsamt]]<br>Berufsrechtliche Regelungen: Berufsordnung der [[Kammer]], Heilberufe-Kammergesetz [[Land]] — einsehbar unter [[Website der Kammer]]</p><p>[[Physiotherapie hat keine Kammer — dann diesen Abschnitt löschen.]]</p>")),
  "menus": {"MAIN": [{"page": "start", "label": "Start"}, {"page": "leistungen", "label": "Leistungen"}, {"page": "team", "label": "Team"}, {"page": "kontakt", "label": "Kontakt"}], "FOOTER": FOOTER}})

# ── 2. Tierarztpraxis ─────────────────────────────────────────────────────────────────────────────────────────
VET_HOURS = hours("Sprechzeiten", WEEK("09:00", "12:00", "15:00", "18:30", ("mon", "tue", "thu", "fri")) + WEEK("09:00", "12:00", days=("wed", "sat")),
    "<p>Bitte vereinbaren Sie telefonisch einen Termin — so vermeiden wir lange Wartezeiten für Sie und Ihr Tier.</p>")
save("tierarzt", {
  "photo": "hero-welpe.jpg",
  # shown in the preview before the template is applied (the real ones are asked for then)
  "example": {"Name": "Tierarztpraxis am Park", "Straße und Hausnummer": "Parkweg 3", "PLZ": "50667", "Ort": "Köln", "Telefon": "0221 987 654", "E-Mail": "tierarzt@beispiel.de"},
  "design": {"color": "teal", "scheme": "calm", "theme": "sanft", "font": "nunito", "corners": "rounded", "nav": "top"},
  "media": [
    {"key": "hero", "file": "hero-welpe.jpg", "alt": "Ein junger Cocker Spaniel liegt im Gras"},
    {"key": "exam", "file": "behandlung.jpg", "alt": "Ein kleiner Hund sitzt auf dem Behandlungstisch einer Tierarztpraxis"},
    {"key": "cats", "file": "katzen.jpg", "alt": "Eine Katze kuschelt mit ihren Kätzchen"},
    {"key": "rabbit", "file": "kaninchen.jpg", "alt": "Ein Kaninchen sitzt auf Pflastersteinen"}],
  "forms": [{"key": "request", "name": "Terminanfrage", "consentPage": "datenschutz", "definition": {"fields": [
      field("note", "note", "<p><strong>Kein Notfall-Kanal:</strong> Im Notfall rufen Sie uns bitte an.</p>"),
      field("name", "text", "Ihr Name", True, maxLength=200, autocomplete="name"),
      field("phone", "phone", "Telefon", True, autocomplete="tel"),
      field("email", "email", "E-Mail", autocomplete="email"),
      field("species", "select", "Tierart", True, options=[("hund", "Hund"), ("katze", "Katze"), ("kleintier", "Kaninchen, Meerschweinchen o. ä."),
            ("vogel", "Vogel"), ("anderes", "Anderes Tier")]),
      field("pet", "text", "Name des Tieres", maxLength=100),
      field("subject", "select", "Anliegen", True, options=[("impfung", "Impfung"), ("kontrolle", "Kontrolle"), ("kastration", "Kastration"),
            ("beschwerden", "Beschwerden"), ("sonstiges", "Sonstiges")]),
      field("message", "textarea", "Nachricht / Wunschtermin", maxLength=2000)],
    "successMessage": de("Danke! Wir melden uns telefonisch für einen Termin.")}}],
  "home": "start",
  "pages": [
    {"key": "start", "slug": "start", "title": "Willkommen", "description": "[[Name]] in [[Ort]] — für Hund, Katze und Kleintier.", "blocks": [
      b("hero", {"heading": de("[[Name]]"), "text": de("<p>Ihre Tierarztpraxis in [[Ort]] — für Hund, Katze und Kleintier.</p>"),
        "image": "$media:hero", "buttonLabel": de("Termin vereinbaren"), "buttonLink": "tel:[[Telefon]]", "buttonIcon": "phone"}, {"imageStyle": "cover"}),
      VET_HOURS,
      b("call-to-action", {"heading": de("Notfall?"), "text": de("<p>Außerhalb der Sprechzeiten hilft Ihnen der tierärztliche Notdienst weiter.</p>"),
        "buttonLabel": de("Zum Notdienst"), "buttonLink": "/notdienst/", "buttonIcon": "ambulance"}, {"background": "primary"}),
      b("cards", {"heading": de("Unsere Leistungen"), "items": [
        {"icon": "stethoscope", "title": de("Untersuchung und Impfung"), "text": de("<p>Gesundheits-Check, Impfungen und Entwurmung.</p>")},
        {"icon": "heart-rate-monitor", "title": de("Ultraschall und Röntgen"), "text": de("<p>Moderne Diagnostik direkt in der Praxis.</p>")},
        {"icon": "microscope", "title": de("Labor"), "text": de("<p>Blut- und Urinuntersuchungen mit schnellen Ergebnissen.</p>")},
        {"icon": "dental", "title": de("Zahnbehandlung"), "text": de("<p>Zahnsteinentfernung und Zahnsanierung.</p>")},
        {"icon": "first-aid-kit", "title": de("Chirurgie"), "text": de("<p>Kastrationen und Operationen in Narkose.</p>")},
        {"icon": "paw", "title": de("Beratung"), "text": de("<p>Zu Ernährung, Verhalten und Vorsorge.</p>")}]}, {"columns": 3}),
      b("text-image", {"heading": de("Gut aufgehoben"), "text": de("<p>Wir nehmen uns Zeit für Ihr Tier und für Ihre Fragen. Bitte bringen Sie Katzen und Kleintiere in einer Transportbox und Hunde an der Leine.</p>"),
        "image": "$media:exam"}),
      contact()]},
    {"key": "leistungen", "slug": "leistungen", "title": "Leistungen", "blocks": [
      b("text", {"text": de("<p>Wir behandeln Hunde, Katzen und Kleintiere wie Kaninchen und Meerschweinchen. Bitte bringen Sie den Impfausweis bzw. EU-Heimtierausweis Ihres Tieres mit.</p>")}),
      b("text-image", {"heading": de("Vorsorge und Impfungen"), "text": de("<p>Regelmäßige Untersuchungen, Impfungen und Parasitenschutz halten Ihr Tier gesund. Wir erinnern Sie gern an den nächsten Termin.</p>"), "image": "$media:cats"}),
      b("text-image", {"heading": de("Kleintiere"), "text": de("<p>Auch Kaninchen, Meerschweinchen und andere Kleintiere sind bei uns in guten Händen — mit Beratung zu Haltung und Ernährung.</p>"), "image": "$media:rabbit"}, {"imagePosition": "left"}),
      b("heading", {"text": de("Kosten"), "level": 2}),
      b("text", {"text": de("<p>Wir rechnen nach der Gebührenordnung für Tierärzte (GOT) ab. Im Notdienst fallen eine gesetzliche Notdienstgebühr und mindestens der zweifache Gebührensatz an.</p>")}),
      b("faq", {"heading": de("Häufige Fragen"), "items": [
        {"question": de("Brauche ich einen Termin?"), "answer": de("<p>Ja, bitte rufen Sie vorher an. In dringenden Fällen finden wir kurzfristig eine Lösung.</p>")},
        {"question": de("Machen Sie Hausbesuche?"), "answer": de("<p>Bitte sprechen Sie uns an — in vielen Fällen ist ein Hausbesuch nach Absprache möglich.</p>")},
        {"question": de("Kann ich mit Karte zahlen?"), "answer": de("<p>Sie können bar oder mit Karte bezahlen.</p>")}]})]},
    {"key": "team", "slug": "team", "title": "Team", "blocks": [
      b("team", {"heading": de("Unser Team"), "members": [
        {"name": "[[Name, Titel]]", "role": de("Tierärztin/Tierarzt")},
        {"name": "[[Name]]", "role": de("Tiermedizinische Fachangestellte")}]}),
      b("text", {"text": de("<p>[[Ein paar Sätze über Ihre Praxis: seit wann, Schwerpunkte, Ausstattung.]]</p>")})]},
    {"key": "notdienst", "slug": "notdienst", "title": "Notdienst", "blocks": [
      b("call-to-action", {"heading": de("Tierärztlicher Notdienst"), "text": de("<p>Außerhalb der Sprechzeiten rufen Sie uns bitte an — die Ansage nennt Ihnen den diensthabenden Notdienst. Bitte rufen Sie immer vorher an, bevor Sie kommen.</p>"), "buttonLabel": de("Jetzt anrufen"), "buttonLink": "tel:[[Telefon]]", "buttonIcon": "phone"}, {"background": "primary"}),
      b("text", {"text": de("<p>Am Wochenende und an Feiertagen übernimmt reihum eine Praxis der Region den Notdienst. Den Notdienst in Ihrer Nähe finden Sie auch über Ihre Landestierärztekammer.</p><p>Im Notdienst fallen eine gesetzliche Notdienstgebühr und mindestens der zweifache Gebührensatz nach GOT an.</p>")}),
      b("text", {"text": de("<p><strong>Bei Vergiftungsverdacht</strong> bringen Sie bitte die Verpackung oder einen Rest des Stoffes mit.</p>")})]},
    {"key": "kontakt", "slug": "kontakt", "title": "Kontakt", "blocks": [
      contact(), VET_HOURS, b("form", {"heading": de("Terminanfrage"), "form": "$form:request"})]},
  ] + LEGAL(("Berufsrechtliche Angaben",
      "<p>Gesetzliche Berufsbezeichnung: Tierärztin/Tierarzt, verliehen in Deutschland<br>Zuständige Kammer: [[Landestierärztekammer]]<br>Zuständige Aufsichtsbehörde: [[Landestierärztekammer bzw. Veterinäramt]]<br>Berufsrechtliche Regelungen: Berufsordnung der [[Landestierärztekammer]], Heilberufe-Kammergesetz [[Land]] — einsehbar unter [[Website der Kammer]]</p>")),
  "menus": {"MAIN": [{"page": "start", "label": "Start"}, {"page": "leistungen", "label": "Leistungen"}, {"page": "team", "label": "Team"},
                     {"page": "notdienst", "label": "Notdienst"}, {"page": "kontakt", "label": "Kontakt"}], "FOOTER": FOOTER}})

# ── 3. Handwerksbetrieb ───────────────────────────────────────────────────────────────────────────────────────
CRAFT_HOURS = hours("Bürozeiten", WEEK("07:30", "16:30", days=("mon", "tue", "wed", "thu")) + WEEK("07:30", "13:00", days=("fri",)),
    "<p>Termine vor Ort nach Vereinbarung.</p>")
save("handwerk", {
  "photo": "hero-werkbank.jpg",
  # shown in the preview before the template is applied (the real ones are asked for then)
  "example": {"Name": "Elektro Meyer", "Straße und Hausnummer": "Werkstraße 7", "PLZ": "80331", "Ort": "München", "Telefon": "089 456 789", "E-Mail": "info@beispiel.de"},
  "design": {"color": "orange", "scheme": "brand", "theme": "solide", "font": "barlow", "corners": "soft", "nav": "top"},
  "media": [
    {"key": "hero", "file": "hero-werkbank.jpg", "alt": "Werkbank aus Holz mit Zirkel und Werkzeug"},
    {"key": "pliers", "file": "zangen.jpg", "alt": "Viele Zangen liegen nebeneinander"},
    {"key": "drills", "file": "bohrer.jpg", "alt": "Steinbohrer in verschiedenen Größen"},
    {"key": "site", "file": "baustelle.jpg", "alt": "Baustelle mit Kränen im Abendlicht"}],
  "forms": [{"key": "offer", "name": "Angebotsanfrage", "consentPage": "datenschutz", "definition": {"fields": [
      field("name", "text", "Ihr Name", True, maxLength=200, autocomplete="name"),
      field("phone", "phone", "Telefon", True, autocomplete="tel"),
      field("email", "email", "E-Mail", True, autocomplete="email"),
      field("place", "text", "PLZ und Ort des Objekts", True, maxLength=200),
      field("service", "select", "Leistung", True, options=[("neubau", "Neubau oder Sanierung"), ("reparatur", "Reparatur oder Wartung"),
            ("beratung", "Beratung"), ("sonstiges", "Etwas anderes")]),
      field("message", "textarea", "Beschreibung des Vorhabens", True, maxLength=3000),
      field("when", "text", "Gewünschter Zeitraum", maxLength=200),
      field("callback", "checkbox", "Bitte rufen Sie mich zurück")],
    "successMessage": de("Danke für Ihre Anfrage! Wir melden uns innerhalb von zwei Werktagen.")}}],
  "home": "start",
  "pages": [
    {"key": "start", "slug": "start", "title": "Willkommen", "description": "[[Name]] in [[Ort]] — Ihr Meisterbetrieb.", "blocks": [
      b("hero", {"heading": de("[[Name]]"), "text": de("<p>Ihr Meisterbetrieb in [[Ort]] — zuverlässig, sauber, termingerecht.</p>"),
        "image": "$media:hero", "buttonLabel": de("Angebot anfragen"), "buttonLink": "/kontakt/", "buttonIcon": "file-text"}, {"imageStyle": "cover"}),
      b("cards", {"items": [
        {"icon": "award", "title": de("Meisterbetrieb"), "text": de("<p>Qualität aus Meisterhand.</p>")},
        {"icon": "users", "title": de("Eigene Fachkräfte"), "text": de("<p>Ein fester Ansprechpartner für Ihr Projekt.</p>")},
        {"icon": "school", "title": de("Ausbildungsbetrieb"), "text": de("<p>Wir bilden den Nachwuchs aus.</p>")},
        {"icon": "map-pin", "title": de("Aus der Region"), "text": de("<p>Für Sie in [[Ort]] und Umgebung.</p>")}]}, {"columns": 4}),
      b("cards", {"heading": de("Unsere Leistungen"), "items": [
        {"icon": "tools", "title": de("Neubau und Sanierung"), "text": de("<p>Von der Planung bis zur Fertigstellung.</p>"), "link": "/leistungen/", "linkLabel": de("Mehr erfahren")},
        {"icon": "hammer", "title": de("Reparatur und Wartung"), "text": de("<p>Schnell und zuverlässig, auch kurzfristig.</p>"), "link": "/leistungen/", "linkLabel": de("Mehr erfahren")},
        {"icon": "messages", "title": de("Beratung"), "text": de("<p>Ehrlich und verständlich — auch zu Förderungen.</p>"), "link": "/leistungen/", "linkLabel": de("Mehr erfahren")}]}),
      b("cards", {"heading": de("So läuft es ab"), "items": [
        {"icon": "phone", "title": de("1. Anfrage"), "text": de("<p>Sie melden sich per Formular oder Telefon.</p>")},
        {"icon": "map-pin", "title": de("2. Termin vor Ort"), "text": de("<p>Wir kommen kostenlos vorbei und sehen uns alles an.</p>")},
        {"icon": "file-text", "title": de("3. Angebot"), "text": de("<p>Sie erhalten ein schriftliches Festpreis-Angebot.</p>")},
        {"icon": "circle-check", "title": de("4. Ausführung"), "text": de("<p>Wir arbeiten sauber und übergeben besenrein.</p>")}]}, {"columns": 4, "background": "accent"}),
      b("call-to-action", {"heading": de("Sie planen ein Projekt?"), "text": de("<p>Wir beraten Sie gern — unverbindlich und kostenlos.</p>"),
        "buttonLabel": de("Jetzt anrufen"), "buttonLink": "tel:[[Telefon]]", "buttonIcon": "phone"}, {"background": "primary"}),
      contact()]},
    {"key": "leistungen", "slug": "leistungen", "title": "Leistungen", "blocks": [
      b("text", {"text": de("<p>Alles aus einer Hand — von der Beratung bis zur sauberen Übergabe. Hier ein Überblick über unsere Leistungen.</p>")}),
      b("text-image", {"heading": de("Neubau und Sanierung"), "text": de("<p>Wir planen mit Ihnen, stimmen uns mit den anderen Gewerken ab und halten Termine und Kosten im Blick.</p>"), "image": "$media:site"}),
      b("text-image", {"heading": de("Reparatur und Wartung"), "text": de("<p>Wenn etwas nicht funktioniert, sind wir schnell bei Ihnen — und sorgen mit regelmäßiger Wartung dafür, dass es so bleibt.</p>"), "image": "$media:pliers"}, {"imagePosition": "left"}),
      b("text-image", {"heading": de("Beratung"), "text": de("<p>Ehrlich und verständlich: Was ist sinnvoll, was kostet es, welche Förderungen gibt es? Wir nehmen uns Zeit für Ihre Fragen.</p>"), "image": "$media:drills"}),
      b("call-to-action", {"heading": de("Passt etwas für Sie?"), "text": de("<p>Fragen Sie unverbindlich an.</p>"), "buttonLabel": de("Angebot anfragen"), "buttonLink": "/kontakt/", "buttonIcon": "file-text"}, {"background": "primary"})]},
    {"key": "referenzen", "slug": "referenzen", "title": "Referenzen", "blocks": [
      b("text", {"text": de("<p>Ein Auszug aus unseren Projekten. [[Ersetzen Sie die Bilder durch Fotos Ihrer eigenen Arbeiten.]]</p>")}),
      b("gallery", {"images": [{"image": "$media:pliers", "caption": de("[[Ort — Leistung]]")}, {"image": "$media:drills", "caption": de("[[Ort — Leistung]]")},
                               {"image": "$media:site", "caption": de("[[Ort — Leistung]]")}]}),
      b("quote", {"text": de("[[Ein Satz einer zufriedenen Kundin oder eines Kunden — nur echt und mit Einverständnis.]]"), "author": de("[[Name, Ort]]"), "rating": 5})]},
    {"key": "ueber-uns", "slug": "ueber-uns", "title": "Über uns", "blocks": [
      b("text-image", {"heading": de("[[Name]]"), "text": de("<p>[[Familienbetrieb seit … · Inhaberin/Inhaber, Meistertitel · Zahl der Mitarbeitenden]]</p>"), "image": "$media:hero"}),
      b("team", {"heading": de("Ihre Ansprechpartner"), "members": [
        {"name": "[[Name]]", "role": de("[[Meisterin/Meister, Inhaber]]")}, {"name": "[[Name]]", "role": de("[[Büro und Termine]]")}]}),
      b("heading", {"text": de("Ausbildung und Jobs"), "level": 2}),
      b("text", {"text": de("<p>Wir bilden aus! [[Ausbildungsberuf]] — bewerben Sie sich gern per E-Mail an [[E-Mail]].</p>")})]},
    {"key": "kontakt", "slug": "kontakt", "title": "Kontakt", "blocks": [
      contact(), CRAFT_HOURS, b("form", {"heading": de("Angebot anfragen"), "form": "$form:offer"})]},
  ] + LEGAL(("Berufsrechtliche Angaben",
      "<p>Berufsbezeichnung: [[z. B. Elektrotechnikermeister]], verliehen in Deutschland<br>Eingetragen in die Handwerksrolle der [[Handwerkskammer]]<br>Berufsrechtliche Regelung: Handwerksordnung (HwO) — einsehbar unter www.gesetze-im-internet.de/hwo<br>[[Berufshaftpflichtversicherung: Versicherer, Anschrift, Geltungsbereich — falls vorhanden]]</p>")),
  "menus": {"MAIN": [{"page": "start", "label": "Start"}, {"page": "leistungen", "label": "Leistungen"}, {"page": "referenzen", "label": "Referenzen"},
                     {"page": "ueber-uns", "label": "Über uns"}, {"page": "kontakt", "label": "Kontakt"}], "FOOTER": FOOTER}})

# ── 4. Verein ─────────────────────────────────────────────────────────────────────────────────────────────────
CLUB_HOURS = hours("Geschäftsstelle", WEEK("17:00", "19:00", days=("tue", "thu")), "<p>Außerhalb dieser Zeiten erreichen Sie uns per E-Mail.</p>")
save("verein", {
  "photo": "hero-tor.jpg",
  # shown in the preview before the template is applied (the real ones are asked for then)
  "example": {"Name": "SV Grün-Weiß 1920 e. V.", "Straße und Hausnummer": "Am Sportplatz 1", "PLZ": "20095", "Ort": "Hamburg", "Telefon": "040 321 654", "E-Mail": "verein@beispiel.de"},
  "design": {"color": "green", "scheme": "vivid", "theme": "klar", "font": "inter", "corners": "rounded", "nav": "top"},
  "media": [
    {"key": "hero", "file": "hero-tor.jpg", "alt": "Fußballtor auf einem Sportplatz im Sonnenaufgang"},
    {"key": "keeper", "file": "torwart.jpg", "alt": "Torwart unscharf hinter dem Netz eines Fußballtors"},
    {"key": "track", "file": "laufbahn.jpg", "alt": "Laufbahn eines Sportplatzes im Morgennebel"},
    {"key": "concert", "file": "konzert.jpg", "alt": "Musiker mit Gitarre auf einer beleuchteten Bühne"}],
  "forms": [
    {"key": "join", "name": "Mitgliedsantrag", "consentPage": "datenschutz", "definition": {"fields": [
      field("intro", "note", "<p>Mit diesem Formular schicken Sie Ihren Antrag vorab. <strong>Das SEPA-Lastschriftmandat</strong> bringen Sie bitte unterschrieben mit oder schicken es uns — wir melden uns dazu.</p>"),
      field("firstname", "text", "Vorname", True, maxLength=100, autocomplete="given-name"),
      field("lastname", "text", "Nachname", True, maxLength=100, autocomplete="family-name"),
      field("birthday", "date", "Geburtsdatum", True, autocomplete="bday"),
      field("street", "text", "Straße und Hausnummer", True, maxLength=200, autocomplete="street-address"),
      field("city", "text", "PLZ und Ort", True, maxLength=200),
      field("email", "email", "E-Mail", True, autocomplete="email"),
      field("phone", "phone", "Telefon", autocomplete="tel"),
      field("offer", "select", "Abteilung / Angebot", True, options=[("sport", "Sport"), ("kultur", "Kultur"), ("foerdernd", "Fördernde Mitgliedschaft")]),
      field("kind", "select", "Mitgliedsart", True, options=[("kind", "Kind / Jugendliche"), ("erwachsen", "Erwachsene"), ("familie", "Familie")]),
      field("guardian", "text", "Bei Minderjährigen: Name der erziehungsberechtigten Person", maxLength=200),
      field("photos", "checkbox", "Fotos von mir dürfen auf der Website erscheinen"),
      field("statute", "checkbox", "Ich habe die Satzung gelesen", True)],
     "successMessage": de("Danke! Wir melden uns mit allem Weiteren zur Mitgliedschaft.")}},
    {"key": "contact", "name": "Kontakt", "consentPage": "datenschutz", "definition": {"fields": [
      field("name", "text", "Ihr Name", True, maxLength=200, autocomplete="name"),
      field("email", "email", "E-Mail", True, autocomplete="email"),
      field("message", "textarea", "Nachricht", True, maxLength=3000)],
     "successMessage": de("Danke für Ihre Nachricht! Wir melden uns bald.")}}],
  "home": "start",
  "pages": [
    {"key": "start", "slug": "start", "title": "Willkommen", "description": "[[Name]] in [[Ort]] — Angebote, Termine und Mitgliedschaft.", "blocks": [
      b("hero", {"heading": de("[[Name]]"), "text": de("<p>Gemeinschaft, Sport und Freude in [[Ort]] — bei uns ist jede und jeder willkommen.</p>"),
        "image": "$media:hero", "buttonLabel": de("Mitglied werden"), "buttonLink": "/mitglied-werden/", "buttonIcon": "users"}, {"imageStyle": "cover"}),
      b("cards", {"heading": de("Unsere Angebote"), "items": [
        {"icon": "ball-football", "title": de("Sport"), "text": de("<p>Training für Kinder, Jugendliche und Erwachsene.</p>"), "link": "/angebote/", "linkLabel": de("Zu den Angeboten")},
        {"icon": "music", "title": de("Kultur"), "text": de("<p>Konzerte, Feste und gemeinsame Abende.</p>"), "link": "/angebote/", "linkLabel": de("Zu den Angeboten")},
        {"icon": "heart-handshake", "title": de("Ehrenamt"), "text": de("<p>Mitmachen, mitgestalten, mithelfen.</p>"), "link": "/kontakt/", "linkLabel": de("Ansprechen")}]}),
      b("text-image", {"heading": de("Über uns"), "text": de("<p>Wir sind ein Verein von Menschen aus [[Ort]], die gemeinsam etwas bewegen. Komm vorbei und lerne uns kennen!</p>"), "image": "$media:keeper"}),
      b("call-to-action", {"heading": de("Mach mit!"), "text": de("<p>Ein Probetraining ist kostenlos — melde dich einfach bei uns.</p>"),
        "buttonLabel": de("Kontakt aufnehmen"), "buttonLink": "/kontakt/", "buttonIcon": "mail"}, {"background": "primary"}),
      contact("Geschäftsstelle")]},
    {"key": "angebote", "slug": "angebote", "title": "Angebote", "blocks": [
      b("text", {"text": de("<p>Hier finden Sie unsere Angebote mit Trainingszeiten und Ansprechpersonen.</p>")}),
      b("text-image", {"heading": de("Sport"), "text": de("<p>Training für Kinder, Jugendliche und Erwachsene — in der Gruppe macht Bewegung mehr Spaß. Ein Probetraining ist kostenlos.</p><p>Trainingszeiten und Ansprechpersonen erfahren Sie in der Geschäftsstelle.</p>"), "image": "$media:track"}),
      b("text-image", {"heading": de("Kultur und Geselligkeit"), "text": de("<p>Konzerte, Feste und gemeinsame Abende — für Mitglieder und alle, die neugierig sind.</p><p>Die nächsten Termine finden Sie unter Aktuelles oder erfahren Sie in der Geschäftsstelle.</p>"), "image": "$media:concert"}, {"imagePosition": "left"})]},
    {"key": "ueber-uns", "slug": "ueber-uns", "title": "Über uns", "blocks": [
      b("text", {"text": de("<p>[[Geschichte und Zweck des Vereins: gegründet …, Zahl der Mitglieder, wofür Sie sich einsetzen.]]</p>")}),
      b("team", {"heading": de("Vorstand"), "members": [
        {"name": "[[Name]]", "role": de("1. Vorsitzende/r")}, {"name": "[[Name]]", "role": de("2. Vorsitzende/r")},
        {"name": "[[Name]]", "role": de("Kasse")}, {"name": "[[Name]]", "role": de("Schriftführung")}]}, {"columns": 4}),
      b("gallery", {"heading": de("Eindrücke"), "images": [{"image": "$media:hero"}, {"image": "$media:track"}, {"image": "$media:concert"}]})]},
    {"key": "mitglied-werden", "slug": "mitglied-werden", "title": "Mitglied werden", "blocks": [
      b("text", {"text": de("<p>Werden Sie Teil unserer Gemeinschaft! Als Mitglied nehmen Sie an allen Angeboten teil und unterstützen den Verein.</p>")}),
      b("heading", {"text": de("Beiträge"), "level": 2}),
      b("text", {"text": de("<p>Es gibt günstige Beiträge für Kinder und Jugendliche, Erwachsene und Familien. Die aktuellen Beträge nennt Ihnen die Geschäftsstelle gern; der Beitrag wird jährlich per Lastschrift eingezogen.</p>")}),
      b("form", {"heading": de("Mitgliedsantrag"), "form": "$form:join"}),
      b("faq", {"heading": de("Häufige Fragen"), "items": [
        {"question": de("Kann ich erst einmal schnuppern?"), "answer": de("<p>Ja, ein Probetraining ist kostenlos.</p>")},
        {"question": de("Wie kündige ich?"), "answer": de("<p>Schriftlich an die Geschäftsstelle — die Frist steht in unserer Satzung.</p>")},
        {"question": de("Kann ich den Verein auch ohne Mitgliedschaft unterstützen?"), "answer": de("<p>Ja — über eine Spende oder als Helferin oder Helfer bei Festen. Sprechen Sie uns gern an.</p>")}]})]},
    {"key": "kontakt", "slug": "kontakt", "title": "Kontakt", "blocks": [
      contact("Geschäftsstelle"), CLUB_HOURS, b("form", {"heading": de("Schreiben Sie uns"), "form": "$form:contact"})]},
  ] + LEGAL(("Vereinsangaben",
      "<p>Vertretungsberechtigter Vorstand nach § 26 BGB: [[Namen]]<br>Registergericht: [[Amtsgericht …]]<br>Registernummer: [[VR …]]</p>")),
  "menus": {"MAIN": [{"page": "start", "label": "Start"}, {"page": "angebote", "label": "Angebote"}, {"page": "ueber-uns", "label": "Über uns"},
                     {"page": "mitglied-werden", "label": "Mitglied werden"}, {"page": "kontakt", "label": "Kontakt"}], "FOOTER": FOOTER}})

# ── 5. Café / Laden ───────────────────────────────────────────────────────────────────────────────────────────
CAFE_HOURS = hours("Öffnungszeiten", WEEK("08:00", "18:00", days=("tue", "wed", "thu", "fri")) + WEEK("09:00", "18:00", days=("sat", "sun")),
    "<p>Montag Ruhetag. Frühstück servieren wir bis 12 Uhr.</p>")
save("cafe", {
  "photo": "hero-kuchen.jpg",
  # shown in the preview before the template is applied (the real ones are asked for then)
  "example": {"Name": "Café Lindenblüte", "Straße und Hausnummer": "Marktplatz 5", "PLZ": "04109", "Ort": "Leipzig", "Telefon": "0341 112 233", "E-Mail": "hallo@beispiel.de"},
  "design": {"color": "brown", "scheme": "brand", "theme": "sanft", "font": "elegant", "corners": "rounded", "nav": "centered"},
  "media": [
    {"key": "hero", "file": "hero-kuchen.jpg", "alt": "Tasse Milchkaffee neben einem Stück Schokoladenkuchen"},
    {"key": "raspberry", "file": "himbeerkuchen.jpg", "alt": "Ein Stück Himbeerkuchen auf einem Teller"},
    {"key": "cookies", "file": "kekse.jpg", "alt": "Gestapelte Schokoladenkekse"},
    {"key": "coffee", "file": "kaffee.jpg", "alt": "Ein Becher Kaffee auf einem Holztisch"}],
  "forms": [{"key": "order", "name": "Reservierung und Bestellung", "consentPage": "datenschutz", "definition": {"fields": [
      field("kind", "select", "Was möchten Sie?", True, options=[("tisch", "Einen Tisch reservieren"), ("torte", "Eine Torte bestellen")]),
      field("name", "text", "Ihr Name", True, maxLength=200, autocomplete="name"),
      field("phone", "phone", "Telefon", True, autocomplete="tel"),
      field("email", "email", "E-Mail", autocomplete="email"),
      field("date", "date", "Datum", True),
      field("time", "text", "Uhrzeit", maxLength=20),
      field("persons", "number", "Personen bzw. Stücke", True),
      field("message", "textarea", "Wünsche (Sorte, Beschriftung, Kinderstuhl …)", maxLength=2000),
      field("note", "note", "<p>Ihre Reservierung bzw. Bestellung gilt erst, wenn wir sie bestätigt haben.</p>")],
    "successMessage": de("Danke! Wir bestätigen Ihnen die Reservierung bzw. Bestellung so schnell wie möglich.")}}],
  "home": "start",
  "pages": [
    {"key": "start", "slug": "start", "title": "Willkommen", "description": "[[Name]] in [[Ort]] — hausgemachter Kuchen, Frühstück und guter Kaffee.", "blocks": [
      b("hero", {"heading": de("[[Name]]"), "text": de("<p>Frisch gebacken, mit Liebe gemacht — hausgemachte Kuchen, Frühstück und guter Kaffee in [[Ort]].</p>"),
        "image": "$media:hero", "buttonLabel": de("Tisch reservieren"), "buttonLink": "/kontakt/", "buttonIcon": "calendar"}, {"imageStyle": "cover"}),
      CAFE_HOURS,
      b("cards", {"items": [
        {"icon": "egg", "title": de("Frühstück"), "text": de("<p>Mit frischen Brötchen und Zutaten aus der Region.</p>")},
        {"icon": "cake", "title": de("Kuchen und Torten"), "text": de("<p>Jeden Tag frisch aus unserer Backstube.</p>")},
        {"icon": "coffee", "title": de("Kaffee"), "text": de("<p>Aus einer kleinen Rösterei — auch zum Mitnehmen.</p>")}]}),
      b("text-image", {"heading": de("Bei uns wird selbst gebacken"), "text": de("<p>Unsere Kuchen backen wir jeden Morgen frisch — nach Familienrezepten und mit Zutaten aus der Region.</p>"), "image": "$media:raspberry"}),
      b("gallery", {"images": [{"image": "$media:cookies"}, {"image": "$media:coffee"}, {"image": "$media:raspberry"}]}),
      contact()]},
    {"key": "speisekarte", "slug": "speisekarte", "title": "Speisekarte", "blocks": [
      b("text", {"text": de("<p>Alle Preise in Euro inkl. gesetzlicher Mehrwertsteuer.</p>")}),
      b("heading", {"text": de("Frühstück"), "level": 2}),
      b("text", {"text": de("<p><strong>[[Name des Frühstücks]]</strong> — [[Beschreibung]] · [[Preis]] €</p><p><strong>[[Name des Frühstücks]]</strong> — [[Beschreibung]] · [[Preis]] €</p>")}),
      b("heading", {"text": de("Kuchen und Torten"), "level": 2}),
      b("text", {"text": de("<p><strong>[[Kuchen]]</strong> · [[Preis]] €</p><p><strong>[[Torte]]</strong> · [[Preis]] €</p>")}),
      b("heading", {"text": de("Getränke"), "level": 2}),
      b("text", {"text": de("<p><strong>Kaffee</strong> · [[Preis]] €<br><strong>Cappuccino</strong> · [[Preis]] €<br><strong>Tee</strong> · [[Preis]] €</p>")}),
      b("heading", {"text": de("Allergene"), "level": 2}),
      b("text", {"text": de("<p>Informationen zu Allergenen und Zusatzstoffen erhalten Sie bei unserem Personal. Eine schriftliche Übersicht liegt im Café aus.</p>")})]},
    {"key": "ueber-uns", "slug": "ueber-uns", "title": "Über uns", "blocks": [
      b("text-image", {"heading": de("Unsere Geschichte"), "text": de("<p>[[Seit wann gibt es Ihr Café, wer steht dahinter, was ist Ihnen wichtig?]]</p>"), "image": "$media:coffee"}),
      b("gallery", {"heading": de("Eindrücke"), "images": [{"image": "$media:hero"}, {"image": "$media:raspberry"}, {"image": "$media:cookies"}]})]},
    {"key": "kontakt", "slug": "kontakt", "title": "Kontakt & Anfahrt", "blocks": [
      contact(), CAFE_HOURS,
      b("form", {"heading": de("Tisch reservieren oder Torte bestellen"), "form": "$form:order"})]},
  ] + LEGAL(("Weitere Angaben", "<p>[[Handelsregister und Registernummer — falls eingetragen; sonst diesen Abschnitt löschen.]]</p>")),
  "menus": {"MAIN": [{"page": "start", "label": "Start"}, {"page": "speisekarte", "label": "Speisekarte"}, {"page": "ueber-uns", "label": "Über uns"},
                     {"page": "kontakt", "label": "Kontakt & Anfahrt"}], "FOOTER": FOOTER}})
