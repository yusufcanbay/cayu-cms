import { describe, expect, it } from 'vitest';
import { componentName, extensionSchemas, fieldLabel, isExtension } from '../../src/domains/editor/entity/ComponentName.js';

const translate = (key) => `text:${key}`;
const BLOCK = { type: 'extension:shop:products', extension: 'Shop', name: { de: 'Produkte', en: 'Products' }, schema: { type: 'extension:shop:products', fields: {} } };

describe('componentName', () => {
    it('takes CaYu\'s own components from the texts', () => {
        expect(componentName({ type: 'text' }, translate, 'en')).toBe('text:components.text');
    });

    it('takes an extension block in the language of the admin, else German, else any', () => {
        const [schema] = extensionSchemas([BLOCK]);
        expect(isExtension(schema)).toBe(true);
        expect(schema.extension).toBe('Shop');
        expect(componentName(schema, translate, 'en')).toBe('Products');
        expect(componentName(schema, translate, 'fr')).toBe('Produkte');
        expect(componentName({ type: 'x', extensionName: { tr: 'Ürünler' } }, translate, 'en')).toBe('Ürünler');
    });
});

describe('fieldLabel', () => {
    it('takes the name a program gives with its field, else CaYu\'s own text', () => {
        expect(fieldLabel({ kind: 'choice', label: { de: 'Kategorie', en: 'Category' } }, 'category', translate, 'en')).toBe('Category');
        expect(fieldLabel({ kind: 'choice', label: { de: 'Kategorie' } }, 'category', translate, 'fr')).toBe('Kategorie');
        expect(fieldLabel({ kind: 'text' }, 'heading', translate, 'de')).toBe('text:fields.heading');
    });
});
