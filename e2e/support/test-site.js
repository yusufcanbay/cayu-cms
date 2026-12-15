/*
 * The website the tests look at — like the demo (site template "demo"): a start page in German, English and easy language,
 * "Leistungen" with two sub pages, team, about us, contact, legal pages and a post, a main menu, a footer with columns and a main address
 * (the one every contact box shows that names none). Made at the
 * start of a run and removed at its end, so no test depends on the pages the website happens to have. The pages have
 * addresses of their own (e2e-site-…) beside the website's pages; start page and menus are put aside and back by
 * design-state.js. Leftovers of a run that was cut off are removed before a new one is made.
 */
import { createAddress, createForm, createPageWith, deleteAddress, deleteForm, deleteMedia, deletePage, loadAddresses, loadForms,
    loadMediaList, loadPages, publishFooter, publishPage, saveAddress, saveFooter, saveHomePage, saveMenu, saveSocial, uploadMedia } from './api.js';
import { png } from './images.js';
import { phoneMp4, vtt } from './videos.js';

const PREFIX = 'e2e-site';
const FORM_NAME = 'E2E Test-Website';

/**
 * The main address while the tests run — the website's own one is put aside by design-state.js. The e-mail is long on
 * purpose: on a phone it must break inside the button of a contact box (WCAG 1.4.10).
 */
export const ADDRESS = { name: 'E2E Hausarztpraxis Dr. Muster', street: 'Lindenstraße 12', postalCode: '12345', city: 'Musterstadt',
    phone: '030 1234567', email: 'hausarztpraxis-dr-muster@beispiel.de' };

/** The addresses of the test website. */
export const SITE = {
    home: '/',
    homeEnglish: '/en/',
    homeEasy: '/leichte-sprache/',
    services: `/${PREFIX}-leistungen/`,
    vaccinations: `/${PREFIX}-impfungen/`,
    team: `/${PREFIX}-team/`,
    about: `/${PREFIX}-ueber-uns/`,
    aboutEnglish: `/en/${PREFIX}-about-us/`,
    contact: `/${PREFIX}-kontakt/`,
    imprint: `/${PREFIX}-impressum/`,
    privacy: `/${PREFIX}-datenschutz/`,
    blog: '/blog/',
    post: `/blog/${PREFIX}-grippeimpfung/`,
};

/**
 * Titles of the pages in the admin's page list — "E2E" before them, as the website's own pages may well be called
 * "Willkommen" or "Leistungen" too. The menu shows the usual labels (Leistungen, Kontakt …).
 */
export const HOME_TITLE = 'E2E Startseite';
export const TITLES = { services: 'E2E Leistungen', team: 'E2E Team' };

/** A translatable text: German, English and — on the start page — easy language. */
const t = (de, en, easy) => (easy ? { de, en, 'de-x-easy': easy } : { de, en });

/** German and English view of a page; slugs after the prefix, titles after "E2E". */
const views = (de, en, title, titleEnglish) => ({
    de: { slug: `${PREFIX}-${de}`, title: title.startsWith('E2E ') ? title : `E2E ${title}` },
    en: { slug: `${PREFIX}-${en}`, title: `E2E ${titleEnglish}` },
});

const HOURS = { type: 'opening-hours', id: 'hours', data: {
    heading: t('Sprechzeiten', 'Opening hours', 'Wann wir offen sind'),
    days: [{ day: 'mon', from: '08:00', to: '12:00', from2: '15:00', to2: '18:00' }, { day: 'fri', from: '08:00', to: '12:00' }],
    note: t('Termine nach Vereinbarung.', 'Appointments by arrangement.', 'Bitte rufen Sie vorher an.') } };

const text = (id, de, en) => ({ type: 'text', id, data: { text: t(`<p>${de}</p>`, `<p>${en}</p>`) } });

