# Anmeldung — wie es abläuft

Stand 03.11.2026, ergänzt 21.11.2026. Normal ist der Passkey: Der private Schlüssel bleibt immer auf dem Gerät, der
Server kennt nur den öffentlichen (`webauthn_credential.public_key`). Wo kein Passkey geht (Linux ohne Passkey-Speicher,
kein Handy), richtet man stattdessen Passwort + Code ein (Abschnitt 6). Siehe auch `entitaeten.md` und `anleitung-anmeldung.md`.

## Die Bausteine

| Teil | Wo | Aufgabe |
|---|---|---|
| `webauthn.js` | Quarkus-Erweiterung, `/q/webauthn/webauthn.js` | spricht im Browser mit dem Gerät |
| Challenge-Endpunkte | `/q/webauthn/register-options-challenge`, `/login-options-challenge` | Zufallszahl erzeugen, im Cookie merken |
| `AuthResource` | `/api/auth/register`, `/login`, `/confirm`, `/logout` | prüfen, Sitzung starten |
| `SessionService` | core | Anmeldung, Sitzung mit Generation, überall abmelden |
| `RoleAugmentor` | core | bei **jeder** Anfrage: Person, Rolle, Generation aus der Datenbank |
| `PasskeyConfirmation` + `@Confirmed` | core | erneute Bestätigung bei gefährlichen Aktionen |
| `PasskeyService` | core | Geräte auflisten, hinzufügen, entfernen |
| `PasswordLoginService` | core | Passwort + Code: einrichten, anmelden, mit Code bestätigen, Notfall-Codes |

Abgeschaltet sind die Endpunkte `/q/webauthn/register` und `/q/webauthn/login` der Erweiterung: Registrieren geht nur
mit Einladung, und die Sitzung soll die Generation tragen.

## 1. Einladung und erster Passkey

```mermaid
sequenceDiagram
    actor A as Admin
    participant S as core
    actor P as Person (Browser + Gerät)
    A->>S: POST /api/admin/users {name, role}  (@Confirmed)
    S-->>A: Einladungslink /admin/invite#token (7 Tage, einmal; gespeichert nur als SHA-256)
    A-->>P: Link weitergeben
    P->>S: GET /api/auth/invite/{token}
    S-->>P: username = user-id, Name
    P->>S: GET /q/webauthn/register-options-challenge
    S-->>P: Challenge (+ Challenge-Cookie)
    P->>P: Gerät erzeugt Schlüsselpaar, Fingerabdruck / PIN
    P->>S: POST /api/auth/register?token=… (öffentlicher Schlüssel, Signatur)
    S->>S: Challenge + Herkunft prüfen, Einladung verbrauchen, Passkey speichern
    S-->>P: Sitzungs-Cookie "<user-id>.<generation>.<anmeldezeit>" (verschlüsselt mit CAYU_SESSION_KEY)
```

## 2. Anmelden

```mermaid
sequenceDiagram
    actor P as Person
    participant S as core
    participant DB as Datenbank
    P->>S: GET /q/webauthn/login-options-challenge
    S-->>P: Challenge (+ Challenge-Cookie)
    P->>P: Gerät signiert die Challenge (Fingerabdruck / PIN)
    P->>S: POST /api/auth/login (Signatur)
    S->>DB: Passkey zur credential_id, öffentlichen Schlüssel holen
    S->>S: Signatur, Challenge, Herkunft, Zähler prüfen
    S->>DB: Zähler + last_used_at speichern, session_generation lesen
    S-->>P: Sitzungs-Cookie "<user-id>.<generation>"
```

## 3. Jede Anfrage danach

```mermaid
flowchart TD
    R[Anfrage mit Sitzungs-Cookie] --> C{Cookie entschlüsselbar<br/>und nicht abgelaufen?<br/>8 h ohne Aktivität}
    C -- nein --> U[nicht angemeldet → 401]
    C -- ja --> A[RoleAugmentor: Person aus der Datenbank]
    A --> E{Person da und<br/>Generation gleich?}
    E -- nein --> U
    E -- ja --> G[Rolle + Name aus der Datenbank, nicht aus dem Cookie]
    G --> Z{@RolesAllowed passt?}
    Z -- nein --> F[403]
    Z -- ja --> K{@Confirmed?}
    K -- nein --> OK[Aktion]
    K -- ja --> B{Bestätigung &lt; 15 Min.<br/>in diesem Browser?}
    B -- ja --> OK
    B -- nein --> CR["403 auth.confirmRequired"]
    U --> L[Verwaltung zeigt die Anmeldung]
```

