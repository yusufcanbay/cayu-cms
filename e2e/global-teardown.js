import { tearDown } from './support/design-state.js';
import { removeTestAddress, removeTestSite } from './support/test-site.js';

/** Start page, menus and main address back first — then nothing refers to the pages of the test website any more. */
export default async function globalTeardown() {
    await tearDown();
    await removeTestSite();
    await removeTestAddress();
}
