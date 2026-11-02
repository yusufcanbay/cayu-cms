/** Groups of the insert dialog, in this order; a component in none of them comes last under "more". */
export const COMPONENT_GROUPS = [
    { key: 'text', types: ['heading', 'text', 'text-image', 'faq', 'divider'] },
    { key: 'media', types: ['image', 'gallery', 'video', 'hero'] },
    { key: 'highlight', types: ['cards', 'button', 'call-to-action'] },
    { key: 'people', types: ['team', 'quote', 'latest-posts'] },
    { key: 'contact', types: ['contact-box', 'opening-hours', 'events', 'map', 'form'] },
];

/** The components that exist, by group; empty groups are left out. */
export function groupedSchemas(schemas) {
    const grouped = new Set(COMPONENT_GROUPS.flatMap(group => group.types));
    const groups = COMPONENT_GROUPS.map(group => ({
        key: group.key,
        schemas: group.types.map(type => schemas.find(schema => schema.type === type)).filter(Boolean),
    }));
    groups.push({ key: 'more', schemas: schemas.filter(schema => !grouped.has(schema.type)) });
    return groups.filter(group => group.schemas.length > 0);
}
