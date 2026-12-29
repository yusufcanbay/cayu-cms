# Own CSS (for experts)

Own CSS changes the look of the website beyond what "Design" offers. It is meant for agencies, school IT and anyone who
knows CSS. To change only colours, font or corners you do not need it: that is done under "Design" and stays checked for
accessibility there.

## How it works

- Admin → Design → "Edit own CSS". Only admins see the page.
- The field is on the left, the preview on the right. "Update preview" shows the CSS in the preview without saving it.
  It is saved only with "Save"; then the website is written again.
- "Use own CSS" switches it on and off. Switched off, the text stays saved and the website looks as usual again. This
  helps when looking for a mistake.
- The website loads the CSS as a file of its own, `/assets/custom.css`, after all other stylesheets. With rules of equal
  weight, yours wins.
- The admin itself is not changed.
- The export of the website (Settings → Export data) takes it along. Website templates do not.

## What is not possible

When saving, CaYu checks:

- at most 20 KB,
- no `url(`, `image-set(`, `@import`, `@font-face`, `expression(`,
- no invisible control characters.

An error names the line and jumps there. The reason: the website loads nothing from other addresses, no pictures, no
fonts, no other stylesheets (Content-Security-Policy, privacy by default). You can use the fonts CaYu brings (chosen under
"Design") and all colours and sizes.

CSS cannot add new HTML elements. Hiding, moving and recolouring work; short texts at most with `::before` and `::after`.

## Colours, corners and font through tokens

The easiest and safest way is to change the values all blocks are built on instead of each block. Then everything fits
together, buttons, links and forms too.

```css
:root {
    --md-sys-color-primary: #0b5d3b;
    --md-sys-color-on-primary: #ffffff;
}
```

The most important tokens:

| Token | What for |
|---|---|
| `--md-sys-color-primary`, `--md-sys-color-on-primary` | main colour (buttons, links) and the text on it |
| `--md-sys-color-primary-container`, `--md-sys-color-on-primary-container` | light areas in the main colour |
| `--md-sys-color-secondary-container`, `--md-sys-color-tertiary-container` | accent areas (tiles, hero) |
| `--md-sys-color-surface`, `--md-sys-color-on-surface` | page background and text |
| `--md-sys-color-surface-container` | areas of cards and boxes |
| `--md-sys-color-outline`, `--md-sys-color-outline-variant` | lines and borders |
| `--md-sys-shape-corner-small` … `--md-sys-shape-corner-extra-large` | rounding of corners |
| `--md-ref-typeface-plain` | font (only fonts CaYu brings) |

CaYu sets corners and font as a class on `<html>` (e.g. `cayu-corners-soft`). For your values to win, write `html[class]`
instead of `:root`:

```css
html[class] {
    --md-sys-shape-corner-medium: 0;
    --md-sys-shape-corner-large: 0;
}
```

When visitors choose "more contrast" in their system, CaYu takes stronger colours. Own colours override these too. If you
do not want that, set your colours only for the normal case:

```css
@media (prefers-contrast: no-preference) {
    :root { --md-sys-color-primary: #0b5d3b; }
}
```

## Stable classes

We promise these classes. If one changes, the CHANGELOG says so. Other classes you find in the browser may change with an
update. A test checks that every class of this list exists in the theme (`CustomCssGuideTest`).

Structure of the page:

| Class | What |
|---|---|
| `cayu-header` | header of the website with name or logo and menu |
| `cayu-header__brand`, `cayu-header__logo`, `cayu-header__name` | name and logo in the header |
| `cayu-nav`, `cayu-nav__list`, `cayu-nav__item`, `cayu-nav__link` | main menu |
| `cayu-languages` | choice of language |
| `cayu-contact-bar` | bar with phone and address (when switched on under Design) |
| `cayu-breadcrumbs` | path above the title |
| `cayu-main` | content of the page |
| `cayu-container` | limits the width of the content |
| `cayu-page-title` | title of the page |
| `cayu-footer` | footer |

Blocks:

| Class | Block |
|---|---|
| `cayu-block` | every block (except hero and divider) |
| `cayu-hero`, `cayu-hero__backdrop` | hero (large picture at the top) |
| `cayu-heading` | heading of a block |
| `cayu-text` | text |
| `cayu-button`, `cayu-button__label` | button |
| `cayu-card`, `cayu-card__image`, `cayu-card__link` | tiles |
| `cayu-image`, `cayu-image__caption` | image |
| `cayu-gallery` | gallery |
| `cayu-faq`, `cayu-faq__item`, `cayu-faq__answer` | questions and answers |
| `cayu-quote`, `cayu-quote__author` | quote |
| `cayu-team` | team |
| `cayu-contact` | contact box |
| `cayu-hours` | opening hours |
| `cayu-map` | map |
| `cayu-form` | form |
| `cayu-events` | dates |
| `cayu-post` | post in "Latest posts" |
| `cayu-logos` | logos |
| `cayu-donation` | donations |
| `cayu-pinboard`, `cayu-pinboard__note` | pinboard |
| `cayu-video` | video |
| `cayu-divider__line` | divider |

## Examples

Header in its own colour:

```css
.cayu-header {
    background: var(--md-sys-color-primary);
    color: var(--md-sys-color-on-primary);
}
.cayu-header .cayu-nav__link { color: inherit; }
```

More space between the blocks:

```css
.cayu-main .cayu-block { margin-block: 3rem; }
```

Tiles with a border instead of a coloured area:

```css
.cayu-card {
    background: var(--md-sys-color-surface);
    border: 1px solid var(--md-sys-color-outline-variant);
}
```

Hide the path above the title:

```css
.cayu-breadcrumbs { display: none; }
```

Questions and answers with a line on the left:

```css
.cayu-faq__answer {
    border-inline-start: 4px solid var(--md-sys-color-primary);
    padding-inline-start: 1rem;
}
```

## Accessibility

The page "Own CSS" checks the preview with your CSS, each time after "Update preview". It checks with axe-core against
WCAG 2.2 AA (the same tool as in the tests of CaYu): contrast of text, structure, labels, hidden content. Only what your
CSS adds is shown, with the place as a selector and, for contrast, the numbers. The page in the preview is checked. The check gives hints, it does not stop saving.

Check all pages at once under **Accessibility**: while own CSS is switched on, the card "Own CSS" there has "Check all
pages with own CSS". Every page is checked in the browser without and with your saved CSS (about a second per page), the
result is listed per page below. The rest of the check there reads only the content and sees no colours, hence this card.

Not everything can be checked automatically. This stays your task:

- Contrast of controls and borders at least 3:1 (WCAG 2.1, 1.4.11); the contrast of text (1.4.3) is checked by CaYu.
- Never remove the focus ring (`outline: none` only with an equally clear replacement).
  When an area gets a strong or dark colour, set the colour of the ring there too: `--pf-focus-ring: 3px solid …`.
- Respect "reduce motion": new animations only inside `@media (prefers-reduced-motion: no-preference)`.
- Text must be enlargeable to 200 % without anything cut off; avoid fixed heights.
- Tools for the rest: the WebAIM contrast checker, the keyboard (Tab through the page) and the browser's zoom.
