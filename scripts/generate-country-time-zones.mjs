/*
 * The time zones of each country (ISO 3166) for the suggestion under Settings → Country, from zone.tab of the time zone database
 * (IANA tzdb, public domain) — the main zone of a country first, as zone.tab lists it. Writes services/core/src/main/resources/country-time-zones.json.
 *
 *   node scripts/generate-country-time-zones.mjs                       zone.tab of this computer (/usr/share/zoneinfo/zone.tab)
 *   node scripts/generate-country-time-zones.mjs path/to/zone.tab      another one, e.g. of a newer tzdata
 *
 * core checks every zone against the JDK at start (CountrySuggestions) — one the JDK does not know stops it, also in the tests.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const source = process.argv[2] ?? '/usr/share/zoneinfo/zone.tab';
const zones = {};
for (const line of readFileSync(source, 'utf8').split('\n')) {
    // comments start with "#"; a line is: code, coordinates, zone, optional comment — separated by tabs
    if (!line || line.startsWith('#')) {
        continue;
    }
    const [code, , zone] = line.split('\t');
    (zones[code] ??= []).push(zone);
}
const sorted = Object.fromEntries(Object.keys(zones).sort().map(code => [code, zones[code]]));
const file = {
    _comment: 'Time zones of each country for the suggestion under Settings → Country (main zone first), from zone.tab of the time zone '
        + 'database — written by scripts/generate-country-time-zones.mjs, do not edit by hand.',
    ...sorted,
};
const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'services', 'core', 'src', 'main', 'resources', 'country-time-zones.json');
writeFileSync(out, JSON.stringify(file, null, 1) + '\n');
console.log(`${Object.keys(sorted).length} countries with ${Object.values(sorted).flat().length} time zones written to ${out}`);
