# Plan: Anmeldung über OIDC (#33)

Stand 16.12.2026 — mit Yusuf abgestimmt, noch nicht gebaut.

## Grundidee

OIDC ist ein dritter Weg zur Anmeldung neben Passkey und Passwort + App-Code. Am Ende steht dieselbe CaYu-Sitzung
(`SessionService.keep`) — Rollen, Bereiche, „Überall abmelden“, Höchstdauer und Geräte gelten unverändert.
Ohne Einrichtung bleibt alles wie heute.

## Entscheidungen

1. **Ein Anbieter je Installation.** Auch für eine zentrale Stelle (z. B. Berlin, alle Schulen je eine Instanz in
   Kubernetes): ein zentraler Login, jede Instanz ist ein Client davon.
2. **Zuordnung nur über Einladung + `sub`** (feste Id beim Anbieter), keine automatische Zuordnung über die E-Mail
   (bei Entra mit mehreren Mandanten fälschbar).
3. **Geheimnis in der Verwaltung**, versiegelt mit `SecretBox` (wie das SMTP-Passwort) — die Leute haben keinen
   Server-Zugang. Alternativ von der Installation vorgegeben (siehe unten).
4. **Der Inhaber behält immer einen Passkey** als Rückweg — ein Ausfall beim Anbieter sperrt niemanden ganz aus.

## Technik

- `quarkus-oidc` (Code-Flow: Weiterleitung, `state`, `nonce`, PKCE, Signatur über JWKS, Discovery) nur für den Pfad
  `/api/auth/oidc/callback`. Dort: ID-Token lesen, Person finden, CaYu-Sitzung starten, die `q_session` von
  Quarkus sofort wieder löschen — nie zwei Sitzungsarten nebeneinander.
- `TenantConfigResolver` liest die Einstellungen aus der Datenbank (Einrichten ohne Neustart).
- **Von der Installation vorgegeben:** sind `CAYU_OIDC_ISSUER`, `CAYU_OIDC_CLIENT_ID`, `CAYU_OIDC_SECRET` gesetzt
  (Umgebung / Kubernetes-Secret), gelten sie und die Verwaltung zeigt „von der Installation vorgegeben“ ohne
  Ändern — Muster wie `MailSettingsService` (`INSTALLATION` / `ADMIN`).
- Die Weiterleitungs-Adresse zeigt CaYu zum Kopieren an (je Instanz eigene Domain; die Zentrale trägt sie beim
  Anbieter ein).

## Daten

Eigene Tabelle (nicht jede Person hat OIDC):

```sql
CREATE TABLE oidc_login (
    user_id      UUID          PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    issuer       VARCHAR(255)  NOT NULL,
    subject      VARCHAR(255)  NOT NULL,
    date_created TIMESTAMPTZ   NOT NULL,
    UNIQUE (issuer, subject)
);
```

## Personen

- Eingeladen wie bisher; im Einladungslink zusätzlich „Mit <Name des Logins> verbinden“ → `oidc_login`.
- Nicht verbunden → dieselbe Antwort wie jede fehlgeschlagene Anmeldung. Log nur mit Issuer, nie `sub`/E-Mail.
- „Meine Anmeldung“: „verbunden mit …“, trennen.

## Erneute Bestätigung

Neue Anmeldung beim Anbieter mit `prompt=login` + `max_age`; CaYu prüft `auth_time` (jünger als eine benannte
Grenze, 5 Minuten), dann `PasskeyConfirmation.confirm` wie bisher (Cookie `cayu-confirmed`).

## Andere Wege

- Schalter „nur Passkey“ wird zu „erlaubte Wege“: mit OIDC darf Passwort + Code abgeschaltet werden.
- Abmelden nur in CaYu (kein Single Logout beim Anbieter).

## Zentrale Stelle (z. B. eine Stadt, alle Schulen je eine Instanz)

Die Stadt lädt je Instanz nur die erste Admin-Person ein (wie heute mit dem Setup-Code der Installation); diese
Person wird Inhaber, legt ihren Passkey an (Entscheidung 4) und verbindet sich mit dem Login der Stadt. Alle weiteren
Personen der Schule lädt diese Admin-Person selbst ein. Keine Regeln „Gruppe → Rolle“ aus dem fremden System —
Rollen bleiben in CaYu (bewusst einfach).

## Schritte

1. Migration V11 `oidc_login` + Einstellungen (versiegelt / Installation); `entitaeten.md` de + en.
2. Tenant-Resolver + Callback → Sitzung. Tests mit dem OIDC-Dev-Service (Keycloak im Test, kein Mock).
3. Einladung verbinden, „Meine Anmeldung“ verbunden/trennen.
4. Erneute Bestätigung (`prompt=login`, `auth_time` an der Grenze und eine Sekunde darüber).
5. Karte in der Verwaltung („Verbindung prüfen“, Weiterleitungs-Adresse), Knopf beim Login, i18n.
6. E2E mit Keycloak im Docker (Profil nur für den Test), axe.
7. Doku de/en, Update-Test alt → neu mit der Demo.

Grob 3–4 Tage.
