/*
 * Admin token for the tests: E2E_ADMIN_TOKEN, or the one scripts/docker.sh wrote to docker/secrets/core.properties (before: docker/.env).
 */
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const NAME = 'CAYU_ADMIN_TOKEN=';
const DOCKER = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'docker');

/** The value of the token in one of the files of scripts/docker.sh, or null. */
function tokenIn(file) {
    const line = existsSync(file) ? readFileSync(file, 'utf8').split('\n').find(entry => entry.startsWith(NAME)) : null;
    const value = line?.slice(NAME.length).trim().replaceAll("'", '');
    return value || null;
}

export function adminToken() {
    if (process.env.E2E_ADMIN_TOKEN) {
        return process.env.E2E_ADMIN_TOKEN;
    }
    const token = tokenIn(join(DOCKER, 'secrets', 'core.properties')) ?? tokenIn(join(DOCKER, '.env'));
    if (!token) {
        throw new Error('no admin token: start Docker with scripts/docker.sh (then scripts/docker.sh admin-token on) or set E2E_ADMIN_TOKEN');
    }
    return token;
}
