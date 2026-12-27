import { describe, expect, it } from 'vitest';
import { isIban } from '../../../src/shared/utils/iban.js';

// the usual examples of the countries, no real accounts — the same cases as core (IbanTest)
describe('isIban', () => {
    it.each(['DE02120300000000202051', 'de02 1203 0000 0000 2020 51', 'NO9386011117947', 'MT84MALT011000012345MTLCAST001S'])('takes %s', (iban) => {
        expect(isIban(iban)).toBe(true);
    });

    // one digit wrong, two swapped, one missing, no country, dashes, nothing
    it.each(['DE02120300000000202052', 'DE02120300000000200251', 'DE0212030000000020205', '02120300000000202051', 'DE02-1203-0000-0000-2020-51', ''])(
        'finds the typing error in "%s"', (iban) => {
            expect(isIban(iban)).toBe(false);
        });
});
