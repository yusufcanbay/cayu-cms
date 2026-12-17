# Sicherheit

## Eine Lücke melden

Bitte melden Sie Sicherheitslücken **nicht** als öffentliches Issue, sondern per E-Mail an
**security@cayu.de**.

Hilfreich sind:

- was betroffen ist (Website, Verwaltung, Installation, Update …) und welche Version bzw. welcher Commit,
- die Schritte, mit denen sich die Lücke zeigen lässt,
- was ein Angreifer damit erreichen könnte.

Sie bekommen innerhalb von 7 Tagen eine Antwort. Wir beheben die Lücke so schnell wie möglich und veröffentlichen
sie erst, wenn ein Update bereitsteht. Auf Wunsch nennen wir Sie dabei als Finder.

## Unterstützte Versionen

Bis zum ersten Release wird nur der aktuelle Stand von `main` gepflegt.

## Wie CaYu Sicherheit angeht

- Die öffentliche Website besteht nur aus statischen Dateien. Öffentlich angenommen werden nur zwei Dinge, beide
  geprüft und begrenzt: Formulare (nichts gespeichert, nur weitergeleitet) und die Anmeldung zu Terminen
  (Bestätigung per Mail, gespeichert bis zur eingestellten Löschfrist).
- Die Verwaltung ist getrennt und lässt sich auf private Netze beschränken; Anmeldung mit Passkey, Passwort mit
  App-Code oder dem Login der Schule bzw. Firma (OpenID Connect). Wichtige Änderungen verlangen eine erneute
  Bestätigung.
- Adressen, die CaYu selbst aufruft (Webhooks, der Login aus der Verwaltung), müssen https haben und dürfen nicht
  ins eigene Netz zeigen. Bekannte Restlücke: Ein Name, der nach der Prüfung auf eine andere Adresse umgestellt
  wird (DNS-Rebinding), wird nicht noch einmal geprüft. Das kann nur eine Admin-Person ausnutzen, und die Antworten
  sieht sie nicht.
- Keine Fremd-Plugins, kein Upload ausführbarer Dateien; SVG-Logos werden beim Hochladen gesäubert.

Details: [project_md/architecture.md](project_md/architecture.md)
