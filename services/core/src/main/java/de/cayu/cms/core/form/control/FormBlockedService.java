package de.cayu.cms.core.form.control;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.form.entity.FormBlocked;
import de.cayu.cms.core.publish.control.SiteConfig;

/**
 * Counts the spam held off per form and day, so the admin sees whether the protection is enough (no captcha: those are
 * barriers). Only the number — nothing of the sender. Days older than {@link #DAYS} are removed.
 */
@ApplicationScoped
public class FormBlockedService {

    static final int DAYS = 30;
    @Inject
    FormBlockedRepository formBlockedRepository;

    @Inject
    SiteConfig siteConfig;

    /** One more for this form today; a failure (e.g. two at the same moment) only costs the count. */
    public Uni<Void> record(final UUID formId) {
        final LocalDate today = LocalDate.now(this.siteConfig.timeZone());
        final LocalDate first = today.minusDays(DAYS - 1L);
        final Uni<Void> counted = this.countUp(formId, today, first);
        return counted.onFailure().recoverWithUni(failure -> {
            Log.debugf("spam count of form %s not saved: %s", formId, failure.getMessage());
            return Uni.createFrom().voidItem();
        });
    }

    /** Today's count up by one (or the day's first row); days before {@code first} go. */
    @WithTransaction
    Uni<Void> countUp(final UUID formId, final LocalDate today, final LocalDate first) {
        return this.formBlockedRepository.countUp(formId, today)
                .flatMap(updated -> updated > 0 ? Uni.createFrom().voidItem() : this.firstOfDay(formId, today))
                .call(() -> this.formBlockedRepository.deleteBefore(first));
    }

    /** Held off in the last {@link #DAYS} days, per form (forms without any are left out). */
    @WithSession
    public Uni<Map<UUID, Integer>> lastDays() {
        final LocalDate first = LocalDate.now(this.siteConfig.timeZone()).minusDays(DAYS - 1L);
        final Uni<List<FormBlocked>> rows = this.formBlockedRepository.since(first);
        return rows.map(this::perForm);
    }

    private Map<UUID, Integer> perForm(final List<FormBlocked> rows) {
        final Map<UUID, Integer> counts = new LinkedHashMap<>();
        rows.forEach(row -> counts.merge(row.getFormId(), row.getCount(), Integer::sum));
        return counts;
    }

    private Uni<Void> firstOfDay(final UUID formId, final LocalDate today) {
        final FormBlocked row = new FormBlocked();
        row.setFormId(formId);
        row.setDay(today);
        row.setCount(1);
        return this.formBlockedRepository.persist(row).replaceWithVoid();
    }
}
