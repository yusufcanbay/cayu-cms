package de.cayu.cms.core.auth.control;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.boundary.UserCreateDto;
import de.cayu.cms.core.auth.boundary.UserDto;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.auth.entity.PasswordLogin;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.auth.entity.UserMail;
import de.cayu.cms.core.auth.entity.WebAuthnCredential;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.event.control.EventCategoryRepository;

/**
 * People and their invitations. There is always at least one admin; nobody removes themselves. The owner (who set CaYu up) stays: other
 * admins cannot remove them, take ADMIN away, invite them anew or remove their devices — only they hand it over.
 */
@ApplicationScoped
public class UserService {

    /** Only the owner hands over. */
    private static final String OWNER_ONLY = "users.ownerOnly";
    /** The owner's account is changed only by the owner; the owner stays admin and is not removed. */
    private static final String OWNER_PROTECTED = "users.owner";
    /** The owner is handed over only to an admin who can sign in. */
    private static final String OWNER_NEEDS_ADMIN = "users.ownerNeedsAdmin";
    /** Only ADMIN or EDITOR are chosen (OWNER is handed over). */
    private static final String ROLE_NOT_CHOOSABLE = "users.role";

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    WebAuthnCredentialRepository credentialRepository;

    @Inject
    PasswordLoginRepository passwordLoginRepository;

    @Inject
    OidcLoginRepository oidcLoginRepository;

    @Inject
    InviteService inviteService;

    @Inject
    SetupCode setupCode;

    @Inject
    AuditService auditService;

    @Inject
    PageRepository pageRepository;

    @Inject
    EventCategoryRepository eventCategoryRepository;

    @Inject
    UserMailRepository userMailRepository;

    /** A new person with the invitation token, raw — returned once — and whether the warning address hears of it (only for an admin). */
    public record Invited(UserDto user, String inviteToken, Optional<AdminChange> change) {
    }

    /** A new invitation, and whether the warning address hears of it (only for an admin). */
    public record Invitation(String inviteToken, Optional<AdminChange> change) {
    }

    /** A person after a change, and the change among the admins it made, if any. */
    public record Updated(UserDto user, Optional<AdminChange> change) {
    }

    /**
     * The person behind a session, or null — for every request (RoleAugmentor) and for signing in. Runs before any
     * resource method, so it opens its own session.
     */
    @WithSession
    public Uni<AppUser> findForSession(final UUID id) {
        return this.appUserRepository.findById(id);
    }

    /** How many admins can sign in (a passkey or password + code). */
    @WithSession
    public Uni<Long> adminsWhoCanSignIn() {
        return this.appUserRepository.countAdminsWhoCanSignIn();
    }

    /** Setup stays open until an admin can sign in (a passkey or password + code) — an aborted setup locks nobody out. */
    @WithTransaction
    public Uni<Boolean> setupRequired() {
        return this.appUserRepository.countAdminsWhoCanSignIn().map(count -> count == 0);
    }

    /** Admin with the setup code, only while no admin can sign in. */
    @WithTransaction
    public Uni<Invited> setup(final String code, final String name) {
        return this.appUserRepository.countAdminsWhoCanSignIn()
                .invoke(count -> {
                    if (count > 0 || !this.setupCode.matches(code)) {
                        throw ApiErrors.badRequest("auth.setupInvalid");
                    }
                })
                // an owner from an aborted setup (nobody could sign in) hands over to the new one: there is only one
                .flatMap(_ -> this.appUserRepository.findOwner())
                .invoke(before -> {
                    if (before != null) {
                        before.stopBeingOwner();
                    }
                })
                .call(_ -> this.appUserRepository.flush())
                .flatMap(_ -> this.createWithInvite(name, Role.ADMIN, null, true));
    }

