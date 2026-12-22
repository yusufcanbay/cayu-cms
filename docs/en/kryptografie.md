> English translation of [project_md/kryptografie.md](../../project_md/kryptografie.md). The German original is authoritative.

# Cryptography in CaYu CMS — overview and quantum safety

As of: 04.12.2026. Occasion: BSI recommendation of 03.12.2026 to switch promptly to quantum-safe cryptography
(step 1: list dependencies, step 2: assess risk, step 3: migrate by priority).
Basis: BSI TR-02102.

## In short

- Connections (HTTPS, SSH) are already quantum-safe (hybrid with ML-KEM) — verified on the demo.
- What CaYu computes itself is symmetric or a hash (AES-256, SHA-256, HMAC, PBKDF2) — at these key lengths
  considered secure even against quantum computers.
- Not quantum-safe are signatures coming from outside: passkeys and the Let's Encrypt certificate.
  We do not migrate either ourselves; we get the migration via browsers/devices and Let's Encrypt + Caddy respectively.
  Our own signature of the versions (Ed25519) comes on top: new keys as soon as OpenSSH can do quantum-safe signatures.

## Connections

| Place | Method | Quantum-safe | Who migrates |
|---|---|---|---|
| HTTPS website + admin area (Caddy 2.11) | TLS 1.3, key exchange `X25519MLKEM768` (hybrid) | ✓ | Caddy (Go) — keep up to date |
| SSH to the server (OpenSSH 10, Debian 13) | `mlkem768x25519-sha256` (hybrid) | ✓ | Debian security updates |
| Certificate (Let's Encrypt) | ECDSA signature | ✗ | Let's Encrypt + Caddy, once offered |
| Mail to the SMTP server (STARTTLS/TLS from Java 25) | TLS, key exchange depending on JDK and mail server | open | JDK updates + mail server provider |
| Form webhook (HTTPS from Java 25) | TLS as above | open | JDK updates + recipient |
| core ↔ PostgreSQL | only in the internal Docker network, no TLS | — | not needed: does not leave the server |

Verified on 04.12.2026: `openssl s_client -connect demo.cayu.de:443 -groups X25519MLKEM768` → "Negotiated TLS1.3
group: X25519MLKEM768"; `ssh -v` → "kex: algorithm: mlkem768x25519-sha256".

## In CaYu itself

| Purpose | Class | Method | Quantum-safe |
|---|---|---|---|
| Passwords | `auth/control/PasswordHashing` | PBKDF2-HMAC-SHA256, 600 000 rounds, 16-byte salt | ✓ (hash) |
| Authenticator app codes | `auth/control/Totp` | TOTP (RFC 6238), HMAC-SHA1, 20-byte secret | ✓ (HMAC; SHA1 uncritical here, the apps require it) |
| Recovery codes, setup code, invitations | `RecoveryCodes`, `SetupCode`, `InviteService` | `SecureRandom`; invitation stored as SHA-256 hash | ✓ |
| Session cookie | Quarkus (`quarkus.http.auth.session.encryption-key`) | AES-GCM | ✓ (symmetric) |
| Secrets in the database (SMTP password) | `mail/control/SecretBox` | AES-256-GCM, key derived from the session key via SHA-256 | ✓ (symmetric) |
| Webhook signature | `form/control/WebhookSender` | HMAC-SHA256 | ✓ |
| Token for scripts | `auth/control/AdminTokenMechanism` | comparison with a secret of at least 32 characters | ✓ |
| Signature of the versions | `scripts/release-signature.sh` | Ed25519 (SSH key) | ✗ |
| Passkeys | `quarkus-security-webauthn` | device signature (Quarkus default: ES256, RS256) | ✗ |

## Risk

- **Passkeys:** A signature is only checked at the moment of sign-in. Decrypting later is not possible, so there
  is no "record today, crack later". An attacker would need a quantum computer to compute the private key from the
  public key, and would have to know the public key (stored only in our database). Low risk. Migrate as soon as
  browsers and devices offer quantum-safe passkeys.
- **Certificate:** Forging would only be possible live, no recording. Low risk, comes with Let's Encrypt.
- **Mail and webhook:** The contents are form submissions and could be recorded today and decrypted later. This
  depends on the TLS of the JDK and the remote side. Check at the next JDK upgrade.

## To do

1. Keep Caddy, Debian and JDK up to date — handled by automatic security updates and `docker.sh update`.
2. At the next JDK upgrade: does Java support hybrid keys (ML-KEM) in TLS? If so, enable them for mail and webhook.
3. Allow passkeys with quantum-safe methods (ML-DSA) as soon as WebAuthn and devices offer them.
4. Extend this overview whenever a new place with cryptography is added.
