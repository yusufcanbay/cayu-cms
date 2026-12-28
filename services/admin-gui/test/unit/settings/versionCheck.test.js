import { describe, expect, it } from 'vitest';
import { checkOutdated } from '../../../src/domains/settings/entity/versionCheck.js';

const CHECKED_AT = '2026-12-27T03:15:00Z';

describe('checkOutdated', () => {
    it('holds for 27 hours to the millisecond', () => {
        const limit = new Date('2026-12-28T06:15:00Z').getTime();
        expect(checkOutdated(CHECKED_AT, limit)).toBe(false);
        expect(checkOutdated(CHECKED_AT, limit + 1)).toBe(true);
    });

    it('a server that notes no time yet is not called outdated', () => {
        expect(checkOutdated(null, Date.now())).toBe(false);
    });
});
