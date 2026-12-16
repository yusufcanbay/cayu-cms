# So richten Sie Ihre Anmeldung bei CaYu ein

Sie melden sich bei CaYu mit einem Passkey an. Das ist ein Schlüssel, der auf Ihrem Gerät liegt und
nur zusammen mit Ihrem Fingerabdruck, Ihrem Gesicht oder Ihrer Geräte-PIN funktioniert. Niemand kann ihn erraten,
und auf einer falschen Internetseite funktioniert er nicht.

## Der erste Schritt

Sie bekommen von der Admin-Person Ihrer Einrichtung einen Einladungslink. Er gilt 7 Tage und nur einmal.

1. Öffnen Sie den Link auf dem Gerät, mit dem Sie arbeiten wollen.
2. Klicken Sie auf „Passkey einrichten“.
3. Bestätigen Sie mit Fingerabdruck, Gesicht oder PIN.

Danach sind Sie angemeldet. Beim nächsten Mal klicken Sie auf „Mit Passkey anmelden“.

## Mein Rechner hat keinen Fingerabdruck

Das ist kein Problem. Es gibt drei Wege.

Windows-PIN: Jeder Rechner mit Windows 10 oder 11 kann das. Windows fragt beim Einrichten nach einer PIN, falls noch
keine da ist. Die PIN gilt nur auf diesem einen Rechner. Wer sie kennt, aber nicht an Ihrem Rechner sitzt, kann
damit nichts anfangen.

Mit dem Handy: Wählen Sie beim Einrichten „anderes Gerät“ oder „Handy“. Der Browser zeigt einen QR-Code. Scannen Sie
ihn mit der Kamera Ihres Handys und bestätigen Sie dort. Der Passkey liegt dann auf dem Handy. Der Rechner braucht
dafür Bluetooth. Fast alle Laptops haben das, manche ältere Büro-PCs nicht.

Sicherheitsschlüssel: Das ist ein kleiner USB-Stick, zum Beispiel ein YubiKey (etwa 25 bis 60 Euro). Sie stecken ihn
ein und bestätigen mit seiner PIN. Gut für Rechner ohne Bluetooth.

## Es geht kein Passkey, zum Beispiel unter Linux

Manche Rechner bieten nur einen USB-Sicherheitsschlüssel an. Dann gibt es einen zweiten Weg: Passwort und Code.

1. Klicken Sie auf der Einladungsseite auf „Passwort und Code einrichten“.
2. Wählen Sie einen Anmeldenamen und ein Passwort mit mindestens 12 Zeichen. Ein ganzer Satz ist gut.
3. Öffnen Sie auf Ihrem Handy eine Authenticator-App, zum Beispiel Google Authenticator, Microsoft Authenticator
   oder FreeOTP. Scannen Sie damit den QR-Code.
4. Tippen Sie den Code ein, den die App zeigt, und klicken Sie auf „Einrichten“.
5. CaYu zeigt Ihnen 10 Notfall-Codes. Schreiben Sie sie auf oder drucken Sie sie aus. Ist das Handy einmal nicht da,
   nehmen Sie einen davon statt des App-Codes. Jeder gilt nur einmal.

Beim nächsten Mal klicken Sie auf „Mit Passwort und Code anmelden“. Neues Passwort oder neues Handy: Bitten Sie
Ihre Admin-Person um einen neuen Einladungslink.

## Am gemeinsamen Rechner, zum Beispiel im Sekretariat

Legen Sie den Passkey nicht auf dem gemeinsamen Rechner an, sondern auf Ihrem Handy oder einem Sicherheitsschlüssel.
So kann sich niemand anderes an diesem Rechner als Sie anmelden.

## Ein zweites Gerät einrichten

Wir empfehlen zwei Geräte, zum Beispiel Laptop und Handy. Geht eines verloren, kommen Sie trotzdem hinein.

1. Klicken Sie oben rechts auf Ihren Namen und dann auf „Meine Anmeldung“.
2. Klicken Sie auf „Gerät hinzufügen“.
3. CaYu fragt einmal nach Ihrem bisherigen Passkey. Danach fragt der Browser, wo der neue Passkey liegen soll.

## Ein Gerät ist verloren

Gehen Sie auf „Meine Anmeldung“ und entfernen Sie das verlorene Gerät. Mit dem Passkey darauf kommt dann niemand mehr
hinein. War auf dem Gerät noch jemand angemeldet, ist diese Anmeldung sofort beendet. Auf Ihren anderen Geräten melden
Sie sich einmal neu an. Ihr letztes Gerät können Sie nicht entfernen, sonst kämen Sie selbst nicht mehr hinein.

