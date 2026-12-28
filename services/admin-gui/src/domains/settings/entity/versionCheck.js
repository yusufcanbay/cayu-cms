const HOUR_MS = 60 * 60 * 1000;
/**
 * The server looks for new versions once a night (4:15). Later than this one night was missed: 24 hours, one more when summer time ends, one
 * while the backup before it still runs (NIGHT_WAIT in scripts/docker.sh) and one for its new tries (half an hour) and reserve.
 */
export const CHECK_VALID_HOURS = 27;

/** Is the last look (ISO time) too long ago to say "this is the newest version"? Unknown (null, a server that notes no time yet): no. */
export function checkOutdated(checkedAt, now) {
    if (!checkedAt) {
        return false;
    }
    return now - new Date(checkedAt).getTime() > CHECK_VALID_HOURS * HOUR_MS;
}