export async function createTestSite() {
    await removeTestSite();
    await useTestAddress();
    const media = {
        photo: await uploadMedia(`${PREFIX}-foto.png`, png(1200, 800, [60, 120, 160]),
            t('Ärztin im Gespräch mit einer Patientin', 'Doctor talking to a patient', 'Eine Ärztin spricht mit einer Frau')),
        video: await uploadMedia(`${PREFIX}-rundgang.mp4`, phoneMp4(), {}, 'video/mp4'),
        captions: await uploadMedia(`${PREFIX}-rundgang.vtt`, vtt('Willkommen in der Praxis.'), {}, 'text/vtt'),
    };
    const photo = media.photo.id;
    const form = await createForm({ name: FORM_NAME, recipientEmail: 'e2e@example.org', definition: { fields: [
        { id: 'name', type: 'text', label: t('Ihr Name', 'Your name'), required: true, autocomplete: 'name' },
        { id: 'message', type: 'textarea', label: t('Nachricht', 'Message'), required: true },
    ] } });

    const services = await made(views('leistungen', 'services', TITLES.services, 'Services'), [
        { type: 'cards', id: 'services', data: { heading: t('Unsere Leistungen', 'Our services'), items: [
            { icon: 'stethoscope', title: t('Vorsorge', 'Check-ups'), text: t('Check-up ab 35.', 'Check-up from 35.') },
            { title: t('Labor', 'Laboratory'), text: t('Blutwerte am selben Tag.', 'Blood results the same day.'), image: photo }] } },
        { type: 'gallery', id: 'gallery', data: { heading: t('Einblicke', 'A look inside'), images: [{ image: photo }, { image: photo }] } }]);
    const vaccinations = await made(views('impfungen', 'vaccinations', 'Impfungen', 'Vaccinations'),
        [text('text', 'Alle Standardimpfungen und Reiseimpfungen.', 'All standard and travel vaccinations.')]);
    const homeVisits = await made(views('hausbesuche', 'home-visits', 'Hausbesuche', 'Home visits'),
        [text('text', 'Wir kommen zu Ihnen nach Hause.', 'We visit you at home.')]);
    const team = await made(views('team', 'team', TITLES.team, 'Team'), [
        { type: 'team', id: 'team', data: { heading: t('Unser Team', 'Our team'), members: [
            { name: 'Dr. Anna Muster', role: t('Fachärztin', 'Specialist'), image: photo },
            { name: 'Ben Beispiel', role: t('Praxismanagement', 'Practice management') }] } }]);
    const about = await made(views('ueber-uns', 'about-us', 'Über uns', 'About us'), [
        { type: 'text-image', id: 'about', data: { heading: t('Seit 20 Jahren für Sie da', 'Here for you for 20 years'),
            text: t('<p>Persönlich und nah.</p>', '<p>Personal and close by.</p>'), image: photo } },
        { type: 'video', id: 'tour', data: { video: media.video.id, poster: photo, captions: t(media.captions.id, media.captions.id),
            title: t('Rundgang durch die Praxis', 'A tour of the practice'),
            transcript: t('Frau Dr. Muster begrüßt Sie am Empfang.', 'Dr. Muster welcomes you at the reception.') } }]);
    const contact = await made(views('kontakt', 'contact', 'Kontakt', 'Contact'), [
        HOURS,
        { type: 'map', id: 'map', data: { heading: t('Anfahrt', 'How to find us'), address: 'Lindenstraße 12, 12345 Musterstadt',
            map: photo, lat: 52.52, lon: 13.405, mapAddress: 'Lindenstraße 12, 12345 Musterstadt' } },
        { type: 'form', id: 'form', data: { heading: t('Schreiben Sie uns', 'Write to us'), form: form.id } }]);
    const imprint = await made(views('impressum', 'legal-notice', 'Impressum', 'Legal notice'),
        [text('text', 'Praxis Dr. Muster, Lindenstraße 12, 12345 Musterstadt.', 'Practice Dr. Muster, Lindenstraße 12, 12345 Musterstadt.')]);
    const privacy = await made(views('datenschutz', 'privacy', 'Datenschutz', 'Privacy'),
        [text('text', 'Diese Website setzt keine Cookies.', 'This website sets no cookies.')]);
    await made(views('grippeimpfung', 'flu-vaccination', 'Grippeimpfung ab sofort', 'Flu vaccination now available'),
        [text('text', 'Der Impfstoff gegen Grippe ist da.', 'The flu vaccine has arrived.')], 'POST');

    const homeViews = { ...views('start', 'home', HOME_TITLE, 'Home'), 'de-x-easy': { title: HOME_TITLE } };
    const home = await made(homeViews, [
        // the hero first: it carries the h1; a photo behind the text and a button with a link
        { type: 'hero', id: 'hero', data: { heading: t('Ihre Hausarztpraxis in Musterstadt', 'Your family practice in Musterstadt',
            'Wir sind Ihre Ärzte in Musterstadt'), text: t('Mit Zeit für Sie.', 'With time for you.', 'Wir nehmen uns Zeit für Sie.'),
            buttonLabel: t('Termin vereinbaren', 'Make an appointment', 'Termin machen'), buttonLink: SITE.contact, image: photo,
            decorative: true }, options: { imageStyle: 'cover' } },
        { type: 'cards', id: 'services', data: { heading: t('Unsere Leistungen', 'Our services', 'Das machen wir'), items: [
            { icon: 'stethoscope', title: t('Vorsorge', 'Check-ups', 'Untersuchung'), text: t('Check-up ab 35.', 'Check-up from 35.',
                'Wir schauen, ob Sie gesund sind.'), link: SITE.services }] } },
        HOURS,
        { type: 'latest-posts', id: 'posts', data: { heading: t('Aktuelles', 'News', 'Neues') }, options: { count: 3 } }]);

    await saveHomePage({ pageId: home });
    await saveMenu('MAIN', [
        { labels: { de: 'Start', en: 'Home' }, pageId: home },
        { labels: { de: 'Leistungen', en: 'Services' }, pageId: services },
        { labels: { de: 'Impfungen', en: 'Vaccinations' }, pageId: vaccinations, level: 1 },
        { labels: { de: 'Hausbesuche', en: 'Home visits' }, pageId: homeVisits, level: 1 },
        { labels: { de: 'Team', en: 'Team' }, pageId: team },
        { labels: { de: 'Über uns', en: 'About us' }, pageId: about },
        { labels: { de: 'Kontakt', en: 'Contact' }, pageId: contact },
    ]);
    await saveMenu('FOOTER', []);
    // the footer with columns (ticket #45): name and short text, contact and opening hours of the website, the legal pages — in every theme
    await saveSocial([]);
    await saveFooter({ blocks: TEST_FOOTER(imprint, privacy), legal: { imprint, privacy }, social: [] });
    await publishFooter();
}

