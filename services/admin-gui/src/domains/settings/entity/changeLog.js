/**
 * What is new, from the CHANGELOG sections the server sends (Settings → Version): "## 0.2.0 — 22.12.2026" starts a version, "- " a point,
 * an indented line goes on with the point before, any other line is a paragraph. Backticks of commands are left out — plain text for the card.
 * Returns [{ title, points: [text], paragraphs: [text] }].
 */
export function changeSections(markdown) {
    const sections = [];
    let section = null;
    let point = false;
    for (const raw of (markdown ?? '').split('\n')) {
        const line = raw.replaceAll('`', '');
        if (line.startsWith('## ')) {
            section = { title: line.slice('## '.length).trim(), points: [], paragraphs: [] };
            sections.push(section);
            point = false;
        } else if (!section || line.trim() === '') {
            point = false;
        } else if (line.startsWith('- ')) {
            section.points.push(line.slice('- '.length).trim());
            point = true;
        } else if (point && line.startsWith(' ')) {
            const last = section.points.length - 1;
            section.points[last] = `${section.points[last]} ${line.trim()}`;
        } else {
            section.paragraphs.push(line.trim());
        }
    }
    return sections;
}

/** The changes in the language of the admin: German for "de", else English (the CHANGELOG has only these two). */
export function changesFor(version, language) {
    return language === 'de' ? version.changesDe : version.changesEn;
}
