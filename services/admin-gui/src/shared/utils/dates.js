/** Date and time in the language of the admin, e.g. "25.10.2026, 16:05". */
export const formatDateTime = (iso) => new Intl.DateTimeFormat(document.documentElement.lang || 'de',
    { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
