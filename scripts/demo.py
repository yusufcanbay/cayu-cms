#!/usr/bin/env python3
"""Fills a running CaYu CMS with demo content (a small family practice) — only through the admin API.

Usage: python3 scripts/demo.py [base url, default http://localhost:8480]
Runs again safely: existing demo pages are reused.
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = (sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8480").rstrip("/")


def admin_token():
    """Admin token for scripts: environment or docker/.env (written by scripts/docker.sh)."""
    token = os.environ.get("CAYU_ADMIN_TOKEN")
    env = os.path.join(os.path.dirname(__file__), "..", "docker", ".env")
    if not token and os.path.exists(env):
        for line in open(env):
            if line.startswith("CAYU_ADMIN_TOKEN="):
                token = line.split("=", 1)[1].strip()
    if not token:
        raise SystemExit("no admin token: set CAYU_ADMIN_TOKEN or start with scripts/docker.sh")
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

CONTACT = {"type": "contact-box", "id": "contact", "data": {
    "heading": t("So erreichen Sie uns", "How to reach us", "So finden Sie uns"),
    "name": "Hausarztpraxis Dr. Muster",
    "street": "Lindenstraße 12",
    "postalCode": "12345",
    "city": "Musterstadt",
    "phone": "+49 1234 56789",
    "email": "praxis@example.org",
}}


def main():
    wait_for_core()
    call("PUT", "/api/admin/settings/site", {
        "name": "Hausarztpraxis Dr. Muster", "defaultLanguage": "de",
        "languages": ["de", "en"], "easyLanguages": ["de"]})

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
            "buttonLink": "tel:+49123456789"}},
        {"type": "cards", "id": "services", "data": {
            "heading": t("Unsere Leistungen", "Our services", "Das machen wir"),
            "items": [
                {"icon": "clipboard-heart", "title": t("Vorsorge", "Check-ups", "Untersuchung"),
                 "text": t("Check-up ab 35, Krebsvorsorge und Hautkrebs-Screening.",
                           "Check-up from 35, cancer screening and skin cancer screening.",
                           "Wir schauen, ob Sie gesund sind."),
                 "link": "/leistungen/", "linkLabel": t("Mehr zur Vorsorge", "More about check-ups", "Mehr lesen")},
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
                                                         "link": "/kontakt/"}},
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
                {"name": "Dr. med. Ben Beispiel", "role": t("Facharzt für Innere Medizin", "Specialist in internal medicine")},
                {"name": "Clara Klein", "role": t("Medizinische Fachangestellte", "Medical assistant"),
                 "text": t("Ihre erste Ansprechpartnerin am Empfang.", "Your first contact at the reception.")},
            ]}},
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
        ],
        "successMessage": t("Danke! Wir melden uns innerhalb von zwei Werktagen.", "Thank you! We will get back to you within two working days."),
    }}
    if existing_forms:
        form_id = call("PUT", f"/api/admin/forms/{existing_forms[0]['id']}", form_body)["id"]
    else:
        form_id = call("POST", "/api/admin/forms", form_body)["id"]

    contact = page("kontakt", {
        "de": {"slug": "kontakt", "title": "Kontakt"},
        "en": {"slug": "contact", "title": "Contact"},
    }, [CONTACT, HOURS, {"type": "form", "id": "form", "data": {
        "heading": t("Schreiben Sie uns", "Write to us"), "form": form_id}}])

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
        {"labels": {"de": "Impfungen", "en": "Vaccinations"}, "pageId": vaccinations, "sub": True},
        {"labels": {"de": "Hausbesuche", "en": "Home visits"}, "pageId": home_visits, "sub": True},
        {"labels": {"de": "Team", "en": "Team"}, "pageId": team},
        {"labels": {"de": "Kontakt", "en": "Contact"}, "pageId": contact},
    ])
    call("PUT", "/api/admin/menus/FOOTER", [
        {"labels": {"de": "Impressum", "en": "Legal notice"}, "pageId": imprint},
        {"labels": {"de": "Datenschutz", "en": "Privacy"}, "pageId": privacy},
    ])
    print(f"Demo fertig: {BASE}/  ·  {BASE}/en/  ·  {BASE}/leichte-sprache/")


if __name__ == "__main__":
    main()
