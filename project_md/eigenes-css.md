# Eigenes CSS (für Fachleute)

Mit eigenem CSS lässt sich das Aussehen der Website über das hinaus ändern, was unter „Design“ zur Auswahl steht. Das ist
für Agenturen, Schul-IT und alle gedacht, die CSS kennen. Wer nur Farben, Schrift oder Ecken ändern will, braucht es nicht:
Das geht unter „Design“ und bleibt dort geprüft barrierefrei.

## So funktioniert es

- Verwaltung → Design → „Eigenes CSS bearbeiten“. Nur Admin-Personen sehen die Seite.
- Links steht das Feld, rechts die Vorschau. „Vorschau aktualisieren“ zeigt das CSS in der Vorschau, ohne es zu speichern.
  Gespeichert wird erst mit „Speichern“; danach wird die Website neu geschrieben.
- „Eigenes CSS verwenden“ schaltet es an und aus. Ausgeschaltet bleibt der Text gespeichert, die Website sieht dann wieder
  normal aus. Das hilft bei der Fehlersuche.
- Die Website lädt das CSS als eigene Datei `/assets/custom.css` nach allen anderen Stilen. Bei gleich starken Regeln
  gewinnt also Ihre.
- Die Verwaltung selbst ändert es nicht.
- Der Export der Website (Einstellungen → Daten exportieren) nimmt es mit. Website-Vorlagen nehmen es nicht mit.

## Was nicht geht

Beim Speichern prüft CaYu:

- höchstens 20 KB,
- kein `url(`, `image-set(`, `@import`, `@font-face`, `expression(`,
- keine unsichtbaren Steuerzeichen.

Bei einem Fehler nennt die Meldung die Zeile und springt dorthin. Der Grund: Die Website lädt nichts von anderen
Adressen, keine Bilder, keine Schriften, keine fremden Stile (Content-Security-Policy, Datenschutz ab Werk). Sie können die
Schriften nutzen, die CaYu mitbringt (unter „Design“ wählen), und alle Farben und Maße.

Neue HTML-Elemente lassen sich mit CSS nicht anlegen. Ausblenden, verschieben und umfärben geht; kurze Texte höchstens
über `::before` und `::after`.

## Farben, Ecken und Schrift über Tokens

Am einfachsten und sichersten ändern Sie die Werte, auf denen alle Bausteine aufbauen, statt jeden Baustein einzeln.
Dann passt alles zusammen, auch Knöpfe, Links und Formulare.

```css
:root {
    --md-sys-color-primary: #0b5d3b;
    --md-sys-color-on-primary: #ffffff;
}
```

Die wichtigsten Tokens:

| Token | Wofür |
|---|---|
| `--md-sys-color-primary`, `--md-sys-color-on-primary` | Hauptfarbe (Knöpfe, Links) und die Schrift darauf |
| `--md-sys-color-primary-container`, `--md-sys-color-on-primary-container` | helle Flächen in der Hauptfarbe |
| `--md-sys-color-secondary-container`, `--md-sys-color-tertiary-container` | Akzentflächen (Kacheln, Hero) |
| `--md-sys-color-surface`, `--md-sys-color-on-surface` | Hintergrund der Seite und Text |
| `--md-sys-color-surface-container` | Flächen von Karten und Kästen |
| `--md-sys-color-outline`, `--md-sys-color-outline-variant` | Linien und Rahmen |
| `--md-sys-shape-corner-small` … `--md-sys-shape-corner-extra-large` | Rundung der Ecken |
| `--md-ref-typeface-plain` | Schrift (nur Schriften, die CaYu mitbringt) |

Ecken und Schrift setzt CaYu als Klasse an `<html>` (z. B. `cayu-corners-soft`). Damit Ihre Werte gewinnen, schreiben Sie
`html[class]` statt `:root`:

```css
html[class] {
    --md-sys-shape-corner-medium: 0;
    --md-sys-shape-corner-large: 0;
}
```

Wählen Besucher in ihrem System „mehr Kontrast“, nimmt CaYu stärkere Farben. Eigene Farben überschreiben auch diese. Wenn
Sie das nicht wollen, setzen Sie Ihre Farben nur für den normalen Fall:

```css
@media (prefers-contrast: no-preference) {
    :root { --md-sys-color-primary: #0b5d3b; }
}
```

## Stabile Klassen

Diese Klassen sagen wir zu. Ändert sich eine, steht es im CHANGELOG. Andere Klassen, die Sie im Browser finden, können sich
mit einem Update ändern. Ein Test prüft, dass es jede Klasse dieser Liste im Stil gibt (`CustomCssGuideTest`).

Aufbau der Seite:

