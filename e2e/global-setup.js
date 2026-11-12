import { setUp } from './support/design-state.js';
import { createTestSite } from './support/test-site.js';

/** Known settings first (languages for the test website), then the test website with its start page and menus. */
export default async function globalSetup() {
    await setUp();
    await createTestSite();
}
