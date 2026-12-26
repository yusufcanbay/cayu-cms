package de.cayu.cms.core.review.control;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.UserMailRepository;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.auth.entity.UserMail;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.MailMessages;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * The mails of the review (ticket #8), to the people's own addresses (who gave one): a page handed in → the reviewers; refused or published →
 * who handed it in. Sent after the change is saved; a mail that fails is logged and changes nothing.
 */
@ApplicationScoped
public class ReviewMail {

    private static final String LINE = "\n";

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    UserMailRepository userMailRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MailSender mailSender;

    @Inject
    SiteConfig siteConfig;

    /** Subject and first lines of a mail. */
    private record Texts(String subject, String text) {
    }

    private enum Kind {
        SUBMITTED,
        REJECTED,
        PUBLISHED
    }

    /** To the reviewers (admins and REVIEWER) — not to the one who handed it in. */
    public Uni<Void> submitted(final ReviewService.Event event) {
        final Uni<List<String>> to = this.reviewersBut(event.submittedBy());
        return this.send(to, Kind.SUBMITTED, event);
    }

    /** To who handed it in, with the reason. */
    public Uni<Void> rejected(final ReviewService.Event event) {
        final Uni<List<String>> to = this.addressesOf(List.of(event.submittedBy()));
        return this.send(to, Kind.REJECTED, event);
    }

    /** To who handed it in — null: the page had not been handed in, nobody waits for word. */
    public Uni<Void> published(final ReviewService.Event event) {
        if (event == null) {
            return Uni.createFrom().voidItem();
        }
        final Uni<List<String>> to = this.addressesOf(List.of(event.submittedBy()));
        return this.send(to, Kind.PUBLISHED, event);
    }

    /** The same for several pages that went online together, one mail after another. */
    public Uni<Void> allPublished(final List<ReviewService.Event> events) {
        return Multi.createFrom().iterable(events)
                .onItem().transformToUniAndConcatenate(this::published)
                .collect().asList()
                .replaceWithVoid();
    }

    @WithSession
    Uni<List<String>> reviewersBut(final UUID submitter) {
        final Uni<List<AppUser>> users = this.appUserRepository.listWithRoles();
        return users.flatMap(all -> {
            final List<UUID> reviewers = all.stream()
                    .filter(user -> user.getRoles().contains(Role.ADMIN) || user.getRoles().contains(Role.REVIEWER))
                    .map(AppUser::getId)
                    .filter(id -> !Objects.equals(id, submitter))
                    .toList();
            return this.addressesOf(reviewers);
        });
    }

    @WithSession
    Uni<List<String>> addressesOf(final List<UUID> users) {
        final Uni<List<UserMail>> mails = this.userMailRepository.listOf(users);
        return mails.map(found -> found.stream().map(UserMail::getAddress).toList());
    }

    private Uni<Void> send(final Uni<List<String>> addresses, final Kind kind, final ReviewService.Event event) {
        return addresses.flatMap(to -> {
            if (to.isEmpty()) {
                Log.debugf("review mail %s of page %s: nobody with an address", kind, event.pageId());
                return Uni.createFrom().voidItem();
            }
            final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
            return site.flatMap(settings -> this.sendAll(to, kind, event, settings));
        }).onFailure().recoverWithUni(error -> {
            // the review is saved; only the mail about it is missing
            Log.warnf("review mail not sent (%s)", MailSender.failureOf(error));
            return Uni.createFrom().voidItem();
        });
    }

    private Uni<Void> sendAll(final List<String> to, final Kind kind, final ReviewService.Event event, final SiteSettingsDto site) {
        final MailMessages texts = SiteTexts.mail(site.defaultLanguage());
        final String link = this.siteConfig.baseUrl() + "/admin/pages/" + event.pageId();
        final Texts mailText = switch (kind) {
            case SUBMITTED -> new Texts(texts.reviewSubmittedSubject(event.title()), texts.reviewSubmittedText(event.title(), site.name()));
            case REJECTED -> new Texts(texts.reviewRejectedSubject(event.title()), texts.reviewRejectedText(event.title(), event.reason()));
            case PUBLISHED -> new Texts(texts.reviewPublishedSubject(event.title()), texts.reviewPublishedText(event.title(), site.name()));
        };
        final String body = mailText.text() + LINE + LINE + texts.reviewFooter(link) + LINE;
        Uni<Void> chain = Uni.createFrom().voidItem();
        for (final String address : to) {
            final Mail mail = Mail.withText(address, mailText.subject(), body);
            chain = chain.call(() -> this.mailSender.send(mail));
        }
        return chain.invoke(() -> Log.infof("review mail %s of page %s: %d recipient(s)", kind, event.pageId(), to.size()));
    }
}
