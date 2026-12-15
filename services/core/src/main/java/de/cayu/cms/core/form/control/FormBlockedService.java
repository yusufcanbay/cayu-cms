package de.cayu.cms.core.form.control;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.form.entity.FormBlocked;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * Counts the spam held off per form and day, so the admin sees whether the protection is enough (no captcha: those are
 * barriers). Only the number — nothing of the sender. Days older than {@link #DAYS} are removed.
 * <p>
 * Counted in memory first and written once a minute: a flood of spam must not become a flood of writes to the database
 * (Fable review 16.11., 8b). What a restart cuts off is at most a minute of counting — only a number for the admin.
 */
@ApplicationScoped
public class FormBlockedService {

    static final int DAYS = 30;
    /**
     * Forms counted at most within a minute: a request from a foreign page is counted before its form is looked up, so made-up ids would each
     * bring their own entry. A website has some forms — beyond this many, further ids are not counted (only a number is lost, no memory).
     */
    static final int MAX_PENDING = 1000;

    /** A form on one day — the counts of a minute may reach over midnight. */
    record FormDay(UUID formId, LocalDate day) {
    }

    /** Held off, not written yet. */
    private final Map<FormDay, Integer> pending = new ConcurrentHashMap<>();

    @Inject
    FormBlockedRepository formBlockedRepository;

    @Inject
    FormRepository formRepository;

    @Inject
    SiteClock siteClock;

    /** One more for this form today — in memory, written with the next minute (write()). */
    public Uni<Void> record(final UUID formId) {
        final FormDay key = new FormDay(formId, this.siteClock.today());
        if (this.pending.containsKey(key) || this.pending.size() < MAX_PENDING) {
            this.pending.merge(key, 1, Integer::sum);
        }
        return Uni.createFrom().voidItem();
    }

    /**
     * The counts of the last minute into the database, each form on its own: one that cannot be saved (a made-up id from a foreign page, a form
     * deleted meanwhile) costs only its own number — it is not counted again, or made-up ids would stay for ever.
     */
    @Scheduled(every = "1m", delayed = "1m")
    Uni<Void> write() {
        // taken out one by one: a count arriving meanwhile starts anew and waits for the next minute
        final Map<FormDay, Integer> taken = new LinkedHashMap<>();
        List.copyOf(this.pending.keySet()).forEach(key -> {
            final Integer count = this.pending.remove(key);
            if (count != null) {
                taken.put(key, count);
            }
        });
        if (taken.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Set<UUID> ids = taken.keySet().stream().map(FormDay::formId).collect(Collectors.toSet());
        final Uni<Set<UUID>> existing = this.existingForms(ids);
        return existing.chain(forms -> this.writeExisting(taken, forms));
    }

    /** Which of the counted ids are forms — one query; made-up ids are dropped before writing, so they never reach the database (or its log). */
    @WithSession
    Uni<Set<UUID>> existingForms(final Set<UUID> ids) {
        return this.formRepository.existingAmong(ids);
    }

    private Uni<Void> writeExisting(final Map<FormDay, Integer> taken, final Set<UUID> forms) {
        final LocalDate first = this.siteClock.today().minusDays(DAYS - 1L);
        final List<Map.Entry<FormDay, Integer>> kept = taken.entrySet().stream().filter(entry -> forms.contains(entry.getKey().formId())).toList();
        if (kept.size() < taken.size()) {
            Log.debugf("spam counts of %d made-up form id(s) dropped", taken.size() - kept.size());
        }
        return Multi.createFrom().iterable(kept)
                .onItem().transformToUniAndConcatenate(entry -> this.saved(entry.getKey(), entry.getValue()))
                .collect().last()
                .call(() -> this.deleteBefore(first))
                .replaceWithVoid();
    }

    private Uni<Void> saved(final FormDay key, final int count) {
        final Uni<Void> counted = this.countUp(key, count);
        return counted.onFailure().recoverWithUni(failure -> {
            Log.debugf("spam count of form %s not saved: %s", key.formId(), failure.getMessage());
            return Uni.createFrom().voidItem();
        });
    }

    /** The day's count up (or its first row). */
    @WithTransaction
    Uni<Void> countUp(final FormDay key, final int count) {
        return this.formBlockedRepository.countUp(key.formId(), key.day(), count)
                .flatMap(updated -> updated > 0 ? Uni.createFrom().voidItem() : this.firstOfDay(key, count));
    }

    /** Days before {@code first} go. */
    @WithTransaction
    Uni<Void> deleteBefore(final LocalDate first) {
        return this.formBlockedRepository.deleteBefore(first).replaceWithVoid();
    }

    /** Held off in the last {@link #DAYS} days, per form (forms without any are left out) — the ones not written yet included. */
    @WithSession
    public Uni<Map<UUID, Integer>> lastDays() {
        final LocalDate first = this.siteClock.today().minusDays(DAYS - 1L);
        final Uni<List<FormBlocked>> rows = this.formBlockedRepository.since(first);
        return rows.map(stored -> this.perForm(stored, first));
    }

    private Map<UUID, Integer> perForm(final List<FormBlocked> rows, final LocalDate first) {
        final Map<UUID, Integer> counts = new LinkedHashMap<>();
        rows.forEach(row -> counts.merge(row.getFormId(), row.getCount(), Integer::sum));
        this.pending.forEach((key, count) -> {
            if (!key.day().isBefore(first)) {
                counts.merge(key.formId(), count, Integer::sum);
            }
        });
        return counts;
    }

    private Uni<Void> firstOfDay(final FormDay key, final int count) {
        final FormBlocked row = new FormBlocked();
        row.setFormId(key.formId());
        row.setDay(key.day());
        row.setCount(count);
        return this.formBlockedRepository.persist(row).replaceWithVoid();
    }
}
