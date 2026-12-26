package de.cayu.cms.core.review.control;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageRevisionRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.review.boundary.ReviewDto;
import de.cayu.cms.core.review.boundary.ReviewOverviewDto;
import de.cayu.cms.core.review.entity.PageRejection;
import de.cayu.cms.core.review.entity.PageReview;

/**
 * Four-eyes principle (ticket #8), off by default. When on, the editorial team hands a page in for review; who has the role REVIEWER publishes
 * it or refuses it with a reason — not the one who changed it last. Admins may publish anything, also their own changes. Nothing else that is
 * live at once (taking a page off, deleting a published one, a new address) is left to the editorial team.
 */
@ApplicationScoped
public class ReviewService {

    /** The longest text the log keeps as the label of an event (column audit_event.label). */
    public static final int MAX_LABEL = 200;
    /** Handing in and refusing are done by a person (the admin token is nobody: no name for the mails, no one to ask). */
    private static final String PERSON_ONLY = "review.personOnly";

    @Inject
    ReviewSettings reviewSettings;

    @Inject
    PageReviewRepository pageReviewRepository;

    @Inject
    PageRejectionRepository pageRejectionRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    PageService pageService;

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    AuditService auditService;

    /** What happened, for the mails after the transaction: the page, its title, who handed it in, who acted, the reason of a refusal. */
    public record Event(UUID pageId, String title, UUID submittedBy, UUID actor, String reason) {
    }

    /** Whether the person may review: admins and the role REVIEWER. */
    public static boolean reviewer(final SecurityIdentity identity) {
        return identity.hasRole(Role.ADMIN_NAME) || identity.hasRole(Role.REVIEWER_NAME);
    }

    /** Publishing directly: with the switch on only reviewers, and they not their own change (admins may). */
    @WithSession
    public Uni<Void> requireMayPublish(final SecurityIdentity identity, final UUID pageId) {
        final Uni<Boolean> enabled = this.reviewSettings.enabled();
        return enabled.flatMap(on -> {
            if (!on || identity.hasRole(Role.ADMIN_NAME)) {
                return Uni.createFrom().voidItem();
            }
            if (!identity.hasRole(Role.REVIEWER_NAME)) {
                return Uni.createFrom().failure(ApiErrors.forbidden("review.submitInstead"));
            }
            final UUID me = UserIds.parse(identity.getPrincipal().getName());
            final Uni<UUID> last = this.pageRevisionRepository.lastChangedBy(pageId);
            return last.invoke(author -> {
                if (Objects.equals(author, me)) {
                    throw ApiErrors.forbidden("review.ownChange");
                }
            }).replaceWithVoid();
        });
    }

    /** Taking a page off, deleting a published one, a new address of a published one, a postal address or a medium the website shows: with the switch on only reviewers. */
    @WithSession
    public Uni<Void> requireMayChangeLive(final SecurityIdentity identity) {
        final Uni<Boolean> enabled = this.reviewSettings.enabled();
        return enabled.invoke(on -> {
            if (on && !reviewer(identity)) {
                throw ApiErrors.forbidden("review.liveReviewersOnly");
            }
        }).replaceWithVoid();
    }

    /**
     * A change to the draft that would be live at once — a published language view removed or given another address (view → slug, as saved), or another
     * date of a post online ({@code postDate}, null: it stays): with the switch on only reviewers.
     */
    @WithSession
    public Uni<Void> requireNoLiveChange(final SecurityIdentity identity, final UUID pageId, final Map<String, String> slugs, final LocalDate postDate) {
        final Uni<Page> page = this.findPage(pageId);
        return page.flatMap(found -> {
            final boolean postOnline = found.getType() == PageType.POST && found.getStatus() == PageStatus.PUBLISHED;
            final boolean dateLive = postOnline && postDate != null && !postDate.equals(found.getPostDate());
            final boolean addressLive = found.getTranslations().entrySet().stream()
                    .filter(view -> view.getValue().isPublished())
                    .anyMatch(view -> !slugs.containsKey(view.getKey()) || !Objects.equals(slugs.get(view.getKey()), view.getValue().getSlug()));
            if (!addressLive && !dateLive) {
                return Uni.createFrom().voidItem();
            }
            return this.requireMayChangeLive(identity);
        });
    }