    @WithTransaction
    public Uni<List<UserDto>> findAll(final UUID me) {
        final Uni<List<AppUser>> users = this.appUserRepository.listWithRoles();
        final Uni<Map<UUID, String>> mails = this.userMailRepository.listAll()
                .map(found -> found.stream().collect(Collectors.toMap(UserMail::getUserId, UserMail::getAddress)));
        final Uni<Map<UUID, Instant>> invites = this.inviteService.openUntil();
        final Uni<Set<UUID>> connected = this.oidcLoginRepository.listUserIds();
        return connected.flatMap(withOidc -> invites.flatMap(openUntil -> mails.flatMap(addresses -> users.flatMap(all -> this.passwordLoginRepository.listAll()
                .map(logins -> logins.stream().map(PasswordLogin::getUserId).collect(Collectors.toSet()))
                .flatMap(withPassword -> this.credentialRepository.listWithUsers()
                        .map(credentials -> {
                            final Map<UUID, List<WebAuthnCredential>> byUser = credentials.stream()
                                    .collect(Collectors.groupingBy(credential -> credential.getUser().getId()));
                            return all.stream()
                                    .sorted(Comparator.comparing(AppUser::getName, String.CASE_INSENSITIVE_ORDER))
                                    .map(user -> this.toDto(user, byUser.getOrDefault(user.getId(), List.of()), withPassword.contains(user.getId()),
                                            withOidc.contains(user.getId()), me, addresses.get(user.getId()), openUntil.get(user.getId())))
                                    .toList();
                        }))))));
    }

    @WithTransaction
    public Uni<Invited> create(final UserCreateDto dto, final UUID me) {
        if (!Role.MAIN.contains(dto.role())) {
            return Uni.createFrom().failure(ApiErrors.badRequest(ROLE_NOT_CHOOSABLE));
        }
        final Uni<Invited> invited = this.createWithInvite(dto.name(), dto.role(), me, false);
        return invited.invoke(created -> Log.infof("user %s invited (role %s)", created.user().id(), dto.role()));
    }

