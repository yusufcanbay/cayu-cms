/*
 * The mails of the website while the tests run: with the mail mock on (CAYU_MAIL_MOCK=true, as locally) they go out nowhere and appear only in the
 * log of core — the newest link to a path in a mail to one address is taken from there. Without the mock nothing is found and the test says so.
 */
import { execFileSync } from 'node:child_process';

/** The container of core (scripts/docker.sh) — another with E2E_CORE_CONTAINER. */
const CONTAINER = process.env.E2E_CORE_CONTAINER ?? 'cayu-core-1';
/** Only the recent part of the log: the mail of this test was just sent. */
const RECENT = '10m';
/** The most the log of that time may take up, 64 MB: with the test login on (DEBUG for OIDC) it is more than the 1 MB Node allows by default (ENOBUFS). */
const MAX_LOG_BYTES = 64 * 1024 * 1024;
/** Tries while the mail is on its way into the log, and the pause between them. */
const TRIES = 20;
const PAUSE_MS = 250;

/** The path (with its secret) of the newest link to {@code path} in a mail to {@code address} — e.g. "/api/registration/confirm/…". */
export async function linkInMail(address, path) {
    for (let tried = 0; tried < TRIES; tried++) {
        const log = execFileSync('docker', ['logs', '--since', RECENT, CONTAINER],
            { encoding: 'utf8', maxBuffer: MAX_LOG_BYTES, stdio: ['ignore', 'pipe', 'pipe'] });
        const found = newestLink(log, address, path);
        if (found) {
            return found;
        }
        await new Promise(resolve => setTimeout(resolve, PAUSE_MS));
    }
    throw new Error(`no mail to ${address} with a link to ${path} in the log of ${CONTAINER} — is the mail mock on (CAYU_MAIL_MOCK=true)?`);
}

/** The newest link to {@code path} after the last mention of {@code address} in the log, as a path without host. */
export function newestLink(log, address, path) {
    const mail = log.lastIndexOf(address);
    if (mail < 0) {
        return null;
    }
    const start = log.indexOf(path, mail);
    if (start < 0) {
        return null;
    }
    // the secret: letters, digits, "-" and "_" (SecretTokens, base64url)
    const secret = log.slice(start + path.length).match(/^[\w-]+/);
    return secret ? path + secret[0] : null;
}
