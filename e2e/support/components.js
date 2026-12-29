/*
 * One page with every component of the core — each with its texts and media, components with a background in
 * every background. Used for accessibility and "nothing from other servers" over all components and all palettes.
 */
import { createForm, createPageWith, deleteForm, deleteMedia, deletePage, publishPage, uniqueSlug, uploadMedia } from './api.js';
import { png } from './images.js';
import { phoneMp4, vtt } from './videos.js';
import { adminToken } from './token.js';

const BASE = process.env.E2E_URL ?? 'http://localhost:8480';
const de = (text) => ({ de: text });
/** The day in that many days, as {@code 2026-11-09}. */
const inDays = (days) => new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10);

/** Blocks per component type; a component missing here makes the tests fail until it is added. */
function samples({ image, video, captions, form }) {
    const card = (title) => ({ title: de(title), text: de('Kurz erklärt, was Sie erwartet.'), image, link: '/kontakt/' });
    const member = (name) => ({ name, role: de('Fachärztin'), text: de('Seit 2010 in der Praxis.'), image });
    return {
        'hero': [
            { data: { heading: de('Willkommen in der Praxis'), text: de('Wir sind für Sie da.'), image, alt: de('Empfang der Praxis'),
                buttonLabel: de('Termin vereinbaren'), buttonLink: '/kontakt/' }, options: { background: 'primary' } },
            { data: { heading: de('Hero auf hellem Grund'), text: de('Zweite Variante.'), buttonLabel: de('Mehr'),
                buttonLink: '/kontakt/' }, options: { background: 'surface', align: 'center' } },
            // text over the photo: the theme's scrim keeps it readable whatever the photo
            { data: { heading: de('Hero mit Hintergrundbild'), text: de('Dritte Variante.'), image, alt: de('Wartezimmer'),
                buttonLabel: de('Anrufen'), buttonLink: 'tel:+49301234' }, options: { imageStyle: 'cover' } },
        ],
        'heading': [{ data: { text: de('Zwischenüberschrift'), level: 2 } }],
        'text': [{ data: { text: de('<p>Ein Absatz mit <strong>fettem</strong> Text und einem <a href="/kontakt/">Link</a>.</p><ul><li>Eins</li><li>Zwei</li></ul>') } }],
        'button': [
            { data: { label: de('Primärer Knopf'), link: '/kontakt/', icon: 'mail' }, options: { style: 'primary' } },
            { data: { label: de('Sekundärer Knopf'), link: '/kontakt/' }, options: { style: 'secondary', align: 'center' } },
        ],
        'image': [{ data: { image, alt: de('Wartezimmer'), caption: de('Unser Wartezimmer') }, options: { width: 'normal' } }],
        'text-image': [
            { data: { heading: de('Text und Bild'), text: de('<p>Text neben einem Bild.</p>'), image, alt: de('Behandlungsraum') },
                options: { imagePosition: 'left', background: 'surface' } },
            { data: { heading: de('Text und Bild auf Akzentgrund'), text: de('<p>Mit <a href="/kontakt/">Link</a>.</p>'), image, alt: de('Labor') },
                options: { imagePosition: 'right', background: 'accent' } },
        ],
        'cards': [
            { data: { heading: de('Leistungen'), items: [{ ...card('Vorsorge'), icon: 'stethoscope' }, card('Impfungen'), card('Labor')] }, options: { columns: 3, background: 'surface' } },
            { data: { heading: de('Karten auf Akzentgrund'), items: [{ ...card('Hausbesuche'), icon: 'home' }, card('Beratung')] }, options: { columns: 2, background: 'accent' } },
        ],
        'call-to-action': [
            { data: { heading: de('Termin gewünscht?'), text: de('Rufen Sie uns an.'), buttonLabel: de('Kontakt'), buttonLink: '/kontakt/' }, options: { background: 'accent' } },
            { data: { heading: de('Auf Primärgrund'), text: de('Zweite Variante.'), buttonLabel: de('Kontakt'), buttonLink: '/kontakt/', buttonIcon: 'phone' }, options: { background: 'primary' } },
        ],
        // the main address of the website, in each of its looks
        'contact-box': [
            { data: { heading: de('Kontakt'), note: de('Bitte vorher anrufen.') } },
            { data: {}, options: { look: 'plain', hidePhone: true, hideEmail: true } },
            { data: { heading: de('Fragen?'), note: de('Rufen Sie uns an.') }, options: { look: 'buttons', background: 'primary' } },
        ],
        'opening-hours': [{ data: { heading: de('Sprechzeiten'), days: [
            { day: 'mon', from: '08:00', to: '12:00', from2: '14:00', to2: '18:00' }, { day: 'fri', from: '08:00', to: '12:00' }],
            note: de('Termine nach Vereinbarung.') } }],
        // dates from today on, so they stay on the website (past ones disappear)
        'events': [{ data: { heading: de('Termine'), events: [
            { title: de('Elternabend'), date: inDays(7), from: '19:00', to: '20:30', place: de('Aula') },
            { title: de('Herbstferien'), date: inDays(20), until: inDays(31), note: de('Kein Unterricht.') }],
            note: de('Alle Termine ohne Gewähr.') } }],
        'divider': [{ options: { style: 'line', spacing: 'medium' } }, { options: { style: 'space', spacing: 'large' } }],
        'faq': [
            { data: { heading: de('Häufige Fragen'), items: [{ question: de('Brauche ich einen Termin?'), answer: de('Ja, bitte.') }] }, options: { background: 'surface' } },
            { data: { heading: de('Fragen auf Akzentgrund'), items: [{ question: de('Gibt es Parkplätze?'), answer: de('Direkt vor dem Haus.') }] }, options: { background: 'accent' } },
        ],
        'quote': [
            { data: { text: de('Sehr freundliches Team.'), author: de('Maria K.'), rating: 5 }, options: { background: 'surface' } },
            { data: { text: de('Immer gut beraten.'), author: de('Jonas B.'), rating: 4 }, options: { background: 'accent' } },
        ],
        'team': [
            { data: { heading: de('Unser Team'), members: [member('Dr. Anna Muster'), { name: 'Ben Beispiel', role: de('Praxismanagement') }] }, options: { columns: 3, background: 'surface' } },
            { data: { heading: de('Team auf Akzentgrund'), members: [member('Dr. Cem Yilmaz')] }, options: { columns: 2, background: 'accent' } },
        ],
        'gallery': [{ data: { heading: de('Einblicke'), images: [{ image, alt: de('Flur'), caption: de('Der Flur') }, { image }] }, options: { columns: 3 } }],
        'logos': [
            { data: { heading: de('Mit wem wir zusammenarbeiten'), logos: [{ name: de('Förderverein'), image, link: 'https://example.org/' }, { name: de('Gütesiegel'), image }] },
                options: { logoColor: 'gray', background: 'surface' } },
            { data: { logos: [{ name: de('Partner auf Akzentgrund'), image }] }, options: { showNames: true, background: 'accent' } },
        ],
        'donation': [
            { data: { heading: de('Spenden'), note: de('<p>Jeder Betrag hilft.</p>'), holder: 'Förderverein Muster e. V.', iban: 'DE02120300000000202051', purpose: 'Spende', amount: 25 },
                options: { background: 'surface' } },
            { data: { heading: de('Spenden auf Akzentgrund'), holder: 'Förderverein Muster e. V.', iban: 'DE02120300000000202051' }, options: { background: 'accent' } },
        ],
        // the notes themselves come from the pinboard (pinboard.spec); without any it says so
        'pinboard': [
            { data: { heading: de('Schwarzes Brett'), shown: 'all' }, options: { background: 'surface' } },
            { data: { heading: de('Schwarzes Brett auf Akzentgrund'), shown: 'all' }, options: { background: 'accent' } },
        ],
        'latest-posts': [
            { data: { heading: de('Aktuelles') }, options: { count: 3, background: 'surface' } },
            { data: { heading: de('Beiträge auf Akzentgrund') }, options: { count: 3, background: 'accent' } },
        ],
        'video': [{ data: { video, poster: image, captions: de(captions), title: de('So läuft die Sprechstunde'),
            transcript: de('Frau Dr. Muster begrüßt Sie am Empfang.') }, options: { width: 'normal' } }],
        'map': [{ data: { heading: de('Anfahrt'), address: 'Lindenstraße 12, 12345 Musterstadt', map: image, lat: 52.52, lon: 13.405,
            mapAddress: 'Lindenstraße 12, 12345 Musterstadt' } }],
        'form': [{ data: { heading: de('Schreiben Sie uns'), form } }],
    };
}

