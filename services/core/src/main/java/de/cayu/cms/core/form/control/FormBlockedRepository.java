package de.cayu.cms.core.form.control;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.form.entity.FormBlocked;

@ApplicationScoped
public class FormBlockedRepository implements RowDelete<FormBlocked> {

    /** {@code by} more on this day; 0 if the day has no row yet. */
    public Uni<Integer> countUp(final UUID formId, final LocalDate day, final int by) {
        return this.update("count = count + ?3 where formId = ?1 and day = ?2", formId, day, by);
    }

    public Uni<List<FormBlocked>> since(final LocalDate first) {
        // any order: added up per form
        return this.find("day >= ?1", first).list();
    }

    public Uni<Long> deleteBefore(final LocalDate first) {
        return this.delete("day < ?1", first);
    }
}
