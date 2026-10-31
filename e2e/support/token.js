/*
 * Admin token for the tests: E2E_ADMIN_TOKEN or the one scripts/docker.sh wrote to docker/.env.
 */
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export function adminToken() {
    if (process.env.E2E_ADMIN_TOKEN) {
        return process.env.E2E_ADMIN_TOKEN;
    }
    const env = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'docker', '.env');
    const line = existsSync(env) ? readFileSync(env, 'utf8').split('\n').find(entry => entry.startsWith('CAYU_ADMIN_TOKEN=')) : null;
    if (!line) {
        throw new Error('no admin token: start Docker with scripts/docker.sh or set E2E_ADMIN_TOKEN');
    }
    return line.slice('CAYU_ADMIN_TOKEN='.length).trim();
}
