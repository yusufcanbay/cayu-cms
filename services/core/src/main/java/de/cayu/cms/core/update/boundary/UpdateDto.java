package de.cayu.cms.core.update.boundary;

import java.time.Instant;

/**
 * The version of CaYu for the admin (Settings → Version), as the server wrote it (UpdateState): what runs ({@code running}, a version or a commit
 * between two); the newest released version newer than that ({@code available}, null when none) and whether it brings new features
 * ({@code newFeatures} — then a person starts it, fixes come at night by themselves) with what is new in German and English (CHANGELOG); the newest
 * version whose update failed and that still is newer than what runs ({@code failed}); a version a person asked for and that has not started yet
 * ({@code requested}); when the server last fetched the list of versions ({@code checkedAt}, null when it noted none).
 * Only in channel release — elsewhere ({@code known} false) the server writes nothing.
 */
public record UpdateDto(boolean known, String running, String available, boolean newFeatures, String changesDe, String changesEn, String failed,
                        String requested, Instant checkedAt) {

    /** Nothing written by the server (channel main, a computer of a developer, not yet the first night). */
    public static UpdateDto unknown() {
        return new UpdateDto(false, null, null, false, null, null, null, null, null);
    }
}