async function componentTypes() {
    const response = await fetch(BASE + '/api/admin/components', { headers: { Authorization: `Bearer ${adminToken()}` } });
    return (await response.json()).map(component => component.type);
}

/** Creates and publishes the page; `missing` = component types without a sample (must stay empty). */
export async function createAllComponentsPage() {
    const name = uniqueSlug('e2e-alle');
    const media = [
        await uploadMedia(`${name}.png`, png(1200, 800, [60, 120, 160]), { de: 'Praxisbild' }),
        await uploadMedia(`${name}.mp4`, phoneMp4(), {}, 'video/mp4'),
        await uploadMedia(`${name}.vtt`, vtt('Willkommen in der Praxis.'), {}, 'text/vtt'),
    ];
    const form = await createForm({ name: `E2E ${name}`, recipientEmail: 'e2e@example.org', definition: { fields: [
        { id: 'name', type: 'text', label: de('Ihr Name'), required: true, autocomplete: 'name' },
        { id: 'email', type: 'email', label: de('E-Mail'), required: true, autocomplete: 'email' },
        { id: 'message', type: 'textarea', label: de('Nachricht'), required: true,
            hint: de('<p>Bitte <strong>keine</strong> Gesundheitsdaten — mehr im <a href="/">Datenschutz</a>.</p>') },
    ] } });
    const byType = samples({ image: media[0].id, video: media[1].id, captions: media[2].id, form: form.id });
    // the hero first: it carries the page's h1
    const types = (await componentTypes()).sort((first, second) => (second === 'hero') - (first === 'hero'));
    const blocks = types.flatMap(type => (byType[type] ?? []).map((block, index) => ({ type, id: `${type}-${index}`, ...block })));
    const page = await createPageWith(name, { de: { title: 'Alle Komponenten' } }, blocks);
    await publishPage(page.id);
    return { page, media, form, path: `/${name}/`, missing: types.filter(type => !byType[type]) };
}

export async function removeAllComponentsPage({ page, media, form }) {
    await deletePage(page.id);
    await deleteForm(form.id);
    for (const medium of media) {
        await deleteMedia(medium.id);
    }
}
