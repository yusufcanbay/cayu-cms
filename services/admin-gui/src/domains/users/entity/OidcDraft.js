/** What is typed, as the server takes it: trimmed, and an empty secret keeps the saved one (null). */
export function typedOidc(draft, secret) {
    let typedSecret = secret;
    if (secret === '') {
        typedSecret = null;
    }
    return { issuer: draft.issuer.trim(), clientId: draft.clientId.trim(), name: draft.name.trim(), secret: typedSecret };
}

/** Where the login comes from — text key: set here, given by the installation, or none yet. */
export function oidcSourceKey(source) {
    switch (source) {
        case 'admin':
            return 'users.oidc.fromAdmin';
        case 'installation':
            return 'users.oidc.fromInstallation';
        default:
            return 'users.oidc.none';
    }
}
