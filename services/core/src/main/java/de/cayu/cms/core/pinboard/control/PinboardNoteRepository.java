package de.cayu.cms.core.pinboard.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;

@ApplicationScoped
public class PinboardNoteRepository implements RowDelete<PinboardNote> {

    /** Texts, picture and link in the same query — not further ones per note. */
    private static final String WITH_PARTS = "select distinct n from PinboardNote n left join fetch n.texts left join fetch n.image left join fetch n.link";

    /** All notes with their parts, the last one put up first (put up at the same moment: the last one made, ids are in that order). */
    public Uni<List<PinboardNote>> listNewestFirst() {
        return this.find(WITH_PARTS + " order by n.postedAt desc, n.id desc").list();
    }

    /** One note with its parts — null if there is none. */
    public Uni<PinboardNote> findWithParts(final UUID id) {
        return this.find(WITH_PARTS + " where n.id = ?1", id).firstResult();
    }

    /** Every draft online at once (a website made from a template goes online) — how many. */
    public Uni<Integer> publishDrafts() {
        return this.update("status = ?1 where status = ?2", PinboardNoteStatus.PUBLISHED, PinboardNoteStatus.DRAFT);
    }

    /** How many notes show this medium. */
    public Uni<Long> countWithImage(final UUID mediaId) {
        return this.count("image.mediaId = ?1", mediaId);
    }

    /** How many notes online show this medium. */
    public Uni<Long> countOnlineWithImage(final UUID mediaId) {
        return this.count("image.mediaId = ?1 and status = ?2", mediaId, PinboardNoteStatus.PUBLISHED);
    }
}
