import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { COMPONENT_GROUPS, groupedSchemas } from '../../src/domains/editor/control/ComponentGroups.js';

const TYPES = JSON.parse(readFileSync(new URL('../../../core/src/main/resources/components/index.json', import.meta.url), 'utf8'));

describe('componentGroups', () => {
    it('putsEveryComponentIntoExactlyOneGroup', () => {
        const grouped = COMPONENT_GROUPS.flatMap(group => group.types);
        expect([...grouped].sort()).toEqual([...TYPES].sort());
    });

    it('keepsTheOrderOfTheGroupsAndLeavesOutEmptyOnes', () => {
        const schemas = [{ type: 'map' }, { type: 'heading' }, { type: 'text' }];
        expect(groupedSchemas(schemas)).toEqual([
            { key: 'text', schemas: [{ type: 'heading' }, { type: 'text' }] },
            { key: 'contact', schemas: [{ type: 'map' }] },
        ]);
    });

    it('showsAnUnknownComponentUnderMore', () => {
        expect(groupedSchemas([{ type: 'newcomer' }])).toEqual([{ key: 'more', schemas: [{ type: 'newcomer' }] }]);
    });
});
