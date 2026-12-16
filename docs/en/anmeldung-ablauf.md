> English translation of [project_md/anmeldung-ablauf.md](../../project_md/anmeldung-ablauf.md). The German original is authoritative.

# Sign-in — how it works

As of 03.11.2026, extended 21.11.2026. The normal case is the passkey: the private key always stays on the device, the
server only knows the public one (`webauthn_credential.public_key`). Where no passkey works (Linux without passkey storage,
no phone), you set up password + code instead (section 6). See also `entitaeten.md` and `anleitung-anmeldung.md`.

## The building blocks

| Part | Where | Task |
|---|---|---|
| `webauthn.js` | Quarkus extension, `/q/webauthn/webauthn.js` | talks to the device in the browser |
| Challenge endpoints | `/q/webauthn/register-options-challenge`, `/login-options-challenge` | create a random number, remember it in a cookie |
| `AuthResource` | `/api/auth/register`, `/login`, `/confirm`, `/logout` | verify, start the session |
| `SessionService` | core | sign-in, session with generation, sign out everywhere |
| `RoleAugmentor` | core | on **every** request: person, role, generation from the database |
| `PasskeyConfirmation` + `@Confirmed` | core | re-confirmation for dangerous actions |
| `PasskeyService` | core | list, add, remove devices |
| `PasswordLoginService` | core | password + code: set up, sign in, confirm with code, recovery codes |

The extension's endpoints `/q/webauthn/register` and `/q/webauthn/login` are switched off: registering only works
with an invitation, and the session should carry the generation.

## 1. Invitation and first passkey

```mermaid
sequenceDiagram
    actor A as Admin
    participant S as core
    actor P as Person (browser + device)
    A->>S: POST /api/admin/users {name, role}  (@Confirmed)
    S-->>A: Invitation link /admin/invite#token (7 days, single use; stored only as SHA-256)
    A-->>P: Pass on the link
    P->>S: GET /api/auth/invite/{token}
    S-->>P: username = user-id, name
    P->>S: GET /q/webauthn/register-options-challenge
    S-->>P: Challenge (+ challenge cookie)
    P->>P: Device creates key pair, fingerprint / PIN
    P->>S: POST /api/auth/register?token=… (public key, signature)
    S->>S: Check challenge + origin, consume invitation, store passkey
    S-->>P: Session cookie "<user-id>.<generation>.<sign-in time>" (encrypted with CAYU_SESSION_KEY)
```

## 2. Signing in

```mermaid
sequenceDiagram
    actor P as Person
    participant S as core
    participant DB as Database
    P->>S: GET /q/webauthn/login-options-challenge
    S-->>P: Challenge (+ challenge cookie)
    P->>P: Device signs the challenge (fingerprint / PIN)
    P->>S: POST /api/auth/login (signature)
    S->>DB: Fetch passkey for credential_id, public key
    S->>S: Check signature, challenge, origin, counter
    S->>DB: Store counter + last_used_at, read session_generation
    S-->>P: Session cookie "<user-id>.<generation>"
```

## 3. Every request afterwards

```mermaid
flowchart TD
    R[Request with session cookie] --> C{Cookie decryptable<br/>and not expired?<br/>8 h without activity}
    C -- no --> U[not signed in → 401]
    C -- yes --> A[RoleAugmentor: person from the database]
    A --> E{Person exists and<br/>generation equal?}
    E -- no --> U
    E -- yes --> G[Role + name from the database, not from the cookie]
    G --> Z{@RolesAllowed matches?}
    Z -- no --> F[403]
    Z -- yes --> K{@Confirmed?}
    K -- no --> OK[Action]
    K -- yes --> B{Confirmation &lt; 15 min.<br/>in this browser?}
    B -- yes --> OK
    B -- no --> CR["403 auth.confirmRequired"]
    U --> L[Admin shows the sign-in]
```

That is why everything takes effect immediately: role changed, person removed or signed out everywhere — the next request
notices, no matter what is in the cookie. Endpoints without an access rule are closed (`deny-unannotated-endpoints`, `EndpointAccessTest`).

## 4. Re-confirmation

```mermaid
sequenceDiagram
    actor P as Admin
    participant V as Admin UI (Action.js)
    participant S as core
    P->>V: e.g. invite a person
    V->>S: POST /api/admin/users
    S-->>V: 403 auth.confirmRequired
    V->>P: Dialog "Quick confirmation" („Kurz bestätigen“)
    P->>V: Click "Confirm with passkey" („Mit Passkey bestätigen“) (browser needs the click)
    V->>S: login-options-challenge, then POST /api/auth/confirm (signature)
    S->>S: Check signature — and: does the passkey belong to exactly this person?
    S-->>V: Cookie cayu-confirmed (random value, only /api, 15 min.; rest only in memory)
    V->>S: the same request again
    S-->>V: 201
```

Admin token and tests are never asked (no passkey session). Form recipient: only when it changes
(`FormService.update`), otherwise as `@Confirmed` on the endpoint. Export is a download: the admin UI first asks
`GET /api/auth/confirm`.

## 5. Removing a device and signing out everywhere

