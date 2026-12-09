package de.cayu.cms.core.event.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventStatus;

@ApplicationScoped
public class EventRepository implements RowDelete<Event> {

    /** The parts in tables of their own, in the same query — not one query per date. */
    private static final String WITH_PARTS = "select distinct e from Event e left join fetch e.end left join fetch e.startTime left join fetch e.endTime left join fetch e.repeat"
            + " left join fetch e.registration r left join fetch r.deadline";

    /** All dates with their parts, the earliest first (same day: in the order they were made). */
    public Uni<List<Event>> listByStart() {
        return this.find(WITH_PARTS + " order by e.startDate, e.id").list();
    }

    /** One date with its parts — null if there is none. */
    public Uni<Event> findWithParts(final UUID id) {
        return this.find(WITH_PARTS + " where e.id = ?1", id).firstResult();
    }

    /** Every draft online at once (a website made from a template goes online) — how many. */
    public Uni<Integer> publishDrafts() {
        return this.update("status = ?1 where status = ?2", EventStatus.PUBLISHED, EventStatus.DRAFT);
    }

    /** How many dates are in this category. */
    public Uni<Long> countInCategory(final UUID category) {
        return this.count("?1 member of categories", category);
    }
}
