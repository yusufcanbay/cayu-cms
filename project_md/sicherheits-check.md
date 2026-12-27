# Sicherheits-Check CaYu CMS

Merkzettel: wie ich die Sicherheit prüfe, was schon gehärtet ist, und was dabei herauskam.
Letzter vollständiger Durchlauf: **27.12.2026** (gegen die Demo `demo.cayu.de`).

> **Wichtig vorweg (Claude):** Ein KI-Agent mit offensivem Auftrag („Lücken real ausnutzen") wird von
> Claudes Cyber-Schutz abgebrochen (`[cyber]`) — auch beim eigenen Server. Der Schutz bewertet den
> Inhalt, nicht den Eigentümer. Echtes Angreifen also mit eigenen Werkzeugen (ZAP/Trivy, unten), selbst
> gestartet. Defensives (Prüfen *ob* abgewehrt wird, Code lesen, CVE-Scan) geht mit Claude.

## Vor jedem Angriffs-Test

- **Sicherung** der Demo ziehen: auf dem Server `scripts/docker.sh backup`, optional mit
  `scripts/fetch-backups.sh root@<server>` zu sich holen.
- Aktive Scans können über das Formular Testeinträge anlegen — darum die Sicherung.

## Drei Schichten

### 1. Von außen — ZAP (Docker), selbst starten

```bash
mkdir -p ~/CaYu-Pentest
# harmlos, nur mitlesen (Header, einfache Prüfungen)
docker run --rm -v ~/CaYu-Pentest:/zap/wrk/:rw -t ghcr.io/zaproxy/zaproxy:stable \
  zap-baseline.py -t https://demo.cayu.de -r baseline.html
# echter aktiver Angriff (crawlt + schießt XSS/SQLi/Traversal gegen jeden Eingabepunkt)
docker run --rm -v ~/CaYu-Pentest:/zap/wrk/:rw -t ghcr.io/zaproxy/zaproxy:stable \
  zap-full-scan.py -t https://demo.cayu.de -r full-scan.html
```

Berichte landen in `~/CaYu-Pentest/` als HTML. Claude kann sie auslesen und einordnen.

### 2. Von innen — Code-Durchsicht

Schwerpunkte (am Code prüfen, nicht raten): Autorisierung an **jedem** `/api/admin/*` (`@RolesAllowed`),
IDOR/Bereiche (`AreaService.requireOwn…`), Injection (keine String-Konkatenation in Queries),
Upload/Import (ZIP-Traversal, SVG/XXE, Magic-Bytes statt Endung), XSS/CSP, Secrets im Log, SSRF
(Webhook/OIDC), Login-Sperre. Ging zuletzt als eigener Prüf-Agent (`model: sonnet`).

### 3. Abhängigkeiten — Trivy (Docker), bekannte CVEs im Image

```bash
# core-Image lokal bauen lassen (oder vorhandenes nehmen): scripts/docker.sh up  → cayu/core:local
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock aquasec/trivy:latest \
  image --scanners vuln --severity CRITICAL,HIGH cayu/core:local
```

Scannt Betriebssystem-Pakete **und** die JARs. OS-Funde verschwinden durch Rebuild auf dem neuesten
Basis-Image (vgl. `scripts/java-image-check.sh`), Java-Funde durch Anheben der Abhängigkeit im Version-Catalog.

## Bekannte Fehlalarme (nicht beheben)

- **„Absence of Anti-CSRF Tokens" (ZAP, Medium):** CaYu schützt über `OriginFilter` (Sec-Fetch-/Origin-Header),
  nicht über versteckte Tokens. ZAP sucht nur nach dem Token-Muster.
- **„Suspicious Comments" (ZAP, Info):** stolpert über das Wort „WHERE" in einem deutschen Code-Kommentar in `search.js`.
- **„Proxy Disclosure" (ZAP, Medium):** ZAP erkennt per `Max-Forwards`/TRACE-Verhalten, dass ein Reverse-Proxy
  (Caddy) davorsteht. Das ist jedem Proxy inhärent (HTTPS, Verteilung) und ohne verwertbaren Angriffsvorteil.
  Header `Via`/`Server` werden trotzdem entfernt (siehe unten), aber der Fund bleibt — **akzeptiert**.

## Am 27.12.2026 gehärtet (committet)

- **Cross-Origin-Isolations-Header** (`docker/Caddyfile`, `strict_headers`): `Cross-Origin-Opener-Policy: same-origin`,
  `Cross-Origin-Resource-Policy: same-origin`, `Cross-Origin-Embedder-Policy: require-corp`. Sicher, weil die ganze
  Seite nur eigene Ressourcen lädt (CSP `'self'`) — an der Demo gegen Editor-Vorschau (srcdoc) + Video geprüft.
  Commit `422634e6`.
- **`TRACE`/`TRACK` → 405** (`docker/Caddyfile`, eigener handle-Block). Commit `422634e6`.
- **`Via`-Header am gemeinsamen Eingang entfernt** (`scripts/docker.sh`, `edge_add_site`: `header -Via` neben `-Server`).
  Wirkt erst nach `scripts/docker.sh edge join` auf dem Server. Commit `954033c6`.
  (Der Site-Caddy allein sendet kein `Via`; das `Via: 1.1 Caddy` kam vom Eingang/`reverse_proxy`.)

## Deploy der Härtung

1. Pushen (IntelliJ).
2. Auf dem Server (`/opt/cayu`): `scripts/docker.sh update` (bringt Caddyfile + core-Image),
   dann einmalig `scripts/docker.sh edge join` (schreibt den Eingang-Schnipsel mit `-Via` neu).
3. Gegenprobe von außen: `curl -sI https://demo.cayu.de/ | grep -iE "cross-origin|via|server"` und `TRACE` → 405.

## Ergebnis der Prüfung (27.12.2026)

Drei unabhängige Prüfungen (ZAP aktiv, defensiver Live-Agent, Code) → **keine ausnutzbare Lücke, 0 High.**
Alle Architektur-Leitplanken (öffentlich nur statisch, Admin mit `@RolesAllowed`, CSP `'self'`, SVG/XXE-Schutz,
SSRF-Schutz mit IP-Pinning, ZIP-Traversal-Schutz, keine Secrets im Log) greifen im Code und live.

## Noch offen / lohnende nächste Schritte

- **Trivy-Funde beheben** (Stand 27.12., `cayu/core:local`, 0 CRITICAL):
  - **`owasp-java-html-sanitizer` 20240325.1 → 20260101.1** (CVE-2025-66021, XSS, HIGH) — **das Wichtige**, weil genau
    diese Bibliothek den Rich-Text im `RichTextSanitizer` säubert. Version im Version-Catalog (`gradle/`) anheben,
    Tests + ZAP erneut.
  - **Basis-Image** (die übrigen HIGH kommen alle von dort, nicht aus unserem Code): `libc6`/`locales`
    (CVE-2026-136270), `login.defs`/`passwd`/shadow-utils (CVE-2026-150246), `usr/bin/pebble` (Go-stdlib-CVEs — das ist
    Canonicals Service-Manager aus dem Ubuntu-26.04-Image, nicht von uns). Alle haben eine Fix-Version → verschwinden
    durch **Rebuild auf dem neuesten Basis-Image** (vgl. `scripts/java-image-check.sh`, läuft montags in der CI).
    Dazu die ~164 MEDIUM, ebenfalls OS.
- **Angemeldet testen** (größte echte Lücke, bisher nur unangemeldet geprüft): Rechte zwischen Rollen/Bereichen (IDOR),
  Upload-/Import-Pfade (ZIP, WordPress-XML, SVG, Medien), OIDC-URL (SSRF) — mit einer angemeldeten Sitzung.
- **Externer Pentest** nur, falls ein belastbarer Nachweis gebraucht wird (z. B. Ausschreibung).
