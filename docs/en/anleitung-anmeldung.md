> English translation of [project_md/anleitung-anmeldung.md](../../project_md/anleitung-anmeldung.md). The German original is authoritative.

# How to set up your sign-in to CaYu

You sign in to CaYu with a passkey. This is a key that lives on your device and
only works together with your fingerprint, your face or your device PIN. Nobody can guess it,
and it does not work on a fake website.

## The first step

You receive an invitation link from the admin of your organization. It is valid for 7 days and only once.

1. Open the link on the device you want to work with.
2. Click "Set up passkey" („Passkey einrichten“).
3. Confirm with fingerprint, face or PIN.

You are then signed in. Next time, click "Sign in with passkey" („Mit Passkey anmelden“).

## My computer has no fingerprint reader

That is no problem. There are three ways.

Windows PIN: Every computer with Windows 10 or 11 can do this. Windows asks for a PIN during setup if there
is none yet. The PIN only works on this one computer. Someone who knows it but is not sitting at your computer cannot
do anything with it.

With your phone: During setup, choose "other device" or "phone". The browser shows a QR code. Scan
it with your phone's camera and confirm there. The passkey then lives on the phone. The computer needs
Bluetooth for this. Almost all laptops have it, some older office PCs do not.

Security key: This is a small USB stick, for example a YubiKey (about 25 to 60 euros). You plug it
in and confirm with its PIN. Good for computers without Bluetooth.

## No passkey works, for example on Linux

Some computers only offer a USB security key. Then there is a second way: password and code.

1. On the invitation page, click "Set up password and code" („Passwort und Code einrichten“).
2. Choose a username and a password with at least 12 characters. A whole sentence is good.
3. Open an authenticator app on your phone, for example Google Authenticator, Microsoft Authenticator
   or FreeOTP. Scan the QR code with it.
4. Type in the code the app shows and click "Set up" („Einrichten“).
5. CaYu shows you 10 recovery codes. Write them down or print them. If your phone is ever not at hand,
   use one of them instead of the app code. Each is valid only once.

Next time, click "Sign in with password and code" („Mit Passwort und Code anmelden“). New password or new phone: ask
your admin for a new invitation link.

## At a shared computer, for example in the school office

Do not create the passkey on the shared computer, but on your phone or a security key.
That way nobody else can sign in as you at this computer.

## Setting up a second device

We recommend two devices, for example a laptop and a phone. If one gets lost, you can still get in.

1. Click your name at the top right and then "My sign-in" („Meine Anmeldung“).
2. Click "Add device" („Gerät hinzufügen“).
3. CaYu asks once for your existing passkey. Then the browser asks where the new passkey should be stored.

## A device is lost

Go to "My sign-in" and remove the lost device. Nobody can then get in with the passkey on it.
If someone was still signed in on the device, that session ends immediately. On your other devices, sign in
once again. You cannot remove your last device, otherwise you yourself could no longer get in.

Were you signed in at someone else's computer and forgot to sign out? In "My sign-in", click
"Sign out on all other devices" („Auf allen anderen Geräten abmelden“). Where you are right now, you stay signed in.

Do you no longer have another device? Then ask your admin. Under "Users" („Benutzer“) they can remove the lost
device and send you a new invitation link.

If the only admin is locked out, the person who looks after the server can help. They can create a
recovery link on the server (`scripts/docker.sh recovery "Name"`).

## Signing in with the login of your school or company

If your school, municipality or company already has a shared login (e.g. Keycloak, Microsoft Entra, Nextcloud, anything
with OpenID Connect), people can use it for CaYu too. An admin enters it under "Users" in the card "Set up login"
(„Login einrichten“): address of the login, client ID, secret and the name the button shows. "Check connection" tells
beforehand whether CaYu reaches the login. In the login itself allow `https://<your domain>/api/auth/oidc/*` as redirect
address.

The sign-in page then shows a button "Sign in with …". CaYu still decides who may enter: a person connects their login
once, through the invitation link ("Connect with …") or later in "My sign-in". Someone who is in the login but not
invited does not get in. The owner always needs a passkey, so the website does not depend on someone else's login.
Disconnecting only works while another way to sign in remains. Confirming important changes then also works through the
login (it asks for the password again).

## The owner of the website

Whoever set CaYu up is the **owner** (marked "Owner" under "Users"). Other admins cannot remove the owner, take the
admin role away, or set up or remove devices for them. So nobody you invited can push you out of your own website.

Only the owner can hand it over: under "Users", at another admin, "Hand over owner". That person must already be able to
sign in. If the owner can no longer be reached, the person who looks after the server makes an admin the owner:
`scripts/docker.sh owner "Name"`.

## Areas: limiting the editorial team to parts of the website

By default a person of the editorial team may change every page. Under "Users" they can be limited to **areas** (button
"Whole website" next to the role): an area is a menu item with all its sub-items, for example "Parents' association".
The person then sees and changes only these pages. They add new pages only there, below a page of their area in the
menu. They see all images and files and can upload new ones, but change or delete only their own. Menu and settings stay
closed to them. Nothing ticked means the whole website again.

## Why CaYu sometimes asks for the passkey again

For a few especially important changes, CaYu asks for your passkey again, even if you are already signed
in. These are: inviting or removing people, changing roles, adding or removing devices, exporting the
whole website, the mail server, access to the AI check, and where a form's responses go.

That way nobody who sits briefly at your unlocked computer can change these things. After confirming, CaYu does not
ask again for 15 minutes. Editing and publishing pages always works without this question.