| Klasse | Was |
|---|---|
| `cayu-header` | Kopf der Website mit Name oder Logo und Menü |
| `cayu-header__brand`, `cayu-header__logo`, `cayu-header__name` | Name und Logo im Kopf |
| `cayu-nav`, `cayu-nav__list`, `cayu-nav__item`, `cayu-nav__link` | Hauptmenü |
| `cayu-languages` | Auswahl der Sprache |
| `cayu-contact-bar` | Leiste mit Telefon und Adresse (wenn unter Design an) |
| `cayu-breadcrumbs` | Pfad über dem Titel |
| `cayu-main` | Inhalt der Seite |
| `cayu-container` | begrenzt die Breite des Inhalts |
| `cayu-page-title` | Titel der Seite |
| `cayu-footer` | Fußzeile |

Bausteine:

| Klasse | Baustein |
|---|---|
| `cayu-block` | jeder Baustein (außer Hero und Trennlinie) |
| `cayu-hero`, `cayu-hero__backdrop` | Hero (großes Bild oben) |
| `cayu-heading` | Überschrift eines Bausteins |
| `cayu-text` | Text |
| `cayu-button`, `cayu-button__label` | Knopf |
| `cayu-card`, `cayu-card__image`, `cayu-card__link` | Kacheln |
| `cayu-image`, `cayu-image__caption` | Bild |
| `cayu-gallery` | Galerie |
| `cayu-faq`, `cayu-faq__item`, `cayu-faq__answer` | Fragen und Antworten |
| `cayu-quote`, `cayu-quote__author` | Zitat |
| `cayu-team` | Team |
| `cayu-contact` | Kontakt-Box |
| `cayu-hours` | Öffnungszeiten |
| `cayu-map` | Karte |
| `cayu-form` | Formular |
| `cayu-events` | Termine |
| `cayu-post` | Beitrag in „Neueste Beiträge“ |
| `cayu-logos` | Logos |
| `cayu-donation` | Spenden |
| `cayu-pinboard`, `cayu-pinboard__note` | Pinnwand |
| `cayu-video` | Video |
| `cayu-divider__line` | Trennlinie |

## Beispiele

Kopf in eigener Farbe:

```css
.cayu-header {
    background: var(--md-sys-color-primary);
    color: var(--md-sys-color-on-primary);
}
.cayu-header .cayu-nav__link { color: inherit; }
```

Mehr Abstand zwischen den Bausteinen:

```css
.cayu-main .cayu-block { margin-block: 3rem; }
```

Kacheln mit Rahmen statt farbiger Fläche:

```css
.cayu-card {
    background: var(--md-sys-color-surface);
    border: 1px solid var(--md-sys-color-outline-variant);
}
```

Pfad über dem Titel ausblenden:

```css
.cayu-breadcrumbs { display: none; }
```

Fragen und Antworten mit Linie links:

```css
.cayu-faq__answer {
    border-inline-start: 4px solid var(--md-sys-color-primary);
    padding-inline-start: 1rem;
}
```

## Barrierefreiheit

Die Seite „Eigenes CSS“ prüft die Vorschau mit Ihrem CSS, jedes Mal nach „Vorschau aktualisieren“. Geprüft wird mit
axe-core nach WCAG 2.2 AA (dasselbe Werkzeug wie in den Tests von CaYu): Kontrast der Schrift, Aufbau, Beschriftungen,
versteckte Inhalte. Gezeigt wird nur, was Ihr CSS neu dazubringt, mit der Stelle als Selektor und beim Kontrast mit den
Zahlen. Geprüft wird die Seite in der Vorschau. Die Prüfung gibt Hinweise, sie hält das Speichern nicht auf.

Alle Seiten auf einmal prüfen Sie unter **Barrierefreiheit**: Ist eigenes CSS eingeschaltet, steht dort die Karte „Eigenes
CSS“ mit „Alle Seiten mit eigenem CSS prüfen“. Jede Seite wird im Browser ohne und mit Ihrem gespeicherten CSS geprüft
(etwa eine Sekunde je Seite), das Ergebnis steht je Seite darunter. Die übrige Prüfung dort liest nur die Inhalte und
sieht keine Farben, deshalb gibt es diese Karte.

Nicht alles lässt sich automatisch prüfen. Das bleibt Ihre Aufgabe:

- Kontrast von Bedienelementen und Rahmen mindestens 3:1 (WCAG 2.1, 1.4.11); den Kontrast der Schrift (1.4.3) prüft CaYu.
- Den Fokus-Rahmen nie entfernen (`outline: none` nur, wenn ein gleich deutlicher Ersatz da ist).
  Bekommt eine Fläche eine kräftige oder dunkle Farbe, dort auch die Farbe des Rahmens setzen: `--pf-focus-ring: 3px solid …`.
- „Bewegung reduzieren“ respektieren: neue Animationen nur in `@media (prefers-reduced-motion: no-preference)`.
- Text muss sich auf 200 % vergrößern lassen, ohne dass etwas abgeschnitten wird; feste Höhen vermeiden.
- Hilfsmittel für den Rest: der Kontrast-Rechner von WebAIM, die Tastatur (Tab durch die Seite) und der Zoom des Browsers.