    /** Deleting a page that is online: with the switch on only reviewers; a draft the editorial team may delete. */
    @WithSession
    public Uni<Void> requireMayDelete(final SecurityIdentity identity, final UUID pageId) {
        final Uni<Page> page = this.findPage(pageId);
        return page.flatMap(found -> {
            if (found.getStatus() != PageStatus.PUBLISHED) {
                return Uni.createFrom().voidItem();
            }
            return this.requireMayChangeLive(identity);
        });
    }

    /** Hands the page in: it waits for a reviewer; an earlier refusal is over. */
    @WithTransaction
    public Uni<Event> submit(final SecurityIdentity identity, final UUID pageId) {
        final UUID me = UserIds.parse(identity.getPrincipal().getName());
        if (me == null) {
            return Uni.createFrom().failure(ApiErrors.conflict(PERSON_ONLY));
        }
        final Uni<Boolean> enabled = this.reviewSettings.enabled();
        return enabled
                .invoke(on -> {
                    if (!on) {
                        throw ApiErrors.conflict("review.off");
                    }
                })
                .flatMap(_ -> this.findPage(pageId))
                .invoke(page -> {
                    if (page.getStatus() == PageStatus.PUBLISHED && !page.hasUnpublishedChanges()) {
                        throw ApiErrors.conflict("review.nothingToReview");
                    }
                })
                .call(_ -> this.pageReviewRepository.deleteOf(pageId))
                .call(_ -> this.pageRejectionRepository.deleteOf(pageId))
                .call(_ -> this.pageReviewRepository.persist(PageReview.of(pageId, me, Instant.now())))
                .flatMap(this.pageService::pageLabel)
                .call(title -> this.auditService.record(AuditAction.SUBMITTED, AuditEntity.PAGE, pageId, title))
                .invoke(_ -> Log.infof("page %s handed in for review", pageId))
                .map(title -> new Event(pageId, title, me, me, null));
    }

    /** Refuses the page with a reason: it no longer waits, the reason stays at it until it is handed in again. */
    @WithTransaction
    public Uni<Event> reject(final SecurityIdentity identity, final UUID pageId, final String reason) {
        final UUID me = UserIds.parse(identity.getPrincipal().getName());
        if (!reviewer(identity)) {
            return Uni.createFrom().failure(ApiErrors.forbidden("review.reviewersOnly"));
        }
        if (me == null) {
            return Uni.createFrom().failure(ApiErrors.conflict(PERSON_ONLY));
        }
        final String text = reason == null ? "" : reason.strip();
        if (!fitsAsReason(text)) {
            return Uni.createFrom().failure(ApiErrors.badRequest("review.reason"));
        }
        final Uni<PageReview> waiting = this.pageReviewRepository.findById(pageId);
        return waiting
                .onItem().ifNull().failWith(() -> ApiErrors.conflict("review.notWaiting"))
                .flatMap(review -> this.findPage(pageId)
                        .call(_ -> this.pageReviewRepository.deleteOf(pageId))
                        .call(_ -> this.pageRejectionRepository.deleteOf(pageId))
                        .call(_ -> this.pageRejectionRepository.persist(PageRejection.of(pageId, me, Instant.now(), text)))
                        .flatMap(this.pageService::pageLabel)
                        .call(title -> this.auditService.record(AuditAction.REJECTED, AuditEntity.PAGE, pageId, shortLabel(title, text)))
                        .invoke(_ -> Log.infof("page %s: review refused", pageId))
                        .map(title -> new Event(pageId, title, review.getSubmittedBy(), me, text)));
    }