    /** New invitation for an existing person, e.g. for another device or a lost one. */
    @WithTransaction
    public Uni<Invitation> invite(final UUID id, final UUID me) {
        final Uni<AppUser> user = this.find(id);
        return user
                // a new invitation is a new device for that account: for the owner only from the owner
                .invoke(found -> requireNotOthersOwner(found, me))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, found.getName()))
                .flatMap(found -> this.inviteService.create(found).map(token -> new Invitation(token, adminOnly(found, AdminChange.Kind.NEW_DEVICE))))
                .invoke(_ -> Log.infof("user %s: new invitation (another device), older open ones void", id));
    }

    /** The person's open invitation withdrawn (ticket #3): the link sent no longer opens the account; the person and their sign-ins stay. */
    @WithTransaction
    public Uni<UserDto> withdrawInvite(final UUID id, final UUID me) {
        final Uni<AppUser> user = this.find(id);
        return user
                .invoke(found -> requireNotOthersOwner(found, me))
                .call(_ -> this.inviteService.voidOpen(id))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, found.getName()))
                .invoke(_ -> Log.infof("user %s: open invitation withdrawn", id))
                .flatMap(found -> this.toDto(found, me));
    }

    @WithTransaction
    public Uni<Updated> update(final UUID id, final UserCreateDto dto, final UUID me) {
        if (!Role.MAIN.contains(dto.role())) {
            return Uni.createFrom().failure(ApiErrors.badRequest(ROLE_NOT_CHOOSABLE));
        }
        return this.find(id)
                .invoke(user -> {
                    if (user.isOwner() && dto.role() != Role.ADMIN) {
                        throw ApiErrors.conflict(OWNER_PROTECTED);
                    }
                })
                .call(user -> this.keepAnAdmin(user, dto.role(), id))
                .flatMap(user -> this.change(user, dto, me));
    }

    @WithTransaction
    public Uni<Optional<AdminChange>> delete(final UUID id, final UUID me) {
        if (Objects.equals(id, me)) {
            return Uni.createFrom().failure(ApiErrors.conflict("users.self"));
        }
        return this.find(id)
                .invoke(user -> {
                    if (user.isOwner()) {
                        throw ApiErrors.conflict(OWNER_PROTECTED);
                    }
                })
                .call(user -> user.isAdmin() ? this.requireOtherAdmin(id) : Uni.createFrom().voidItem())
                .call(_ -> this.appUserRepository.deleteRow(id))
                .call(user -> this.auditService.record(AuditAction.DELETED, AuditEntity.USER, id, user.getName()))
                .invoke(_ -> Log.infof("user %s deleted", id))
                .map(user -> adminOnly(user, AdminChange.Kind.REMOVED));
    }

    /**
     * Hands the owner over to another admin who can sign in — only the owner does that (or a command on the server, {@link #makeOwner}).
     */
    @WithTransaction
    public Uni<AdminChange> handOverOwner(final UUID id, final UUID me) {
        if (me == null) {
            // the admin token is nobody — not the owner
            return Uni.createFrom().failure(ApiErrors.conflict(OWNER_ONLY));
        }
        final Uni<AppUser> owner = this.find(me);
        return owner
                .invoke(current -> {
                    if (!current.isOwner() || Objects.equals(id, me)) {
                        throw ApiErrors.conflict(OWNER_ONLY);
                    }
                })
                .flatMap(current -> this.find(id).call(next -> this.requireAdminWhoCanSignIn(next))
                        .invoke(_ -> current.stopBeingOwner())
                        // the old owner's row first: at most one owner (ux_user_role_one_owner)
                        .call(_ -> this.appUserRepository.flush())
                        .invoke(AppUser::becomeOwner))
                .call(next -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, next.getName()))
                .invoke(_ -> Log.infof("owner handed over from user %s to user %s", me, id))
                .map(next -> new AdminChange(AdminChange.Kind.OWNER, next.getName()));
    }

    private Uni<Updated> change(final AppUser user, final UserCreateDto dto, final UUID me) {
        final String name = dto.name().strip();
        final Optional<AdminChange> change = roleChange(user.isAdmin(), dto.role() == Role.ADMIN, name);
        user.setName(name);
        user.setMainRole(dto.role());
        final Uni<Void> audited = this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, user.getId(), name);
        return audited
                .invoke(() -> Log.infof("user %s updated (role %s)", user.getId(), dto.role()))
                .flatMap(_ -> this.toDto(user, me))
                .map(changed -> new Updated(changed, change));
    }

    /** Other areas for a person of the editorial team (ticket #34) — none: the whole website again. Admins have no areas. */
    @WithTransaction
    public Uni<UserDto> setAreas(final UUID id, final Set<UUID> pages, final UUID me) {
        final Uni<AppUser> user = this.find(id);
        return user
                .invoke(found -> {
                    if (found.isAdmin()) {
                        throw ApiErrors.badRequest("users.areasOnlyEditor");
                    }
                })
                .call(_ -> this.requirePages(pages))
                .invoke(found -> found.setAreaPages(pages))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, found.getName()))
                .invoke(_ -> Log.infof("user %s: %d areas", id, pages.size()))
                .flatMap(found -> this.toDto(found, me));
    }

    /** Other categories of dates for a person of the editorial team (ticket #32) — none: all dates again. Admins have all. */
    @WithTransaction
    public Uni<UserDto> setEventCategories(final UUID id, final Set<UUID> categories, final UUID me) {
        final Uni<AppUser> user = this.find(id);
        return user
                .invoke(found -> {
                    if (found.isAdmin()) {
                        throw ApiErrors.badRequest("users.categoriesOnlyEditor");
                    }
                })
                .call(_ -> this.requireEventCategories(categories))
                .invoke(found -> found.setEventCategories(categories))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, found.getName()))
                .invoke(_ -> Log.infof("user %s: %d event categories", id, categories.size()))
                .flatMap(found -> this.toDto(found, me));
    }

    /** The person's own mail address for the mails of the review (ticket #8) — empty: none. */
    @WithTransaction
    public Uni<UserDto> setMail(final UUID id, final String address, final UUID me) {
        final String given = address == null ? "" : address.strip();
        if (!given.isEmpty() && !TextRules.EMAIL_PATTERN.matcher(given).matches()) {
            return Uni.createFrom().failure(ApiErrors.badRequest("users.mail"));
        }
        final Uni<AppUser> user = this.find(id);
        return user
                .call(_ -> this.storeMail(id, given))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, found.getName()))
                .invoke(_ -> Log.infof("user %s: mail address %s", id, given.isEmpty() ? "removed" : "set"))
                .call(_ -> this.userMailRepository.flush())
                .flatMap(found -> this.toDto(found, me));
    }

    /** The address instead of the one before; empty: none. */
    private Uni<Void> storeMail(final UUID id, final String address) {
        final Uni<Long> removed = this.userMailRepository.deleteOf(id);
        if (address.isEmpty()) {
            return removed.replaceWithVoid();
        }
        return removed.flatMap(_ -> this.userMailRepository.persist(UserMail.of(id, address))).replaceWithVoid();
    }

    /** Whether a person of the editorial team may review (role REVIEWER, ticket #8) — admins may anyway. */
    @WithTransaction
    public Uni<UserDto> setReviewer(final UUID id, final boolean reviewer, final UUID me) {
        final Uni<AppUser> user = this.find(id);
        return user
                .invoke(found -> {
                    if (found.isAdmin()) {
                        throw ApiErrors.badRequest("users.reviewerOnlyEditor");
                    }
                    found.setReviewer(reviewer);
                })
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, found.getName()))
                .invoke(_ -> Log.infof("user %s: reviewer %s", id, reviewer))
                .flatMap(found -> this.toDto(found, me));
    }

    private Uni<Void> requirePages(final Set<UUID> pages) {
        if (pages.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<Long> found = this.pageRepository.countByIds(pages);
        return found.invoke(count -> {
            if (count != pages.size()) {
                throw ApiErrors.badRequest("users.areaUnknown");
            }
        }).replaceWithVoid();
    }

    private Uni<Void> requireEventCategories(final Set<UUID> categories) {
        if (categories.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<Long> found = this.eventCategoryRepository.countByIds(categories);
        return found.invoke(count -> {
            if (count != categories.size()) {
                throw ApiErrors.badRequest("users.categoryUnknown");
            }
        }).replaceWithVoid();
    }

    /** Emergency from the server (CayuMain owner "Name"): this admin becomes the owner, e.g. when the owner is gone. */
    @WithTransaction
    public Uni<String> makeOwner(final String name) {
        final String trimmed = name == null ? "" : name.strip();
        final Uni<AppUser> admin = this.appUserRepository.findAdminByName(trimmed);
        return admin
                .onItem().ifNull().failWith(() -> new IllegalArgumentException("no admin with this name"))
                .flatMap(next -> this.appUserRepository.findOwner()
                        .invoke(before -> {
                            if (before != null) {
                                before.stopBeingOwner();
                            }
                        })
                        .call(_ -> this.appUserRepository.flush())
                        .invoke(_ -> next.becomeOwner())
                        .replaceWith(next))
                .call(next -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, next.getId(), next.getName()))
                // security relevant: someone with access to the server changed who the owner is
                .invoke(next -> Log.warnf("owner set from the server: user %s", next.getId()))
                .map(AppUser::getName);
    }

    /** What the warning address hears of when the role of a person changes: only a step into or out of ADMIN. */
    static Optional<AdminChange> roleChange(final boolean wasAdmin, final boolean isAdmin, final String name) {
        if (wasAdmin == isAdmin) {
            return Optional.empty();
        }
        if (isAdmin) {
            return Optional.of(new AdminChange(AdminChange.Kind.BECAME_ADMIN, name));
        }
        return Optional.of(new AdminChange(AdminChange.Kind.NO_LONGER_ADMIN, name));
    }

    /** The change for this person if they are an admin — editors are not mailed about. */
    private static Optional<AdminChange> adminOnly(final AppUser user, final AdminChange.Kind kind) {
        if (!user.isAdmin()) {
            return Optional.empty();
        }
        return Optional.of(new AdminChange(kind, user.getName()));
    }

    /** The owner's account is theirs alone: another admin may not change its ways in. */
    static void requireNotOthersOwner(final AppUser user, final UUID me) {
        if (user.isOwner() && !Objects.equals(user.getId(), me)) {
            throw ApiErrors.conflict(OWNER_PROTECTED);
        }
    }

    private Uni<Void> requireAdminWhoCanSignIn(final AppUser user) {
        if (!user.isAdmin()) {
            return Uni.createFrom().failure(ApiErrors.conflict(OWNER_NEEDS_ADMIN));
        }
        final Uni<Long> canSignIn = this.appUserRepository.countIfCanSignIn(user.getId());
        return canSignIn
                .invoke(able -> {
                    if (able == 0) {
                        throw ApiErrors.conflict(OWNER_NEEDS_ADMIN);
                    }
                })
                .replaceWithVoid();
    }

    private Uni<Invited> createWithInvite(final String name, final Role role, final UUID me, final boolean owner) {
        final AppUser user = new AppUser();
        user.setName(name.strip());
        user.setMainRole(role);
        if (owner) {
            user.becomeOwner();
        }
        return this.appUserRepository.persist(user)
                .call(saved -> this.auditService.record(AuditAction.CREATED, AuditEntity.USER, saved.getId(), saved.getName()))
                .flatMap(saved -> this.inviteService.create(saved).map(token -> {
                    final UserDto invited = this.toDto(saved, List.of(), false, false, me, null, this.inviteService.untilFromNow());
                    return new Invited(invited, token, adminOnly(saved, AdminChange.Kind.BECAME_ADMIN));
                }));
    }

    /** An admin who becomes an editor: only while another admin is left. */
    private Uni<Void> keepAnAdmin(final AppUser user, final Role role, final UUID id) {
        if (user.isAdmin() && role != Role.ADMIN) {
            return this.requireOtherAdmin(id);
        }
        return Uni.createFrom().voidItem();
    }

    /**
     * Removing or demoting an admin who can sign in (passkey or password + code) needs another admin who can — admins with only an open
     * invitation do not count. An admin who cannot sign in can always go: that locks nobody out.
     */
    private Uni<Void> requireOtherAdmin(final UUID id) {
        final Uni<Long> canSignIn = this.appUserRepository.countIfCanSignIn(id);
        return canSignIn
                .flatMap(able -> able == 0 ? Uni.createFrom().item(1L) : this.appUserRepository.countOtherAdminsWhoCanSignIn(id))
                .invoke(admins -> {
                    if (admins == 0) {
                        throw ApiErrors.conflict("users.lastAdmin");
                    }
                })
                .replaceWithVoid();
    }

    private Uni<AppUser> find(final UUID id) {
        return this.appUserRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    /** One person with their passkeys and password login, for the answer after a change. */
    private Uni<UserDto> toDto(final AppUser user, final UUID me) {
        final Uni<List<WebAuthnCredential>> credentials = this.credentialRepository.findByUser(user.getId());
        final Uni<Map<UUID, Instant>> invites = this.inviteService.openUntil();
        final Uni<OidcLogin> connection = this.oidcLoginRepository.findByUser(user.getId());
        return connection.flatMap(oidc -> invites.flatMap(openUntil -> credentials.flatMap(found -> this.passwordLoginRepository.findById(user.getId())
                .flatMap(login -> this.userMailRepository.findById(user.getId())
                        .map(mail -> this.toDto(user, found, login != null, oidc != null, me, mail == null ? null : mail.getAddress(),
                                openUntil.get(user.getId())))))));
    }

    private UserDto toDto(final AppUser user, final List<WebAuthnCredential> credentials, final boolean password, final boolean oidc, final UUID me,
                          final String mail, final Instant inviteUntil) {
        final Instant lastUsed = credentials.stream().map(WebAuthnCredential::getLastUsedAt).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        return new UserDto(user.getId(), user.getName(), user.getMainRole(), user.isOwner(), credentials.size(), password, oidc, lastUsed, user.getId().equals(me),
                Set.copyOf(user.getAreaPages()), mail, user.isReviewer(), Set.copyOf(user.getEventCategories()), inviteUntil);
    }
}