Waren Sie an einem fremden Rechner angemeldet und haben vergessen, sich abzumelden? Klicken Sie in „Meine Anmeldung“
auf „Auf allen anderen Geräten abmelden“. Dort, wo Sie gerade sind, bleiben Sie angemeldet.

Haben Sie kein anderes Gerät mehr? Dann bitten Sie Ihre Admin-Person. Sie kann unter „Benutzer“ das verlorene Gerät
entfernen und Ihnen einen neuen Einladungslink schicken.

Ist die einzige Admin-Person ausgesperrt, hilft die Person, die den Server betreut. Sie kann auf dem Server einen
Notfall-Link erzeugen (`scripts/docker.sh recovery "Name"`).

## Mit dem Login der Schule oder Firma anmelden

Hat Ihre Schule, Gemeinde oder Firma schon einen gemeinsamen Login (z. B. Keycloak, Microsoft Entra, Nextcloud, alles
mit OpenID Connect), können sich die Leute damit auch bei CaYu anmelden. Eine Admin-Person trägt ihn unter „Benutzer“
in der Karte „Login einrichten“ ein: Adresse des Logins, Client-ID, Geheimnis und den Namen, den der Knopf zeigt. „Verbindung
prüfen“ sagt vorher, ob CaYu den Login erreicht. Beim Login selbst als Rücksprung-Adresse
`https://<Ihre Domain>/api/auth/oidc/*` erlauben.

Danach zeigt die Anmeldung einen Knopf „Mit … anmelden“. Wer darf, bestimmt weiter CaYu: Eine Person verbindet ihren
Login einmal, über den Einladungs-Link („Mit … verbinden“) oder später in „Meine Anmeldung“. Wer im Login steht, aber
nicht eingeladen ist, kommt nicht hinein. Der Inhaber braucht immer einen Passkey, damit die Website nicht am fremden
Login hängt. Trennen geht nur, solange ein anderer Anmeldeweg bleibt. Die erneute Bestätigung bei wichtigen Änderungen
geht dann auch über den Login (er fragt noch einmal nach dem Passwort).

## Der Inhaber der Website

Wer CaYu eingerichtet hat, ist **Inhaber** (unter „Benutzer“ mit dem Zeichen „Inhaber“). Andere Admin-Personen können
den Inhaber nicht entfernen, ihm die Rolle Admin nicht nehmen, keine Geräte für ihn einrichten oder entfernen. So kann
niemand, den Sie eingeladen haben, Sie aus Ihrer eigenen Website drängen.

Übergeben kann nur der Inhaber selbst: unter „Benutzer“ bei einer anderen Admin-Person auf „Inhaber übergeben“. Diese
Person muss sich schon anmelden können. Ist der Inhaber nicht mehr erreichbar, macht die Person, die den Server betreut,
eine Admin-Person zum Inhaber: `scripts/docker.sh owner "Name"`.

## Bereiche: die Redaktion auf Teile der Website begrenzen

Eine Person der Redaktion darf ab Werk alle Seiten ändern. Unter „Benutzer“ lässt sie sich auf **Bereiche** begrenzen
(Knopf „Ganze Website“ neben der Rolle): Ein Bereich ist ein Menüpunkt mit allen seinen Unterpunkten, zum Beispiel
„Förderverein“. Die Person sieht und ändert dann nur diese Seiten. Neue Seiten legt sie nur dort an, sie kommen im Menü
unter eine Seite ihres Bereichs. Bilder und Dateien sieht sie alle und kann neue hochladen, ändern oder löschen kann sie
nur ihre eigenen. Menü und Einstellungen bleiben ihr verschlossen. Nichts angekreuzt heißt wieder: die ganze Website.

## Warum CaYu manchmal noch einmal nach dem Passkey fragt

Bei wenigen, besonders wichtigen Änderungen fragt CaYu noch einmal nach Ihrem Passkey, auch wenn Sie schon angemeldet
sind. Das sind: Personen einladen oder entfernen, Rollen ändern, Geräte hinzufügen oder entfernen, den Export der
ganzen Website, den Mail-Server, den Zugang zur KI-Prüfung und wohin die Antworten eines Formulars gehen.

So kann niemand diese Dinge ändern, der nur kurz an Ihrem offenen Rechner sitzt. Nach der Bestätigung fragt CaYu 15
Minuten lang nicht mehr. Seiten bearbeiten und veröffentlichen geht immer ohne diese Frage.
