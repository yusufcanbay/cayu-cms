import { expect } from '@playwright/test';

/**
 * One person in the list under Benutzer (one cayu-accordion each): opened, so what may be changed can be reached. The header holds the
 * name and the badges (role, invitation, sign-in) — those can be seen while closed.
 */
export async function openPerson(page, name) {
    const person = page.locator('cayu-accordion').filter({ has: page.locator('.cayu-person__name', { hasText: name }) });
    const header = person.locator('.cayu-accordion__header');
    if (await header.getAttribute('aria-expanded') !== 'true') {
        await header.click();
    }
    await expect(header).toHaveAttribute('aria-expanded', 'true');
    return person;
}