Darum wirkt alles sofort: Rolle geändert, Person entfernt oder überall abgemeldet — die nächste Anfrage merkt es,
egal was im Cookie steht. Endpunkte ohne Zugriffsregel sind zu (`deny-unannotated-endpoints`, `EndpointAccessTest`).

## 4. Erneute Bestätigung

```mermaid
sequenceDiagram
    actor P as Admin
    participant V as Verwaltung (Action.js)
    participant S as core
    P->>V: z. B. Person einladen
    V->>S: POST /api/admin/users
    S-->>V: 403 auth.confirmRequired
    V->>P: Dialog „Kurz bestätigen“
    P->>V: Klick „Mit Passkey bestätigen“ (Browser braucht den Klick)
    V->>S: login-options-challenge, dann POST /api/auth/confirm (Signatur)
    S->>S: Signatur prüfen — und: Passkey gehört genau dieser Person?
    S-->>V: Cookie cayu-confirmed (Zufallswert, nur /api, 15 Min.; Rest nur im Speicher)
    V->>S: dieselbe Anfrage noch einmal
    S-->>V: 201
```

Admin-Token und Tests werden nie gefragt (keine Passkey-Sitzung). Formular-Empfänger: nur wenn er sich ändert
(`FormService.update`), sonst als `@Confirmed` am Endpunkt. Export ist ein Download: die Verwaltung fragt vorher
`GET /api/auth/confirm`.

## 5. Gerät entfernen und überall abmelden

```mermaid
flowchart LR
    subgraph vorher
      D1[Laptop: Sitzung .3]
      D2[Handy verloren: Sitzung .3]
      DB1[(session_generation = 3)]
    end
    X[„Gerät entfernen“ oder<br/>„Auf allen anderen Geräten abmelden“] --> DB2[(session_generation = 4)]
    X --> N[dieser Browser bekommt<br/>neues Cookie .4]
    subgraph nachher
      L[Laptop: .4 → angemeldet]
      H[Handy: .3 ≠ 4 → 401]
    end
```

- Gerät entfernen: Passkey-Zeile weg (Anmelden damit unmöglich) **und** Generation +1 (offene Sitzungen enden).
- Selbst entfernt: dieser Browser bleibt angemeldet. Admin entfernt bei jemand anderem: diese Person ist überall
  abgemeldet.
- Das eigene letzte Gerät bleibt immer (`passkeys.last`), die letzte Admin-Person mit Passkey auch (`users.lastAdmin`).

## 6. Ohne Passkey: Passwort + Code

Anlass (21.11.2026): Unter Ubuntu bot Chrome nur einen USB-Sicherheitsschlüssel an, keinen QR-Code fürs Handy. Ohne
Stick und ohne Fingerabdruck kam man nicht hinein. Darum gibt es einen zweiten Weg, je Person wählbar auf der
Einladungsseite. Zwei Faktoren bleiben: etwas, das man weiß (Passwort), und etwas, das man hat (Handy mit App).

```mermaid
sequenceDiagram
    actor P as Person
    participant S as core
    participant DB as Datenbank
    P->>S: GET /api/auth/invite/{token}/totp
    S-->>P: neues Geheimnis + QR-Code (SVG, im core erzeugt) — noch nichts gespeichert
    P->>P: App scannt den QR-Code, zeigt alle 30 s einen Code
    P->>S: POST /api/auth/register-password?token=… {Anmeldename, Passwort, Geheimnis, Code}
    S->>S: Code passt zum Geheimnis? Passwort hashen (PBKDF2, Worker-Thread)
    S->>DB: password_login + 10 recovery_code (nur SHA-256), Einladung verbraucht
    S-->>P: Notfall-Codes (nur dieses eine Mal) + Sitzungs-Cookie
```

- **Daten:** `password_login` (eine Zeile je Person, nur wer es gewählt hat) und `recovery_code` — eigene Tabellen,
  nicht leere Spalten in `app_user`. Migration `V2__password_login.sql`, die erste nach V1: Demo und bestehende
  Installationen behalten ihre Daten.
- **Passwort:** mindestens 12 Zeichen, sonst keine Regeln. PBKDF2-HMAC-SHA256 mit 600 000 Runden und Salz, aus Java
  selbst (`PasswordHashing`). Unbekannter Name dauert genauso lange wie ein falsches Passwort.
