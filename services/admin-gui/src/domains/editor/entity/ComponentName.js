/** The first part of the type of a block of a program next to CaYu (extension:shop:products); the server says the same (ExtensionBlocks). */
export const EXTENSION_PREFIX = 'extension:';

/** Whether a component is brought by a program next to CaYu — its name and hint come from that program, not from the texts of the admin. */
export const isExtension = (schema) => Boolean(schema?.extensionName);

/**
 * The name of a component as the admin shows it: CaYu's own from the texts (translate), one of an extension in the language of the admin — else
 * in German, else in any language it has.
 */
export function componentName(schema, translate, language) {
    if (!isExtension(schema)) {
        return translate(`components.${schema.type}`);
    }
    const names = schema.extensionName;
    return names[language] ?? names.de ?? Object.values(names)[0] ?? schema.type;
}

/** The schemas of the extension blocks (GET /api/admin/extension-blocks) as the editor knows its components: by type, with name and extension. */
export const extensionSchemas = (blocks) => blocks.map(block => ({ ...block.schema, extensionName: block.name, extension: block.extension }));

/**
 * The name of a field as the editor shows it: the one a program next to CaYu gives with it ({"label": {"de": "Kategorie"}}) in the language of
 * the admin — else German, else any —, CaYu's own from the texts (fields.<name>).
 */
export function fieldLabel(field, name, translate, language) {
    const names = field?.label;
    if (!names) {
        return translate(`fields.${name}`);
    }
    return names[language] ?? names.de ?? Object.values(names)[0] ?? name;
}
