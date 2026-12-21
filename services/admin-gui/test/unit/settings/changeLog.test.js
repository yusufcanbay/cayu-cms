import { describe, expect, it } from 'vitest';
import { changeSections, changesFor } from '../../../src/domains/settings/entity/changeLog.js';

describe('changeSections', () => {
    it('splits versions into points, an indented line goes on with its point', () => {
        const text = '## 0.2.0 — 22.12.2026\n\n- Neu: Kalender\n- Fehlerkorrekturen kommen nachts: `scripts/docker.sh\n  auto-update on`\n\n## 0.1.2 — 20.12.2026\n\nNur Korrekturen.\n- Menü\n';
        expect(changeSections(text)).toEqual([
            { title: '0.2.0 — 22.12.2026', points: ['Neu: Kalender', 'Fehlerkorrekturen kommen nachts: scripts/docker.sh auto-update on'], paragraphs: [] },
            { title: '0.1.2 — 20.12.2026', points: ['Menü'], paragraphs: ['Nur Korrekturen.'] },
        ]);
    });

    it('an indented line after an empty one is a paragraph, not part of the point', () => {
        expect(changeSections('## 1.0.0\n- Punkt\n\n  Absatz')[0]).toEqual({ title: '1.0.0', points: ['Punkt'], paragraphs: ['Absatz'] });
    });

    it('text before the first version and nothing at all give no section', () => {
        expect(changeSections('Vorwort\n- ohne Version')).toEqual([]);
        expect(changeSections(null)).toEqual([]);
    });
});

describe('changesFor', () => {
    const version = { changesDe: 'deutsch', changesEn: 'english' };

    it('German for de, English for every other language', () => {
        expect(changesFor(version, 'de')).toBe('deutsch');
        expect(changesFor(version, 'en')).toBe('english');
        expect(changesFor(version, 'tr')).toBe('english');
    });
});