/** The blocks of the test website's footer. */
export const TEST_FOOTER = (imprint, privacy) => [
    { id: 'text', type: 'footer-text', data: { text: t('Mit Zeit für Sie.', 'With time for you.') }, options: {} },
    { id: 'contact', type: 'footer-contact', data: {}, options: {} },
    { id: 'hours', type: 'footer-hours', data: {}, options: {} },
    { id: 'links', type: 'footer-links', data: { links: [
        { label: { de: 'Impressum', en: 'Legal notice' }, link: `page:${imprint}` },
        { label: { de: 'Datenschutz', en: 'Privacy' }, link: `page:${privacy}` }] }, options: {} },
];

/** Creates and publishes a page (or post); returns its id. */
async function made(translations, blocks, type = 'PAGE') {
    const page = await createPageWith(translations.de.slug, translations, blocks, type);
    await publishPage(page.id);
    return page.id;
}

/** The test address as the main one: the website's main address gets its values (put back by design-state.js), or it is made. */
async function useTestAddress() {
    const main = (await loadAddresses()).find(address => address.main);
    if (main) {
        await saveAddress(main.id, { ...main, ...ADDRESS });
    } else {
        await createAddress(ADDRESS);
    }
}

/**
 * Removes pages, form and media of the test website — call after start page and menus are back (design-state.js).
 */
export async function removeTestSite() {
    for (const page of await loadPages()) {
        if (page.translations.de?.slug?.startsWith(PREFIX)) {
            await deletePage(page.id);
        }
    }
    for (const form of await loadForms()) {
        if (form.name === FORM_NAME) {
            await deleteForm(form.id);
        }
    }
    for (const medium of await loadMediaList()) {
        if (medium.fileName.startsWith(PREFIX)) {
            await deleteMedia(medium.id);
        }
    }
}

/** The main address made for a website that had none (design-state.js has put back any other). */
export async function removeTestAddress() {
    for (const address of await loadAddresses()) {
        if (address.name === ADDRESS.name) {
            await deleteAddress(address.id);
        }
    }
}
