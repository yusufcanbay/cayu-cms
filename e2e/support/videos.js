/*
 * Test videos built in memory: only the MP4 box structure (not playable, enough for type detection and metadata
 * removal), with a place of recording like phones store it.
 */
export const LOCATION = '+52.5200+013.4050/';

function box(type, ...contents) {
    const content = Buffer.concat(contents);
    const header = Buffer.alloc(8);
    header.writeUInt32BE(8 + content.length, 0);
    header.write(type, 4, 'latin1');
    return Buffer.concat([header, content]);
}

const ascii = (text) => Buffer.from(text, 'latin1');

export function phoneMp4() {
    return Buffer.concat([
        box('ftyp', ascii('isom'), Buffer.alloc(4), ascii('isommp41')),
        box('moov', box('mvhd', Buffer.alloc(100)), box('udta', box('©xyz', ascii(LOCATION)))),
        box('mdat', ascii('VIDEO-DATA')),
    ]);
}

export const vtt = (text) => Buffer.from(`WEBVTT\n\n00:00.000 --> 00:02.000\n${text}\n`, 'utf8');
