/**
 * A preview frame shows the website, it does not lead away from it: a click on a link calls openLink(href) instead
 * (it decides whether that is a page to show), anchors within the page still scroll, forms are not sent.
 * Listens before the page itself does (capture).
 */
export function keepInPreview(doc, openLink) {
    doc?.addEventListener('click', (event) => {
        const link = event.target.closest?.('a[href]');
        const href = link?.getAttribute('href') ?? '';
        if (!link || href.startsWith('#')) {
            return;
        }
        event.preventDefault();
        openLink(href);
    }, true);
    doc?.addEventListener('submit', (event) => event.preventDefault(), true);
}
