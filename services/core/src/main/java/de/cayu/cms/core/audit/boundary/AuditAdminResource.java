package de.cayu.cms.core.audit.boundary;

import java.util.List;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditQuery;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;

/**
 * The log of changes (who did what, when) — searched, filtered, sorted and page by page, the number of entries on its own. Admins only.
 */
@Path("/api/admin/audit")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class AuditAdminResource {

    /** Never more than this many entries at once — the largest page the table offers. */
    static final int MAX_SIZE = 100;
    private static final String BY_PERSON = "person";
    private static final String ASCENDING = "asc";

    @Inject
    AuditService auditService;

    /**
     * One page of the log, like the tables of Praxisflow — the number of all matching entries comes from {@link #count} (in a long log counting
     * takes longer than a page, so the page shows at once):
     * <ul>
     * <li>{@code q} — text in the name of what was changed or in the person (empty: all)</li>
     * <li>{@code type} — kind ({@code Page}, {@code Media} …) and {@code action} ({@code UPDATED} …); missing: all</li>
     * <li>{@code sort} — {@code time} (default) or {@code person}; {@code dir} — {@code asc} or {@code desc} (default)</li>
     * <li>{@code page} — 0-based; {@code size} — entries per page, 1 to {@value #MAX_SIZE} (default 20)</li>
     * </ul>
     */
    @GET
    public Uni<List<AuditEventDto>> list(@QueryParam("q") @DefaultValue("") final String q,
                                         @QueryParam("type") final String type,
                                         @QueryParam("action") final AuditAction action,
                                         @QueryParam("sort") @DefaultValue("time") final String sort,
                                         @QueryParam("dir") @DefaultValue("desc") final String dir,
                                         @QueryParam("page") @DefaultValue("0") final int page,
                                         @QueryParam("size") @DefaultValue("20") final int size) {
        final AuditQuery query = this.query(q, type, action, BY_PERSON.equals(sort), ASCENDING.equals(dir));
        return this.auditService.findPage(query, Math.max(page, 0), Math.clamp(size, 1, MAX_SIZE));
    }

    /** How many entries match the same {@code q}, {@code type} and {@code action} in all. */
    @GET
    @Path("/count")
    public Uni<Long> count(@QueryParam("q") @DefaultValue("") final String q,
                           @QueryParam("type") final String type,
                           @QueryParam("action") final AuditAction action) {
        final AuditQuery query = this.query(q, type, action, false, false);
        return this.auditService.count(query);
    }

    /** An unknown kind is a mistake of the caller, not "all". */
    private AuditQuery query(final String q, final String type, final AuditAction action, final boolean byPerson, final boolean ascending) {
        final boolean all = type == null || type.isBlank();
        final AuditEntity kind = all ? null : AuditEntity.of(type);
        if (!all && kind == null) {
            throw ApiErrors.badRequest("audit.unknownType");
        }
        return new AuditQuery(q, kind, action, byPerson, ascending);
    }
}