- **Code:** TOTP nach RFC 6238 (`Totp`), der Code davor und danach zählt mit; jeder Code nur einmal
  (`last_totp_step`). Statt des Codes geht ein Notfall-Code, der danach gelöscht ist.
- **Raten bremsen:** `SignInLimiter`, je Anmeldename 10 und je Absender 30 Versuche in 15 Minuten, sonst 429.
- **Last bremsen:** `AuthRequestLimiter`, je Absender 300 Anfragen in 10 Minuten (private Netze wie LAN und VPN ausgenommen) an `/api/auth/*` (außer status, me, check) und
  `/q/webauthn/*`, sonst 429 — bevor irgendetwas gerechnet wird (#29).
  Jede Fehlerursache gibt dieselbe Antwort `auth.signInFailed`.
- **Bestätigen:** Wer Passwort + Code hat, bestätigt gefährliche Aktionen mit dem App-Code (`POST /api/auth/confirm-code`),
  sonst wie beim Passkey.
- **Nachträglich, ändern, entfernen (Ticket #4):** In „Meine Anmeldung“ richtet die Person Passwort + Code selbst ein
  oder neu ein (neues Passwort, neues Handy; `GET /api/admin/account/totp`, `POST /api/admin/account/password-login`)
  und entfernt sie wieder (`DELETE …/password-login`), jeweils mit erneuter Bestätigung. Entfernen geht nur, solange ein
  Passkey bleibt (`auth.passwordLast`). Neu einrichten oder entfernen beendet die Sitzungen auf anderen Geräten, dieser
  Browser bleibt angemeldet. Neue Notfall-Codes ebenfalls dort.
- **Handy weg und kein Notfall-Code mehr:** Die Admin-Person schickt einen neuen Einladungslink. Damit richtet die Person
  beides neu ein, alle ihre Sitzungen enden.
- **Letzter Admin:** zählt jede Person, die sich anmelden kann, mit Passkey oder mit Passwort + Code.
- Das App-Geheimnis liegt im Klartext in der Datenbank (der Server muss es lesen können). Wer die Datenbank hat, hat
  ohnehin alles.

## 7. Wege zur Anmeldung

- **Wo:** Verwaltung → Benutzer, Karte „Wege zur Anmeldung“. Nur Admins, mit erneuter Bestätigung
  (`GET`/`PUT /api/admin/sign-in/ways`, `{ "password": …, "oidc": … }`). Passkey geht immer (der Inhaber braucht ihn),
  die zwei Schalter Passwort + Code und Login (OIDC) sind frei kombinierbar. Standard: beide an. Der Schalter für den
  Login erscheint nur, wenn ein Login eingerichtet ist.
- **Passwort + Code aus:** core lehnt es überall mit `403 auth.passwordOff` ab: Anmelden
  (`/api/auth/password-login`), Bestätigen mit App- oder Notfall-Code (`/api/auth/confirm-code`), Einrichten über eine
  Einladung (`/api/auth/invite/{token}/totp`, `/api/auth/register-password`) und in „Meine Anmeldung“
  (`/api/admin/account/totp`, `POST /api/admin/account/password-login`). Geprüft wird zuerst, vor Name, Passwort oder
  Einladung: die Antwort sagt nichts darüber, ob es einen Namen gibt.
- **Login aus:** gilt wie „nicht eingerichtet“ (`OidcSettingsService.active()` leer): kein Knopf, kein Verbinden, kein
  Bestätigen darüber, der Weg zum Anbieter startet nicht.
- **Ausschalten** geht nur, wenn jede Person ohne Passkey danach noch einen Weg hat (Passwort + Code oder Login, der an
  bleibt). Sonst `409 auth.signInWaysBlocked`, in `details.names` die Namen (zwei Abfragen). So sperrt sich niemand aus.
- **Gespeichertes bleibt:** Passwort + Code und Verbindungen mit dem Login werden nicht gelöscht. Wieder an, gelten sie wieder.
- **Anmeldeseite:** `GET /api/auth/status` sagt `passwordSignIn` und `oidc` (Name des Logins, leer wenn aus); danach
  richten sich Anmeldeseite, Einladungsseite, Bestätigungs-Dialog und „Meine Anmeldung“.
- **Speicher:** Einstellung `signInWays` in `site_setting` (nur da, wenn etwas aus ist). V12 hat den früheren Schalter
  `passkeyOnly` übernommen: an hieß Passwort aus, Login an. Gehört zur Installation: nicht im Export, nicht in
  Website-Vorlagen. Änderung im Log (`Log.infof`) und im Protokoll (Audit `SiteSetting`).
