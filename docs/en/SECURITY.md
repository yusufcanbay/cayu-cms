> English translation of [SECURITY.md](../../SECURITY.md). The German original is authoritative.

# Security

## Reporting a vulnerability

Please do **not** report security vulnerabilities as a public issue, but by email to
**security@cayu.de**.

Helpful information:

- what is affected (website, admin area, installation, update …) and which version or commit,
- the steps that demonstrate the vulnerability,
- what an attacker could achieve with it.

You will receive a reply within 7 days. We fix the vulnerability as quickly as possible and only publish it
once an update is available. On request, we credit you as the finder.

## Supported versions

Until the first release, only the current state of `main` is maintained.

## How CaYu approaches security

- The public website consists only of static files; the only public endpoint accepts forms
  (validated, rate-limited, nothing stored).
- The admin area is separate and can be restricted to private networks; sign-in with passkey or password with
  app code.
- No third-party plugins, no upload of executable files.

Details: [architecture.md](architecture.md)
