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

- Die öffentliche Website besteht nur aus statischen Dateien; der einzige öffentliche Endpunkt nimmt Formulare an
  (geprüft, begrenzt, nichts gespeichert).
- Die Verwaltung ist getrennt und lässt sich auf private Netze beschränken; Anmeldung mit Passkey oder Passwort mit
  App-Code.
- Keine Fremd-Plugins, kein Upload ausführbarer Dateien.

Details: [project_md/architecture.md](project_md/architecture.md)
