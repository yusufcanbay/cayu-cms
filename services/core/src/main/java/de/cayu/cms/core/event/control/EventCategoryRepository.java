package de.cayu.cms.core.event.control;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.event.entity.EventCategory;

@ApplicationScoped
public class EventCategoryRepository implements RowDelete<EventCategory> {

    /** The categories in their order. */
    public Uni<List<EventCategory>> listByPosition() {
        return this.list("order by position, id");
    }

    /** How many of these ids are categories — to refuse unknown ones. */
    public Uni<Long> countByIds(final Collection<UUID> ids) {
        return this.count("id in ?1", ids);
    }
}
