// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {} }));

vi.mock('../../../src/shared/services/Action.js', async (importOriginal) => ({ ...await importOriginal(), get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn() }));

import { get as apiGet, post } from '../../../src/shared/services/Action.js';
import '../../../src/shared/components/Field/CayuInput.js';
import '../../../src/domains/pages/boundary/SiteTemplatesPage.js';

const OWN = { key: 'own-1', own: true, name: 'Meine Vorlage', description: '' };

beforeEach(async () => {
    vi.clearAllMocks();
    post.mockResolvedValue({ data: OWN });
    apiGet.mockImplementation(async (url) => ({ data: url === '/api/admin/site-templates' ? { available: false, templates: [OWN], current: OWN.key } : [] }));
    document.body.appendChild(document.createElement('cayu-site-templates-page'));
    await screen.findByRole('button', { name: 'siteTemplates.collection.saveNew' });
});

afterEach(() => document.body.replaceChildren());

const nameField = () => screen.getByRole('textbox', { name: /siteTemplates\.collection\.name/ });
const saveNew = () => userEvent.click(screen.getByRole('button', { name: 'siteTemplates.collection.saveNew' }));

describe('the website saved as a new template', () => {
    it('needsANameFirst', async () => {
        await userEvent.clear(nameField());
        await saveNew();
        expect(post).not.toHaveBeenCalled();
    });

    it('isSavedWithAName', async () => {
        await userEvent.clear(nameField());
        await userEvent.type(nameField(), 'Zweite');
        await saveNew();
        expect(post).toHaveBeenCalledWith('/api/admin/site-templates', expect.objectContaining({ name: 'Zweite' }));
    });
});
