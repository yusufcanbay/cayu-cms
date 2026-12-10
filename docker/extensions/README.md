# Zusatzprogramme neben CaYu

Hier legt das Installationsskript eines anderen Programms seine Teile ab, das unter derselben Domain neben CaYu läuft.
CaYu selbst kennt keins davon. Ist der Ordner leer (bis auf diese Datei), läuft CaYu genau wie ohne.

- `*.caddy`: wird im Caddyfile in den Block der Website eingelesen (`import extensions/*.caddy`). Jedes Programm hat
  einen eigenen Pfad (z. B. `/name/*`) und setzt seine Content-Security-Policy in seinem `handle`-Block selbst.
- `docker-compose.*.yml`: nimmt `scripts/docker.sh` mit `-f` dazu.
- Einen Eintrag in der Verwaltung bekommt ein Programm über `CAYU_EXTENSIONS` am Dienst `core`
  (`Name|/pfad/` oder `Name|/pfad/|symbol`, Symbol aus dem Symbol-Satz des Admins, z. B. `shopping-bag`; mehrere durch `;` getrennt) — nur sichtbar, solange „Rahmen für andere Programme“ an ist.
- Wer angemeldet ist, fragt Caddy per `forward_auth` bei `core:8090/api/auth/check` (nur bei eingeschaltetem Rahmen;
  von außen gesperrt). Antwort 200 mit `X-Cayu-User`, `X-Cayu-Name` (UTF-8, Prozent-kodiert), `X-Cayu-Roles`, sonst 401.

Nichts davon kommt ins Git.
