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

- The public website consists only of static files. Only two things are accepted publicly, both validated and
  rate-limited: forms (nothing stored, only passed on) and registrations for events (confirmed by mail, stored until
  the deletion deadline that is set).
- The admin area is separate and can be restricted to private networks; sign-in with passkey, password with app
  code or the login of the school or company (OpenID Connect). Important changes require confirming again.
- Addresses CaYu calls itself (webhooks, the login set up in the admin) must use https and must not point into the
  own network. Known remaining gap: a name switched to another address after the check (DNS rebinding) is not
  checked again. Only an admin could use this, and they do not see the answers.
- No third-party plugins, no upload of executable files; SVG logos are cleaned on upload.

Details: [architecture.md](architecture.md)
