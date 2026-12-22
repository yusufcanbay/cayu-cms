# Kryptografie in CaYu CMS — Übersicht und Quantensicherheit

Stand: 04.12.2026. Anlass: BSI-Empfehlung vom 03.12.2026, zügig auf quantensichere Kryptografie umzusteigen
(Schritt 1: Abhängigkeiten aufschreiben, Schritt 2: Risiko einschätzen, Schritt 3: priorisiert umstellen).
Grundlage: BSI TR-02102.

## Kurz

- Verbindungen (HTTPS, SSH) sind schon quantensicher (hybrid mit ML-KEM) — auf der Demo geprüft.
- Was CaYu selbst rechnet, ist symmetrisch oder ein Hash (AES-256, SHA-256, HMAC, PBKDF2) — gilt bei diesen
  Schlüssellängen auch gegen Quantenrechner als sicher.
- Nicht quantensicher sind Signaturen, die von außen kommen: Passkeys und das Let's-Encrypt-Zertifikat.
  Beide stellen wir nicht selbst um, wir bekommen die Umstellung über Browser/Geräte bzw. Let's Encrypt + Caddy.
  Dazu kommt unsere eigene Signatur der Versionen (Ed25519): neue Schlüssel, sobald OpenSSH quantensichere Signaturen kann.

## Verbindungen

| Stelle | Verfahren | Quantensicher | Wer stellt um |
|---|---|---|---|
| HTTPS Website + Verwaltung (Caddy 2.11) | TLS 1.3, Schlüsseltausch `X25519MLKEM768` (hybrid) | ✓ | Caddy (Go) — aktuell halten |
| SSH zum Server (OpenSSH 10, Debian 13) | `mlkem768x25519-sha256` (hybrid) | ✓ | Debian-Sicherheits-Updates |
| Zertifikat (Let's Encrypt) | ECDSA-Signatur | ✗ | Let's Encrypt + Caddy, sobald angeboten |
| Mail an den SMTP-Server (STARTTLS/TLS aus Java 25) | TLS, Schlüsseltausch je nach JDK und Mail-Server | offen | JDK-Updates + Anbieter des Mail-Servers |
| Webhook der Formulare (HTTPS aus Java 25) | TLS wie oben | offen | JDK-Updates + Empfänger |
| core ↔ PostgreSQL | nur im internen Docker-Netz, kein TLS | — | nicht nötig: verlässt den Server nicht |

Geprüft am 04.12.2026: `openssl s_client -connect demo.cayu.de:443 -groups X25519MLKEM768` → „Negotiated TLS1.3
group: X25519MLKEM768“; `ssh -v` → „kex: algorithm: mlkem768x25519-sha256“.

## In CaYu selbst

| Zweck | Klasse | Verfahren | Quantensicher |
|---|---|---|---|
| Passwörter | `auth/control/PasswordHashing` | PBKDF2-HMAC-SHA256, 600 000 Runden, 16 Byte Salt | ✓ (Hash) |
| Codes der Authenticator-App | `auth/control/Totp` | TOTP (RFC 6238), HMAC-SHA1, 20 Byte Geheimnis | ✓ (HMAC; SHA1 hier unkritisch, so verlangen es die Apps) |
| Notfall-Codes, Setup-Code, Einladungen | `RecoveryCodes`, `SetupCode`, `InviteService` | `SecureRandom`; Einladung als SHA-256-Hash gespeichert | ✓ |
| Sitzungs-Cookie | Quarkus (`quarkus.http.auth.session.encryption-key`) | AES-GCM | ✓ (symmetrisch) |
| Geheimnisse in der Datenbank (SMTP-Passwort) | `mail/control/SecretBox` | AES-256-GCM, Schlüssel aus dem Sitzungsschlüssel per SHA-256 | ✓ (symmetrisch) |
| Signatur der Webhooks | `form/control/WebhookSender` | HMAC-SHA256 | ✓ |
| Token für Skripte | `auth/control/AdminTokenMechanism` | Vergleich mit mindestens 32 Zeichen langem Geheimnis | ✓ |
| Signatur der Versionen | `scripts/release-signature.sh` | Ed25519 (SSH-Schlüssel) | ✗ |
| Passkeys | `quarkus-security-webauthn` | Signatur der Geräte (Quarkus-Standard: ES256, RS256) | ✗ |

## Risiko

- **Passkeys:** Eine Signatur wird nur im Moment der Anmeldung geprüft. Später entschlüsseln geht nicht, es gibt
  also kein „heute mitschneiden, später knacken“. Ein Angreifer bräuchte einen Quantenrechner, um aus dem
  öffentlichen Schlüssel den privaten zu berechnen, und müsste den öffentlichen Schlüssel kennen (liegt nur in
  unserer Datenbank). Risiko niedrig. Umstellen, sobald Browser und Geräte quantensichere Passkeys anbieten.
- **Zertifikat:** Fälschen wäre nur live möglich, kein Mitschneiden. Risiko niedrig, kommt mit Let's Encrypt.
- **Mail und Webhook:** Die Inhalte sind Formular-Einsendungen und könnten heute mitgeschnitten und später
  entschlüsselt werden. Das hängt vom TLS des JDK und der Gegenstelle ab. Prüfen beim nächsten JDK-Wechsel.

## Zu tun

1. Caddy, Debian und JDK aktuell halten — läuft über die automatischen Sicherheits-Updates und `docker.sh update`.
2. Beim nächsten JDK-Wechsel: Unterstützt Java hybride Schlüssel (ML-KEM) in TLS? Wenn ja, für Mail und Webhook
   einschalten.
3. Passkeys mit quantensicheren Verfahren (ML-DSA) zulassen, sobald WebAuthn und die Geräte sie anbieten.
4. Diese Übersicht bei jeder neuen Stelle mit Kryptografie ergänzen.
