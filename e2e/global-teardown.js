import { tearDown } from './support/design-state.js';
import { removeTestSite } from './support/test-site.js';

/** Start page and menus back first — then nothing refers to the pages of the test website any more. */
export default async function globalTeardown() {
    await tearDown();
    await removeTestSite();
}
