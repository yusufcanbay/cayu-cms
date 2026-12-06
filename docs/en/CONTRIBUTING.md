> English translation of [CONTRIBUTING.md](../../CONTRIBUTING.md). The German original is authoritative.

# Contributing to CaYu CMS

Thank you for wanting to help. CaYu aims to help small websites (practices, tradespeople, clubs, schools) and will
remain open permanently under the [AGPL-3.0](../../LICENSE). Contributions are under the same license.

## Before you start

- Read `CLAUDE.md` (coding conventions, guardrails) and `project_md/concept.md`.
- Please discuss larger changes in an issue first. CaYu is deliberately lean; not every good idea belongs in
  the core.
- `./gradlew test` must be green (at least 95 % line coverage), new components are accessible (WCAG 2.1 AA,
  E2E with axe-core).

## Creating a ticket

Bugs and ideas belong in a ticket on [Codeberg](https://codeberg.org/cayu-cms/cayu-cms/issues). Under
"New issue" ("Neues Issue") there are two templates:

- **Report a bug** ("Fehler melden"): what happened, what you expected, the steps that reproduce it, and where
  (website or admin area, browser, version).
- **Suggest an idea** ("Idee vorschlagen"): what you need it for, who uses it and how you imagine it.

Please search briefly beforehand whether the ticket already exists. Never report security vulnerabilities as a
ticket, but by email as described in [SECURITY.md](SECURITY.md).

## How development works

Architecture, decisions and code review lie with the maintainer. AI tools are used in a supporting role,
for example when writing code, commit messages and documentation. Every contribution is reviewed by a human
before it is committed.

## Developer Certificate of Origin (DCO)

We do not require a transfer of rights (CLA). With each commit you only confirm that you are allowed to contribute
the code — according to the [Developer Certificate of Origin](https://developercertificate.org/). For this, every
commit carries a line

```
Signed-off-by: First Last <address@example.org>
```

Git adds the line automatically:

```bash
git commit -s
```

Forgot it? `git commit --amend -s` for the last commit, `git rebase --signoff main` for several.

The text of the DCO (version 1.1):

```
Developer Certificate of Origin
Version 1.1

Copyright (C) 2004, 2006 The Linux Foundation and its contributors.

Everyone is permitted to copy and distribute verbatim copies of this
license document, but changing it is not allowed.


Developer's Certificate of Origin 1.1

By making a contribution to this project, I certify that:

(a) The contribution was created in whole or in part by me and I
    have the right to submit it under the open source license
    indicated in the file; or

(b) The contribution is based upon previous work that, to the best
    of my knowledge, is covered under an appropriate open source
    license and I have the right under that license to submit that
    work with modifications, whether created in whole or in part
    by me, under the same open source license (unless I am
    permitted to submit under a different license), as indicated
    in the file; or

(c) The contribution was provided directly to me by some other
    person who certified (a), (b) or (c) and I have not modified
    it.

(d) I understand and agree that this project and the contribution
    are public and that a record of the contribution (including all
    personal information I submit with it, including my sign-off) is
    maintained indefinitely and may be redistributed consistent with
    this project or the open source license(s) involved.
```
