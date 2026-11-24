import { MAIL_SECURITY } from '../../../shared/contracts.js';

/** The usual port of each kind of encryption — chosen along when the port was the other usual one. */
const PORTS = { [MAIL_SECURITY.STARTTLS]: 587, [MAIL_SECURITY.TLS]: 465 };

/** What is typed, as the server takes it: an empty password keeps the saved one. */
export function typedMail(draft, password) {
    let typedPassword = password;
    if (password === '') {
        typedPassword = null;
    }
    return { host: draft.host.trim(), port: Number(draft.port), security: draft.security, username: draft.username?.trim() || null,
        from: draft.from.trim(), password: typedPassword };
}

/** Another kind of encryption: the port too, when it was the usual one of the kind before. */
export function withSecurity(draft, security) {
    const changed = { ...draft, security };
    if (Number(draft.port) === PORTS[draft.security]) {
        changed.port = PORTS[security];
    }
    return changed;
}

/** The message after saving where warnings go: the address, or that they go to the installation's address again. */
export function warningsSavedMessage(warnings) {
    if (warnings.to) {
        return { key: 'settings.mail.warningsSaved', values: { to: warnings.to } };
    }
    return { key: 'settings.mail.warningsSavedDefault', values: {} };
}
