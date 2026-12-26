package de.cayu.cms.core.audit.control;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Parameters;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.audit.entity.AuditEvent;

@ApplicationScoped
public class AuditEventRepository implements PanacheRepositoryBase<AuditEvent, UUID> {

    /** The log with the person of each entry beside it (none for the admin token or a removed person). */
    private static final String WITH_PERSON = "from AuditEvent e left join AppUser u on u.id = e.userId";

    /** Before a sign that is meant as itself in a search with "like". */
    private static final String ESCAPE = "!";

    /** Newest first. */
    public Uni<List<AuditEvent>> findByEntity(final AuditEntity entityType, final String entityId) {
        return this.find("entityType = ?1 and entityId = ?2 order by occurredAt desc, id desc", entityType, entityId).list();
    }

    /** How many entries match — for the pages of the table (the same conditions as {@link #findPage}). */
    public Uni<Long> countMatching(final AuditQuery query) {
        final Parameters parameters = new Parameters();
        final String where = where(query, parameters);
        return this.count(WITH_PERSON + where, parameters);
    }

    /** One page of the matching entries: newest first, or by the person (entries without one last), then newest first. */
    public Uni<List<AuditEvent>> findPage(final AuditQuery query, final int page, final int size) {
        final Parameters parameters = new Parameters();
        final String where = where(query, parameters);
        final String direction = query.ascending() ? " asc" : " desc";
        final String order = query.byPerson()
                ? " order by u.name" + direction + " nulls last, e.occurredAt desc, e.id desc"
                : " order by e.occurredAt" + direction + ", e.id" + direction;
        return this.find("select e " + WITH_PERSON + where + order, parameters).page(page, size).list();
    }

    private static String where(final AuditQuery query, final Parameters parameters) {
        final List<String> conditions = new ArrayList<>();
        if (query.type() != null) {
            conditions.add("e.entityType = :type");
            parameters.and("type", query.type());
        }
        if (query.action() != null) {
            conditions.add("e.action = :action");
            parameters.and("action", query.action());
        }
        if (!query.text().isBlank()) {
            // the name the entry was given then, or the person: "kont" finds the page „Kontakt“
            conditions.add("(lower(e.label) like :text escape '" + ESCAPE + "' or lower(u.name) like :text escape '" + ESCAPE + "')");
            parameters.and("text", "%" + asTyped(query.text().strip().toLowerCase(Locale.ROOT)) + "%");
        }
        return conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
    }

    /** "%" and "_" stand for any text in a search with "like" — typed by a person they mean themselves: "50%" → "50!%". */
    private static String asTyped(final String text) {
        return text.replace(ESCAPE, ESCAPE + ESCAPE).replace("%", ESCAPE + "%").replace("_", ESCAPE + "_");
    }

    /** Deletes entries from before {@code cutoff}; returns how many. */
    public Uni<Long> deleteOlderThan(final Instant cutoff) {
        return this.delete("occurredAt < ?1", cutoff);
    }
}
