/** The AI services to choose from, in this order. */
export const PROVIDERS = ['mistral', 'ollama', 'openai', 'anthropic', 'custom'];

/** The address and a model to start with, per service — the admin may change both. */
export const AI_PRESETS = {
    mistral:   { url: 'https://api.mistral.ai/v1', model: 'mistral-small-latest' },
    ollama:    { url: 'http://host.docker.internal:11434/v1', model: 'gemma3' },
    openai:    { url: 'https://api.openai.com/v1', model: '' },
    anthropic: { url: 'https://api.anthropic.com', model: 'claude-opus-5-5' },
    custom:    { url: '', model: '' },
};

/** The settings as a form: no address or model is an empty field. */
export const aiDraft = (settings) => ({ ...settings, url: settings.url ?? '', model: settings.model ?? '' });

/** Another service: its address and model to start with. */
export function withProvider(draft, provider) {
    const preset = AI_PRESETS[provider];
    return { ...draft, provider, url: preset.url, model: preset.model };
}

/** What goes to the server: apiKey null keeps the stored key, '' removes it, else the key typed. */
export function aiToSave(draft, typedKey, removeKey) {
    let apiKey = typedKey || null;
    if (removeKey) {
        apiKey = '';
    }
    return { ...draft, apiKey };
}
