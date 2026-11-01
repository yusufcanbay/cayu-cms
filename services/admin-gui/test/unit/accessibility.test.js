import { describe, expect, it } from 'vitest';
import { hintHref, statementDue } from '../../src/domains/accessibility/control/AccessibilityModel.js';

describe('accessibility', () => {
    it('statementIsDueElevenMonthsAfterItsLastCheck', () => {
        expect(statementDue(null)).toBe(false);
        expect(statementDue('2026-01-15', new Date('2026-12-14'))).toBe(false);
        expect(statementDue('2026-01-15', new Date('2026-12-15'))).toBe(true);
    });

    it('hintLeadsToItsBlockInItsView', () => {
        expect(hintHref('p1', 'de-x-easy', 'b 1')).toBe('/admin/pages/p1?view=de-x-easy&block=b%201');
    });
});
