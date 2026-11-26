#!/usr/bin/env python3
"""Fills a running CaYu CMS with demo content (a small family practice) — only through the admin API. Every component is
used once at least; photos and video come from scripts/demo-media (CC0, see its README).

Usage: python3 scripts/demo.py [base url, default http://localhost:8480]
Runs again safely: existing demo pages are reused.
"""
import json
import mimetypes
import os
import uuid
import sys
import time
import urllib.error
import urllib.request

BASE = (sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8480").rstrip("/")


def admin_token():
    """Admin token for scripts: environment, or docker/secrets/core.properties (written by scripts/docker.sh; before: docker/.env)."""
    token = os.environ.get("CAYU_ADMIN_TOKEN")
    docker = os.path.join(os.path.dirname(__file__), "..", "docker")
    for name in (os.path.join(docker, "secrets", "core.properties"), os.path.join(docker, ".env")):
        if token or not os.path.exists(name):
            continue
        for line in open(name):
            if line.startswith("CAYU_ADMIN_TOKEN="):
                token = line.split("=", 1)[1].strip().strip("'")
    if not token:
        raise SystemExit("no admin token: scripts/docker.sh admin-token on (or set CAYU_ADMIN_TOKEN)")
    return token


TOKEN = admin_token()


def call(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(BASE + path, data=data, method=method,
                                     headers={"Content-Type": "application/json", "Authorization": f"Bearer {TOKEN}"})
    try:
        with urllib.request.urlopen(request) as response:
            text = response.read().decode()
            return json.loads(text) if text else None
    except urllib.error.HTTPError as error:
        raise SystemExit(f"{method} {path} → {error.code}: {error.read().decode()}")


def wait_for_core():
    for _ in range(60):
        try:
            call("GET", "/api/admin/settings/site")
            return
        except (SystemExit, urllib.error.URLError):
            time.sleep(2)
    raise SystemExit("core is not reachable at " + BASE)


def t(de, en=None, easy=None):
    """Translatable text."""
    value = {"de": de}
    if en:
        value["en"] = en
    if easy:
        value["de-x-easy"] = easy
    return value


def page(slug, translations, blocks, kind="PAGE", post_date=None):
    existing = [p for p in call("GET", f"/api/admin/pages?type={kind}") if p["translations"].get("de", {}).get("slug") == slug]
    if not existing:
        existing = [call("POST", "/api/admin/pages", {"type": kind, "translations": translations, "content": {"blocks": []}})]
    current = call("GET", f"/api/admin/pages/{existing[0]['id']}")
    saved = call("PUT", f"/api/admin/pages/{current['id']}", {"translations": translations, "content": {"blocks": blocks},
                                                              "postDate": post_date, "version": current["version"]})
    call("POST", f"/api/admin/pages/{saved['id']}/publish")
    return saved["id"]


def link_to(slug, title):
    """A link to a page of the demo: "page:<id>" — the website puts in the page's address in each language, and it
    follows a new address. A page not there yet is created empty first; page() fills it later."""
    existing = [p for p in call("GET", "/api/admin/pages?type=PAGE") if p["translations"].get("de", {}).get("slug") == slug]
    if not existing:
        existing = [call("POST", "/api/admin/pages", {"type": "PAGE", "translations": {"de": {"slug": slug, "title": title}},
                                                      "content": {"blocks": []}})]
    return "page:" + existing[0]["id"]


MEDIA_DIR = os.path.join(os.path.dirname(__file__), "demo-media")
MAP_ADDRESS = "Pariser Platz, 10117 Berlin"


def upload(file_name, alt=None):
    """A file of scripts/demo-media in the media library (once — run again, it is found by its name); its id."""
    stem, extension = os.path.splitext(file_name)
    # the server keeps one dot only: "rundgang.de.vtt" becomes "rundgang-de.vtt"
    names = {file_name, stem.replace(".", "-") + extension}
    existing = [m for m in call("GET", "/api/admin/media") if m["fileName"] in names]
    if existing:
        return existing[0]["id"]
    boundary = uuid.uuid4().hex
    with open(os.path.join(MEDIA_DIR, file_name), "rb") as f:
        content = f.read()
    kind = "text/vtt" if file_name.endswith(".vtt") else mimetypes.guess_type(file_name)[0]
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{file_name}\"\r\n"
            f"Content-Type: {kind}\r\n\r\n").encode() + content + f"\r\n--{boundary}--\r\n".encode()
    request = urllib.request.Request(BASE + "/api/admin/media", data=body, method="POST", headers={
        "Content-Type": f"multipart/form-data; boundary={boundary}", "Authorization": f"Bearer {TOKEN}"})
    try:
        with urllib.request.urlopen(request) as response:
            media = json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        raise SystemExit(f"upload {file_name} → {error.code}: {error.read().decode()}")
    if alt:
        call("PUT", f"/api/admin/media/{media['id']}", {"fileName": media["fileName"], "altTexts": alt})
    return media["id"]


def demo_map(address):
    """A map picture of the address, fetched once from OpenStreetMap (as for a real website) — run again, the map of the
    contact page is used; None without network."""
    contact = [p for p in call("GET", "/api/admin/pages?type=PAGE") if p["translations"].get("de", {}).get("slug") == "kontakt"]
    if contact:
        blocks = call("GET", f"/api/admin/pages/{contact[0]['id']}")["content"]["blocks"]
        known = [b["data"] for b in blocks if b["type"] == "map" and b.get("data", {}).get("map")]
        if known:
            return {key: known[0][key] for key in ("map", "lat", "lon", "mapAddress")}
    try:
        made = call("POST", "/api/admin/maps", {"address": address, "language": "de"})
    except SystemExit as error:
        print(f"Landkarte übersprungen ({error})")
        return None
    return {"map": made["mediaId"], "lat": made["lat"], "lon": made["lon"], "mapAddress": address}


def post(slug, translations, post_date, text):
    return page(slug, translations, [{"type": "text", "id": "text", "data": {"text": text}}], "POST", post_date)


HOURS = {"type": "opening-hours", "id": "hours", "data": {
    "heading": t("Sprechzeiten", "Opening hours", "Wann wir offen sind"),
    "days": [
        {"day": "mon", "from": "08:00", "to": "12:00", "from2": "15:00", "to2": "18:00"},
        {"day": "tue", "from": "08:00", "to": "12:00", "from2": "15:00", "to2": "18:00"},
        {"day": "wed", "from": "08:00", "to": "12:00"},
        {"day": "thu", "from": "08:00", "to": "12:00", "from2": "15:00", "to2": "18:00"},
        {"day": "fri", "from": "08:00", "to": "12:00"},
    ],
    "note": t("Termine nach Vereinbarung. In Notfällen außerhalb der Sprechzeiten: 116 117.",
              "Appointments by arrangement. Emergencies outside opening hours: 116 117.",
              "Bitte machen Sie einen Termin.\nIm Notfall rufen Sie an: 116 117."),
}}

# the main address of the website — every contact box without one of its own shows it, and so does the footer
ADDRESS = {"name": "Hausarztpraxis Dr. Muster", "street": "Lindenstraße 12", "postalCode": "12345", "city": "Musterstadt",
           "phone": "+49 1234 56789", "email": "praxis@example.org"}
CONTACT = {"type": "contact-box", "id": "contact", "data": {
    "heading": t("So erreichen Sie uns", "How to reach us", "So finden Sie uns"),
}}


def main():
    wait_for_core()
    call("PUT", "/api/admin/settings/site", {
        "name": "Hausarztpraxis Dr. Muster", "defaultLanguage": "de",
        "languages": ["de", "en"], "easyLanguages": ["de"]})
    if not call("GET", "/api/admin/addresses"):
        call("POST", "/api/admin/addresses", ADDRESS)

    media = {
        "hero": upload("hero-sprechstunde.jpg", t("Ein Arzt bespricht mit einer Patientin am Schreibtisch die Behandlung",
                                                  "A doctor discusses the treatment with a patient at his desk")),
        "care": upload("zuwendung.jpg", t("Ein Pfleger hält einer älteren Patientin lächelnd die Hand",
                                          "A nurse smiles and holds an elderly patient's hand")),
        "advice": upload("beratung.jpg", t("Eine Ärztin bespricht mit einem Patienten und seiner Mutter die Werte",
                                           "A doctor goes through the results with a patient and his mother")),
        "stethoscope": upload("stethoskop.jpg", t("Ein blaues Stethoskop auf einem hellen Tisch",
                                                  "A blue stethoscope on a light desk")),
        "doctor": upload("team-arzt.jpg", t("Porträt von Dr. med. Ben Beispiel im weißen Kittel",
                                            "Portrait of Dr. Ben Beispiel in a white coat")),
        "assistant": upload("team-kollegin.jpg", t("Porträt von Clara Klein mit einem Tablet",
                                                   "Portrait of Clara Klein with a tablet")),
        "tablet": upload("stethoskop-tablet.jpg", t("Stethoskop und Tablet auf dem Schreibtisch",
                                                    "Stethoscope and tablet on the desk")),
        "talk": upload("gespraech.jpg", t("Gespräch zwischen Ärztin und Patient im Sprechzimmer",
                                          "Conversation between doctor and patient in the consulting room")),
        "video": upload("rundgang.webm"),
        "captionsDe": upload("rundgang.de.vtt"),
        "captionsEn": upload("rundgang.en.vtt"),
    }

    post("grippeimpfung", {
        "de": {"slug": "grippeimpfung", "title": "Grippeimpfung ab sofort",
               "description": "Der Impfstoff für diese Saison ist da — ohne Termin in der offenen Sprechstunde."},
        "en": {"slug": "flu-vaccination", "title": "Flu vaccination now available",
               "description": "This season's vaccine has arrived — no appointment needed in the open consultation hour."},
    }, "2026-10-20", t("<p>Der Impfstoff ist da. Kommen Sie gern ohne Termin in die offene Sprechstunde.</p>",
                       "<p>The vaccine has arrived. Feel free to come to the open consultation hour without an appointment.</p>"))
    post("neue-kollegin", {
        "de": {"slug": "neue-kollegin", "title": "Verstärkung im Team",
               "description": "Dr. Ben Beispiel ergänzt unsere Praxis als Facharzt für Innere Medizin."},
        "en": {"slug": "new-colleague", "title": "A new member of the team",
               "description": "Dr. Ben Beispiel joins our practice as a specialist in internal medicine."},
    }, "2026-09-01", t("<p>Wir freuen uns über Verstärkung.</p>", "<p>We are happy to welcome a new colleague.</p>"))
    post("sommerpause", {
        "de": {"slug": "sommerpause", "title": "Praxisurlaub im August",
               "description": "Vom 4. bis 15. August vertritt uns die Praxis Dr. Nachbar."},
        "en": {"slug": "summer-break", "title": "Practice holiday in August",
               "description": "From 4 to 15 August the practice of Dr. Nachbar stands in for us."},
    }, "2026-07-10", t("<p>In dringenden Fällen wenden Sie sich bitte an die Praxis Dr. Nachbar.</p>",
                       "<p>In urgent cases please contact the practice of Dr. Nachbar.</p>"))

    home = page("start", {
        "de": {"slug": "start", "title": "Willkommen", "description": "Ihre Hausarztpraxis in Musterstadt."},
        "en": {"slug": "home", "title": "Welcome", "description": "Your family practice in Musterstadt."},
        "de-x-easy": {"title": "Willkommen"},
    }, [
        {"type": "hero", "id": "hero", "data": {
            "heading": t("Ihre Hausarztpraxis in Musterstadt", "Your family practice in Musterstadt",
                         "Wir sind Ihre Ärzte in Musterstadt"),
            "text": t("Persönlich, nah und mit Zeit für Sie — seit über 20 Jahren.",
                      "Personal, close by and with time for you — for more than 20 years.",
                      "Wir helfen Ihnen, wenn Sie krank sind.\nWir nehmen uns Zeit für Sie."),
            "buttonLabel": t("Termin vereinbaren", "Make an appointment", "Termin machen"), "buttonIcon": "calendar",
            "buttonLink": "tel:+49123456789", "image": media["hero"], "decorative": True},
         "options": {"imageStyle": "cover"}},
        {"type": "cards", "id": "services", "data": {
            "heading": t("Unsere Leistungen", "Our services", "Das machen wir"),
            "items": [
                {"icon": "clipboard-heart", "title": t("Vorsorge", "Check-ups", "Untersuchung"),
                 "text": t("Check-up ab 35, Krebsvorsorge und Hautkrebs-Screening.",
                           "Check-up from 35, cancer screening and skin cancer screening.",
                           "Wir schauen, ob Sie gesund sind."),
                 "link": link_to("leistungen", "Leistungen"), "linkLabel": t("Mehr zur Vorsorge", "More about check-ups", "Mehr lesen")},
                {"icon": "first-aid-kit", "title": t("Impfungen", "Vaccinations", "Impfen"),
                 "text": t("Alle Standardimpfungen sowie Reiseimpfungen.",
                           "All standard and travel vaccinations.",
                           "Eine Impfung schützt Sie vor Krankheiten.")},
                {"icon": "home", "title": t("Hausbesuche", "Home visits", "Wir kommen zu Ihnen"),
                 "text": t("Für Patientinnen und Patienten, die nicht in die Praxis kommen können.",
                           "For patients who cannot come to the practice.",
                           "Sie können nicht kommen?\nDann kommen wir zu Ihnen nach Hause.")},
            ]}},
        {"type": "latest-posts", "id": "news", "data": {"heading": t("Aktuelles", "News", "Neuigkeiten")}},
        HOURS,
        CONTACT,
        {"type": "call-to-action", "id": "cta", "data": {
            "heading": t("Fragen? Rufen Sie uns an.", "Questions? Give us a call.", "Haben Sie Fragen?"),
            "text": t("Unser Team hilft Ihnen gern weiter.", "Our team is happy to help.", "Rufen Sie uns an.\nWir helfen Ihnen gern."),
            "buttonLabel": t("+49 1234 56789"), "buttonIcon": "phone",
            "buttonLink": "tel:+49123456789"},
         "options": {"background": "primary"}},
    ])

    services = page("leistungen", {
        "de": {"slug": "leistungen", "title": "Leistungen"},
        "en": {"slug": "services", "title": "Services"},
    }, [
        {"type": "text", "id": "intro", "data": {"text": t(
            "<p>Als Hausarztpraxis sind wir Ihre <strong>erste Anlaufstelle</strong> bei allen gesundheitlichen Fragen.</p>",
            "<p>As a family practice we are your <strong>first point of contact</strong> for all health questions.</p>")}},
        {"type": "heading", "id": "h-prevention", "data": {"text": t("Vorsorge", "Check-ups")}},
        {"type": "text", "id": "prevention", "data": {"text": t(
            "<ul><li>Check-up ab 35</li><li>Krebsvorsorge</li><li>Hautkrebs-Screening</li></ul>",
            "<ul><li>Check-up from 35</li><li>Cancer screening</li><li>Skin cancer screening</li></ul>")}},
        {"type": "button", "id": "to-contact", "data": {"label": t("Termin vereinbaren", "Make an appointment"),
                                                         "link": link_to("kontakt", "Kontakt")}},
        {"type": "divider", "id": "line"},
        {"type": "faq", "id": "faq", "data": {
            "heading": t("Häufige Fragen", "Frequently asked questions"),
            "items": [
                {"question": t("Brauche ich einen Termin?", "Do I need an appointment?"),
                 "answer": t("Ja, bitte vereinbaren Sie vorher telefonisch einen Termin. In dringenden Fällen kommen Sie gern "
                             "in die offene Sprechstunde.",
                             "Yes, please make an appointment by phone. In urgent cases you are welcome to come to the open "
                             "consultation hour.")},
                {"question": t("Was muss ich mitbringen?", "What do I need to bring?"),
                 "answer": t("Ihre Versichertenkarte und, wenn vorhanden, Ihren Impfpass und Medikamentenplan.",
                             "Your health insurance card and, if you have them, your vaccination record and medication plan.")},
                {"question": t("Gibt es Parkplätze?", "Is there parking?"),
                 "answer": t("Ja, direkt vor dem Haus und im Parkhaus gegenüber.", "Yes, right in front of the building and in "
                             "the car park opposite.")},
            ]}},
        {"type": "quote", "id": "review", "data": {
            "text": t("Hier nimmt man sich wirklich Zeit für mich. Sehr freundliches Team!",
                      "They really take time for me here. A very friendly team!"),
            "author": t("Maria K., Patientin", "Maria K., patient"),
            "rating": 5},
         "options": {"background": "accent"}},
    ])

    team = page("team", {
        "de": {"slug": "team", "title": "Team"},
        "en": {"slug": "team", "title": "Team"},
    }, [
        {"type": "team", "id": "team", "data": {
            "heading": t("Unser Praxisteam", "Our practice team"),
            "members": [
                {"name": "Dr. med. Anna Muster", "role": t("Fachärztin für Allgemeinmedizin", "Specialist in general medicine"),
                 "text": t("Seit 2004 Hausärztin in Musterstadt.", "Family doctor in Musterstadt since 2004.")},
                {"name": "Dr. med. Ben Beispiel", "role": t("Facharzt für Innere Medizin", "Specialist in internal medicine"),
                 "image": media["doctor"]},
                {"name": "Clara Klein", "role": t("Medizinische Fachangestellte", "Medical assistant"),
                 "text": t("Ihre erste Ansprechpartnerin am Empfang.", "Your first contact at the reception."),
                 "image": media["assistant"]},
            ]}},
    ])

    about = page("ueber-uns", {
        "de": {"slug": "ueber-uns", "title": "Über uns"},
        "en": {"slug": "about-us", "title": "About us"},
    }, [
        {"type": "text-image", "id": "welcome", "data": {
            "heading": t("Persönlich und mit Zeit", "Personal and with time"),
            "text": t("<p>Seit über 20 Jahren sind wir Ihre Hausarztpraxis in Musterstadt. Wir kennen viele Familien über "
                      "Generationen und nehmen uns Zeit für jedes Gespräch.</p>",
                      "<p>For more than 20 years we have been your family practice in Musterstadt. We know many families "
                      "over generations and take time for every conversation.</p>"),
            "image": media["care"]}, "options": {"imagePosition": "right"}},
        {"type": "text-image", "id": "advice", "data": {
            "heading": t("Gemeinsam entscheiden", "Deciding together"),
            "text": t("<p>Wir erklären Befunde verständlich und entscheiden mit Ihnen, wie es weitergeht — auch mit "
                      "Ihren Angehörigen, wenn Sie möchten.</p>",
                      "<p>We explain results clearly and decide with you how to go on — with your family too, if you "
                      "like.</p>"),
            "image": media["advice"]}, "options": {"imagePosition": "left", "background": "accent"}},
        {"type": "image", "id": "equipment", "data": {"image": media["stethoscope"],
            "caption": t("Ultraschall, EKG und Labor gibt es bei uns direkt in der Praxis.",
                         "Ultrasound, ECG and laboratory are right here in the practice.")}},
        {"type": "gallery", "id": "impressions", "data": {
            "heading": t("Einblicke", "Impressions"),
            "images": [{"image": media["tablet"], "caption": t("Am Schreibtisch", "At the desk")},
                       {"image": media["talk"], "caption": t("Im Gespräch", "In conversation")},
                       {"image": media["advice"], "caption": t("Beratung", "Advice")}]}},
        {"type": "video", "id": "tour", "data": {
            "video": media["video"], "poster": media["advice"],
            "captions": {"de": media["captionsDe"], "en": media["captionsEn"]},
            "title": t("Ein kurzer Blick in unsere Praxis", "A short look into our practice"),
            "transcript": t("Ein Video ohne Ton: Beratung im Sprechzimmer, Stethoskop und Tablet auf dem Schreibtisch, "
                            "ein Gespräch zwischen Ärztin und Patient.",
                            "A video without sound: advice in the consulting room, stethoscope and tablet on the desk, "
                            "a conversation between doctor and patient.")}},
    ])

    privacy = page("datenschutz", {"de": {"slug": "datenschutz", "title": "Datenschutz"}}, [
        {"type": "text", "id": "privacy", "data": {"text": t(
            "<p>Diese Website setzt keine Cookies und lädt nichts von fremden Servern.</p>"
            "<p>Nachrichten aus dem Kontaktformular gehen nur per E-Mail an uns und werden nicht gespeichert.</p>"
            "<p>Demo-Inhalt — keine echte Datenschutzerklärung.</p>")}},
    ])

    existing_forms = [f for f in call("GET", "/api/admin/forms") if f["name"] == "Kontakt"]
    form_body = {"name": "Kontakt", "recipientEmail": "praxis@example.org", "definition": {
        "consentPageId": privacy,
        "fields": [
            {"id": "name", "type": "text", "label": t("Ihr Name", "Your name"), "required": True, "maxLength": 200, "autocomplete": "name"},
            {"id": "email", "type": "email", "label": t("E-Mail", "Email"), "required": True, "autocomplete": "email"},
            {"id": "phone", "type": "phone", "label": t("Telefon (für Rückruf)", "Phone (for a call back)"), "autocomplete": "tel"},
            {"id": "subject", "type": "select", "label": t("Anliegen", "Subject"), "required": True, "options": [
                {"value": "termin", "label": t("Terminanfrage", "Appointment")},
                {"value": "rezept", "label": t("Rezept", "Prescription")},
                {"value": "frage", "label": t("Sonstige Frage", "Other question")}]},
            {"id": "message", "type": "textarea", "label": t("Nachricht", "Message"), "required": True, "maxLength": 3000},
            {"id": "consent", "type": "consent", "required": True},
        ],
        "successMessage": t("Danke! Wir melden uns innerhalb von zwei Werktagen.", "Thank you! We will get back to you within two working days."),
    }}
    if existing_forms:
        form_id = call("PUT", f"/api/admin/forms/{existing_forms[0]['id']}", form_body)["id"]
    else:
        form_id = call("POST", "/api/admin/forms", form_body)["id"]

    # a real place for the map (a made-up street has no map): a landmark, clearly no practice
    location = demo_map(MAP_ADDRESS)
    contact = page("kontakt", {
        "de": {"slug": "kontakt", "title": "Kontakt"},
        "en": {"slug": "contact", "title": "Contact"},
    }, [CONTACT, HOURS, {"type": "form", "id": "form", "data": {
        "heading": t("Schreiben Sie uns", "Write to us"), "form": form_id}}]
       + ([{"type": "map", "id": "map", "data": {"heading": t("Anfahrt (Demo-Adresse)", "Directions (demo address)"),
                                                   "address": MAP_ADDRESS, **location}}] if location else []))

    imprint = page("impressum", {"de": {"slug": "impressum", "title": "Impressum"}}, [
        {"type": "text", "id": "imprint", "data": {"text": t(
            "<p>Hausarztpraxis Dr. Muster<br>Lindenstraße 12<br>12345 Musterstadt</p>"
            "<p>Demo-Inhalt — keine echte Praxis.</p>")}},
    ])

    # sub pages of "Leistungen" in the main menu
    vaccinations = page("impfungen", {
        "de": {"slug": "impfungen", "title": "Impfungen"},
        "en": {"slug": "vaccinations", "title": "Vaccinations"},
    }, [{"type": "text", "id": "text", "data": {"text": t(
        "<p>Wir impfen nach den Empfehlungen der Ständigen Impfkommission — bringen Sie bitte Ihren Impfpass mit.</p>",
        "<p>We vaccinate following the national recommendations — please bring your vaccination card.</p>")}}])
    home_visits = page("hausbesuche", {
        "de": {"slug": "hausbesuche", "title": "Hausbesuche"},
        "en": {"slug": "home-visits", "title": "Home visits"},
    }, [{"type": "text", "id": "text", "data": {"text": t(
        "<p>Wenn Sie nicht in die Praxis kommen können, besuchen wir Sie zu Hause. Rufen Sie uns bitte vormittags an.</p>",
        "<p>If you cannot come to the practice, we visit you at home. Please call us in the morning.</p>")}}])

    call("PUT", "/api/admin/settings/home-page", {"pageId": home})
    call("PUT", "/api/admin/menus/MAIN", [
        {"labels": {"de": "Start", "en": "Home"}, "pageId": home},
        {"labels": {"de": "Leistungen", "en": "Services"}, "pageId": services},
        {"labels": {"de": "Impfungen", "en": "Vaccinations"}, "pageId": vaccinations, "level": 1},
        {"labels": {"de": "Hausbesuche", "en": "Home visits"}, "pageId": home_visits, "level": 1},
        {"labels": {"de": "Team", "en": "Team"}, "pageId": team},
        {"labels": {"de": "Über uns", "en": "About us"}, "pageId": about},
        {"labels": {"de": "Kontakt", "en": "Contact"}, "pageId": contact},
    ])
    call("PUT", "/api/admin/menus/FOOTER", [
        {"labels": {"de": "Impressum", "en": "Legal notice"}, "pageId": imprint},
        {"labels": {"de": "Datenschutz", "en": "Privacy"}, "pageId": privacy},
    ])
    print(f"Demo fertig: {BASE}/  ·  {BASE}/en/  ·  {BASE}/leichte-sprache/")


if __name__ == "__main__":
    main()