    /** The page is online: it no longer waits, a refusal is over. Who had handed it in hears of it (null: nobody had). */
    @WithTransaction
    public Uni<Event> published(final SecurityIdentity identity, final UUID pageId) {
        final UUID me = UserIds.parse(identity.getPrincipal().getName());
        final Uni<PageReview> waiting = this.pageReviewRepository.findById(pageId);
        return waiting.flatMap(review -> this.pageRejectionRepository.deleteOf(pageId)
                .flatMap(_ -> {
                    if (review == null) {
                        return Uni.createFrom().nullItem();
                    }
                    return this.pageReviewRepository.deleteOf(pageId)
                            .flatMap(_ -> this.findPage(pageId))
                            .flatMap(this.pageService::pageLabel)
                            .map(title -> new Event(pageId, title, review.getSubmittedBy(), me, null));
                }));
    }

    /** The review of one page, for its editor. */
    @WithSession
    public Uni<ReviewDto> of(final SecurityIdentity identity, final UUID pageId) {
        final Uni<Boolean> enabled = this.reviewSettings.enabled();
        return enabled.flatMap(on -> this.pageReviewRepository.findById(pageId)
                .flatMap(review -> this.pageRejectionRepository.findById(pageId)
                        .flatMap(rejection -> this.pageRevisionRepository.lastChangedBy(pageId)
                                .flatMap(last -> this.toDto(identity, on, review, rejection, last)))));
    }

    /** Whether the switch is on, whether the person asking reviews, and which pages wait — for the list of pages. */
    @WithSession
    public Uni<ReviewOverviewDto> overview(final SecurityIdentity identity) {
        final Uni<Boolean> enabled = this.reviewSettings.enabled();
        return enabled.flatMap(on -> this.pageReviewRepository.listAll()
                .map(waiting -> new ReviewOverviewDto(on, reviewer(identity), waiting.stream().map(PageReview::getPageId).toList())));
    }

    private Uni<ReviewDto> toDto(final SecurityIdentity identity, final boolean on, final PageReview review, final PageRejection rejection,
                                 final UUID lastChangedBy) {
        final Set<UUID> people = new HashSet<>();
        if (review != null) {
            people.add(review.getSubmittedBy());
        }
        if (rejection != null) {
            people.add(rejection.getRejectedBy());
        }
        final Uni<Map<UUID, String>> names = this.appUserRepository.namesById(people);
        return names.map(found -> {
            final UUID me = UserIds.parse(identity.getPrincipal().getName());
            final boolean own = me != null && Objects.equals(lastChangedBy, me);
            final boolean mayPublish = !on || identity.hasRole(Role.ADMIN_NAME) || (identity.hasRole(Role.REVIEWER_NAME) && !own);
            ReviewDto.Waiting waiting = null;
            if (review != null) {
                waiting = new ReviewDto.Waiting(found.get(review.getSubmittedBy()), review.getSubmittedAt());
            }
            ReviewDto.Rejected rejected = null;
            if (rejection != null) {
                rejected = new ReviewDto.Rejected(found.get(rejection.getRejectedBy()), rejection.getRejectedAt(), rejection.getReason());
            }
            return new ReviewDto(on, mayPublish, reviewer(identity), waiting, rejected);
        });
    }

    /** Title and reason for the log, cut to what it keeps. */
    public static String shortLabel(final String title, final String reason) {
        final String label = title + ": " + reason;
        if (label.length() <= MAX_LABEL) {
            return label;
        }
        return label.substring(0, MAX_LABEL - 1) + "…";
    }

    private Uni<Page> findPage(final UUID id) {
        return this.pageRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    /** A reason for refusing, already trimmed: not empty, at most {@link PageRejection#MAX_REASON} characters. */
    static boolean fitsAsReason(final String text) {
        return !text.isEmpty() && text.length() <= PageRejection.MAX_REASON;
    }
}
