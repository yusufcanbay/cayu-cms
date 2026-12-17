package de.cayu.cms.core.event.control;

import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;

/**
 * Rights per category (ticket #32): a person of the editorial team with categories changes only the dates of these; without categories all dates —
 * unless the person has areas (ticket #34): the dates belong to the whole website, so then none. Checked on the server for every request.
 */
@ApplicationScoped
public class EventRights {

    /** A date outside the person's categories (or no dates for them at all). */
    public static final String OUTSIDE = "events.outside";
    /** The categories themselves belong to the whole website. */
    public static final String WHOLE_ONLY = "events.wholeOnly";

    @Inject
    AppUserRepository appUserRepository;

    /** The dates the person asking may change. */
    @WithSession
    public Uni<EventScope> of(final SecurityIdentity identity) {
        final UUID userId = UserIds.parse(identity.getPrincipal().getName());
        if (identity.hasRole(Role.ADMIN_NAME) || userId == null) {
            return Uni.createFrom().item(EventScope.ALL);
        }
        final Uni<AppUser> user = this.appUserRepository.findById(userId);
        return user.map(found -> {
            if (found == null) {
                return EventScope.ALL;
            }
            if (!found.getEventCategories().isEmpty()) {
                return new EventScope(false, Set.copyOf(found.getEventCategories()));
            }
            if (!found.getAreaPages().isEmpty()) {
                return new EventScope(false, Set.of());
            }
            return EventScope.ALL;
        });
    }

    /** Refused (403) unless the person may change every date — for the categories. */
    public Uni<Void> requireAll(final SecurityIdentity identity) {
        final Uni<EventScope> scope = this.of(identity);
        return scope.invoke(found -> {
            if (!found.all()) {
                throw ApiErrors.forbidden(WHOLE_ONLY);
            }
        }).replaceWithVoid();
    }

    /** A new date with the categories {@code after}: a person with categories gives it one of theirs and no other. */
    public static void requireNew(final EventScope scope, final Set<UUID> after, final String who) {
        requireChange(scope, true, Set.of(), after, who);
    }

    /**
     * A change of an existing date from the categories {@code before} to {@code after}: a person with categories keeps one of theirs on the date and
     * adds or removes only theirs. A date without a category belongs to the whole website, so it is not theirs.
     */
    public static void requireChange(final EventScope scope, final Set<UUID> before, final Set<UUID> after, final String who) {
        requireChange(scope, false, before, after, who);
    }

    private static void requireChange(final EventScope scope, final boolean isNew, final Set<UUID> before, final Set<UUID> after, final String who) {
        if (scope.all()) {
            return;
        }
        // a new date has no categories yet; an existing one without any is the whole website's (not the person's)
        final boolean wasTheirs = isNew || scope.covers(before);
        final boolean staysTheirs = scope.covers(after);
        final boolean touchesOthers = before.stream().filter(category -> !after.contains(category)).anyMatch(category -> !scope.categories().contains(category))
                || after.stream().filter(category -> !before.contains(category)).anyMatch(category -> !scope.categories().contains(category));
        if (!wasTheirs || !staysTheirs || touchesOthers) {
            Log.debugf("date refused: outside the categories of %s", who);
            throw ApiErrors.forbidden(OUTSIDE);
        }
    }
}
