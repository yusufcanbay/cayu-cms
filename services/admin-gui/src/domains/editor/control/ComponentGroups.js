import { isExtension } from '../entity/ComponentName.js';

/** Groups of the insert dialog, in this order; a component in none of them comes under "more", one of a program next to CaYu under "extensions". */
export const COMPONENT_GROUPS = [
    { key: 'text', types: ['heading', 'text', 'text-image', 'faq', 'divider'] },
    { key: 'media', types: ['image', 'gallery', 'video', 'hero'] },
    { key: 'highlight', types: ['cards', 'logos', 'button', 'call-to-action', 'pinboard'] },
    { key: 'people', types: ['team', 'quote', 'latest-posts'] },
    { key: 'contact', types: ['contact-box', 'opening-hours', 'events', 'map', 'form', 'donation'] },
];

/** The one group of the insert dialog of the footer (ticket #45): the components of components/footer/index.json. */
export const FOOTER_GROUPS = [
    { key: 'footer', types: ['footer-text', 'footer-contact', 'footer-hours', 'footer-links', 'footer-social', 'footer-image', 'footer-button'] },
];

/** The components that exist, by group (COMPONENT_GROUPS, or FOOTER_GROUPS); empty groups are left out. */
export function groupedSchemas(schemas, groupList = COMPONENT_GROUPS) {
    const grouped = new Set(groupList.flatMap(group => group.types));
    const groups = groupList.map(group => ({
        key: group.key,
        schemas: group.types.map(type => schemas.find(schema => schema.type === type)).filter(Boolean),
    }));
    groups.push({ key: 'more', schemas: schemas.filter(schema => !grouped.has(schema.type) && !isExtension(schema)) });
    groups.push({ key: 'extensions', schemas: schemas.filter(isExtension) });
    return groups.filter(group => group.schemas.length > 0);
}