```mermaid
flowchart LR
    subgraph before
      D1[Laptop: session .3]
      D2[Phone lost: session .3]
      DB1[(session_generation = 3)]
    end
    X["Remove device" or<br/>"Sign out on all other devices"] --> DB2[(session_generation = 4)]
    X --> N[this browser gets<br/>new cookie .4]
    subgraph after
      L[Laptop: .4 → signed in]
      H[Phone: .3 ≠ 4 → 401]
    end
```

- Remove device („Gerät entfernen“): passkey row gone (signing in with it impossible) **and** generation +1 (open sessions end).
- Removed by yourself: this browser stays signed in. Admin removes someone else's: that person is signed out
  everywhere.
- Your own last device always stays (`passkeys.last`), and so does the last admin with a passkey (`users.lastAdmin`).

## 6. Without a passkey: password + code

Reason (21.11.2026): On Ubuntu, Chrome only offered a USB security key, no QR code for the phone. Without
a stick and without a fingerprint, you could not get in. That is why there is a second way, selectable per person on the
invitation page. Two factors remain: something you know (password) and something you have (phone with app).

```mermaid
sequenceDiagram
    actor P as Person
    participant S as core
    participant DB as Database
    P->>S: GET /api/auth/invite/{token}/totp
    S-->>P: new secret + QR code (SVG, generated in core) — nothing stored yet
    P->>P: App scans the QR code, shows a code every 30 s
    P->>S: POST /api/auth/register-password?token=… {username, password, secret, code}
    S->>S: Code matches the secret? Hash password (PBKDF2, worker thread)
    S->>DB: password_login + 10 recovery_code (only SHA-256), invitation consumed
    S-->>P: Recovery codes (only this one time) + session cookie
```

- **Data:** `password_login` (one row per person, only for those who chose it) and `recovery_code` — separate tables,
  not empty columns in `app_user`. Migration `V2__password_login.sql`, the first after V1: the demo and existing
  installations keep their data.
- **Password:** at least 12 characters, no other rules. PBKDF2-HMAC-SHA256 with 600,000 rounds and salt, from Java
  itself (`PasswordHashing`). An unknown name takes just as long as a wrong password.
- **Code:** TOTP according to RFC 6238 (`Totp`); the code before and after also counts; each code only once
  (`last_totp_step`). Instead of the code, a recovery code works, which is deleted afterwards.
- **Slowing down guessing:** `SignInLimiter`, 10 attempts per username and 30 per sender in 15 minutes, otherwise 429.
- **Slowing down load:** `AuthRequestLimiter`, 300 requests per sender in 10 minutes (private networks such as LAN and VPN excepted) to `/api/auth/*` (except status, me, check) and
  `/q/webauthn/*`, otherwise 429 — before any work is done (#29).
  Every cause of failure gives the same answer `auth.signInFailed`.
- **Confirming:** Anyone with password + code confirms dangerous actions with the app code (`POST /api/auth/confirm-code`),
  otherwise as with the passkey.
- **Later, changed, removed (ticket #4):** In "My sign-in" („Meine Anmeldung“) the person sets up password + code
  themselves or again (new password, new phone; `GET /api/admin/account/totp`, `POST /api/admin/account/password-login`)
  and removes them (`DELETE …/password-login`), each with confirmation. Removing works only while a passkey is left
  (`auth.passwordLast`). Setting up again or removing ends the sessions on other devices, this browser stays signed in.
  New recovery codes are there too.
- **Phone gone and no recovery code left:** The admin sends a new invitation link. With it the person sets up
  both again, and all their sessions end.
- **Last admin:** counts every person who can sign in, with a passkey or with password + code.
- The app secret is stored in plain text in the database (the server must be able to read it). Whoever has the database
  has everything anyway.

## 7. Ways to sign in

- **Where:** Admin → Users, card "Ways to sign in". Admins only, with re-confirmation
  (`GET`/`PUT /api/admin/sign-in/ways`, `{ "password": …, "oidc": … }`). A passkey always works (the owner needs one),
  the two switches password + code and login (OIDC) combine freely. Default: both on. The switch for the login only
  shows while a login is set up.
- **Password + code off:** core refuses it everywhere with `403 auth.passwordOff`: signing in
  (`/api/auth/password-login`), confirming with an app or recovery code (`/api/auth/confirm-code`), setting it up with an
  invitation (`/api/auth/invite/{token}/totp`, `/api/auth/register-password`) and in "Meine Anmeldung"
  (`/api/admin/account/totp`, `POST /api/admin/account/password-login`). It is checked first, before name, password or
  invitation: the answer says nothing about whether a name exists.
- **Login off:** counts as "not set up" (`OidcSettingsService.active()` empty): no button, no connecting, no confirming
  with it, the way to the provider does not start.
- **Switching off** only works when every person without a passkey keeps a way in (password + code or the login, staying
  on). Otherwise `409 auth.signInWaysBlocked`, the names in `details.names` (two queries). So nobody locks themselves out.
- **Stored logins stay:** password + code and connections with the login are not deleted. Switched on, they work again.
- **Sign-in page:** `GET /api/auth/status` says `passwordSignIn` and `oidc` (name of the login, empty while off); the
  sign-in page, the invitation page, the confirmation dialog and "Meine Anmeldung" follow it.
- **Storage:** setting `signInWays` in `site_setting` (only present while something is off). V12 took over the former
  switch `passkeyOnly`: on meant password off, login on. Belongs to the installation: not in an export, not in website
  templates. Changes are logged (`Log.infof`) and audited (`SiteSetting`).
