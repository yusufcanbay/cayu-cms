/** The basics a template asks for before it is applied, all empty at first. */
export const emptyBasics = () => ({ name: '', street: '', postalCode: '', city: '', phone: '', email: '' });

/** The basics as they are sent: without spaces around them. */
export const trimmedBasics = (basics) => Object.fromEntries(Object.entries(basics).map(([key, value]) => [key, value.trim()]));

/** The template taken in its preview ({@code ?template=<key>}) — only on an empty website, null otherwise. */
export function chosenFromAddress(templates, search, available) {
    if (!available) {
        return null;
    }
    const key = new URLSearchParams(search).get('template');
    return templates.find(template => template.key === key)?.key ?? null;
}

/**
 * The hint under the name: an example that fits the chosen template ("Grundschule am Lindenpark"), or the general one
 * when the template has none (own templates). translate: get of the texts, "[key]" for a text missing.
 */
export function nameHint(key, translate) {
    const exampleKey = `siteTemplates.items.${key}.example`;
    const example = translate(exampleKey);
    if (example === `[${exampleKey}]`) {
        return { key: 'siteTemplates.hints.name', values: {} };
    }
    return { key: 'siteTemplates.hints.nameExample', values: { example } };
}

/** The template the website belongs to (saved as it or made from it), null when none. */
export const currentTemplate = (templates, current) => templates.find(template => template.key === current) ?? null;

/** The form to keep the website as a template: what is typed stays, else the name and description of its own template. */
export function saveForm(form, own) {
    if (own && !form.name) {
        return { name: own.name, description: own.description ?? '' };
    }
    return form;
}

/** What the question before working on a template says is kept of the website: nothing (empty), its own template, a new one. */
export function openTextKey(empty, current) {
    if (empty) {
        return 'siteTemplates.collection.openEmpty';
    }
    if (current) {
        return 'siteTemplates.collection.openKeepsCurrent';
    }
    return 'siteTemplates.collection.openKeepsNew';
}

/** A link clicked in the preview of a template: the path of one of its pages, or null (the link stays where it is). */
export function previewPath(href, pages) {
    const path = href.split(/[?#]/)[0];
    return pages.some(page => page.path === path) ? path : null;
}
