package de.cayu.cms.core.pinboard.control;

import java.time.LocalDate;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.pinboard.boundary.PinboardNoteDto;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;

/** What makes a note sensible — checked before it is saved; each rule refuses with its own code (400), the admin names it. */
public final class PinboardRules {

    private PinboardRules() {
    }

    /** The link leads to a page of the website, to its phone or mail, or to a safe address — never {@code javascript:}. */
    public static void checkLink(final PinboardNoteDto dto) {
        final String link = dto.link();
        if (link == null || link.isBlank()) {
            return;
        }
        final String stripped = link.strip();
        if (!Urls.isSafe(stripped) && !Urls.isPageLink(stripped) && !Urls.isSiteContact(stripped)) {
            throw ApiErrors.badRequest("pinboard.linkUnsafe");
        }
    }

    /** A last day typed now is not over yet: a slip in the year would hide the note without a word. */
    static void checkUntil(final LocalDate until, final LocalDate today) {
        if (isOver(until, today)) {
            throw ApiErrors.badRequest("pinboard.untilPast");
        }
    }

    /** Saved like this, the note is put up now: it was over or a draft that goes online — so it comes first again, also where only the latest show. */
    static boolean isPutUpAgain(final PinboardNote before, final PinboardNoteStatus status, final LocalDate today) {
        final boolean goesOnline = !before.isPublished() && status == PinboardNoteStatus.PUBLISHED;
        return goesOnline || isOver(before.getVisibleUntil(), today);
    }

    /** Off the website: its last day is before today — on the day itself it still shows. */
    public static boolean isOver(final LocalDate until, final LocalDate today) {
        return until.isBefore(today);
    }
}
