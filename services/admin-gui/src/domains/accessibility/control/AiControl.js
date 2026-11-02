import { get as apiGet, post as apiPost, put as apiPut } from '../../../shared/services/Action.js';

/*
 * The AI check: off unless an admin switches it on; then a page goes to the chosen service only when someone asks for
 * it. Its answer is advice — nothing is changed by it.
 */

const AI = '/api/admin/accessibility/ai';

/** The settings (admins): { enabled, provider, url, model, hasKey, images } — never the key itself. */
export const loadAiSettings = () => apiGet(`${AI}/settings`).then(response => response.data);

/** apiKey: null keeps the stored key, '' removes it. */
export const saveAiSettings = (settings) => apiPut(`${AI}/settings`, settings).then(response => response.data);

/** For everyone who edits: { enabled, provider, model, images }; off if it cannot be asked. */
export const loadAiStatus = () => apiGet(`${AI}/status`).then(response => response.data).catch(() => ({ enabled: false }));

/** The AI's view of one page in one view, in the admin's language: { hints: [{ blockId, text, problem, suggestion }], provider, model }. */
export const checkWithAi = (pageId, view) => apiPost(`${AI}/pages/${pageId}?view=${encodeURIComponent(view)}`
    + `&lang=${encodeURIComponent(document.documentElement.lang || 'de')}`).then(response => response.data);

/** The address and a model to start with, per service — the admin may change both. */
export const AI_PRESETS = {
    mistral:   { url: 'https://api.mistral.ai/v1', model: 'mistral-small-latest' },
    ollama:    { url: 'http://host.docker.internal:11434/v1', model: 'gemma3' },
    openai:    { url: 'https://api.openai.com/v1', model: '' },
    anthropic: { url: 'https://api.anthropic.com', model: 'claude-opus-5-5' },
    custom:    { url: '', model: '' },
};
