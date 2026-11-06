package de.cayu.cms.core.auth.control;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.auth.entity.WebAuthnCredential;
import de.cayu.cms.core.common.ApiErrors;

/**
 * People and their invitations. There is always at least one admin; nobody removes themselves.
 */
@ApplicationScoped
public class UserService {


    @Inject
    AppUserRepository appUserRepository;

    @Inject
    WebAuthnCredentialRepository credentialRepository;

    @Inject
    InviteService inviteService;

    @Inject
    SetupCode setupCode;

    @Inject
    AuditService auditService;

    /** Invitation token, raw — returned once. */
    public record Invited(UserDto user, String inviteToken) {
    }

    /**
     * The person behind a session, or null — for every request (RoleAugmentor) and for signing in. Runs before any
     * resource method, so it opens its own session.
     */
    @WithSession
    public Uni<AppUser> findForSession(final UUID id) {
        return this.appUserRepository.findById(id);
    }

    /** How many admins can sign in (have a passkey). */
    @WithSession
    public Uni<Long> adminsWithPasskey() {
        return this.appUserRepository.countAdminsWithPasskey();
    }

    /** Setup stays open until an admin can sign in (has a passkey) — an aborted setup locks nobody out. */
    @WithTransaction
    public Uni<Boolean> setupRequired() {
        return this.appUserRepository.countAdminsWithPasskey().map(count -> count == 0);
    }

    /** Admin with the setup code, only while no admin can sign in. */
    @WithTransaction
    public Uni<Invited> setup(final String code, final String name) {
        return this.appUserRepository.countAdminsWithPasskey()
                .invoke(count -> {
                    if (count > 0 || !this.setupCode.matches(code)) {
                        throw ApiErrors.badRequest("auth.setupInvalid");
                    }
                })
                .flatMap(_ -> this.createWithInvite(name, Role.ADMIN, null));
    }

    @WithTransaction
    public Uni<List<UserDto>> findAll(final UUID me) {
        return this.appUserRepository.listAll()
                .flatMap(users -> this.credentialRepository.listWithUsers()
                        .map(credentials -> {
                            final Map<UUID, List<WebAuthnCredential>> byUser = credentials.stream()
                                    .collect(Collectors.groupingBy(credential -> credential.getUser().getId()));
                            return users.stream()
                                    .sorted(Comparator.comparing(AppUser::getName, String.CASE_INSENSITIVE_ORDER))
                                    .map(user -> this.toDto(user, byUser.getOrDefault(user.getId(), List.of()), me))
                                    .toList();
                        }));
    }

    @WithTransaction
    public Uni<Invited> create(final UserCreateDto dto, final UUID me) {
        final Uni<Invited> invited = this.createWithInvite(dto.name(), dto.role(), me);
        return invited.invoke(created -> Log.infof("user %s invited (role %s)", created.user().id(), dto.role()));
    }

    /** New invitation for an existing person, e.g. for another device or a lost one. */
    @WithTransaction
    public Uni<String> invite(final UUID id) {
        final Uni<AppUser> user = this.find(id);
        return user
                .flatMap(this.inviteService::create)
                .invoke(_ -> Log.infof("user %s: new invitation (another device)", id));
    }

    @WithTransaction
    public Uni<UserDto> update(final UUID id, final UserCreateDto dto, final UUID me) {
        return this.find(id)
                .call(user -> this.keepAnAdmin(user, dto.role(), id))
                .invoke(user -> {
                    user.setName(dto.name().strip());
                    user.setRole(dto.role());
                })
                .call(user -> this.auditService.record(AuditAction.UPDATED, AuditEntity.USER, id, user.getName()))
                .invoke(_ -> Log.infof("user %s updated (role %s)", id, dto.role()))
                .flatMap(user -> this.credentialRepository.findByUser(id).map(credentials -> this.toDto(user, credentials, me)));
    }

    @WithTransaction
    public Uni<Void> delete(final UUID id, final UUID me) {
        if (Objects.equals(id, me)) {
            return Uni.createFrom().failure(ApiErrors.conflict("users.self"));
        }
        return this.find(id)
                .call(user -> user.getRole() == Role.ADMIN ? this.requireOtherAdmin(id) : Uni.createFrom().voidItem())
                .call(_ -> this.appUserRepository.deleteRow(id))
                .call(user -> this.auditService.record(AuditAction.DELETED, AuditEntity.USER, id, user.getName()))
                .invoke(_ -> Log.infof("user %s deleted", id))
                .replaceWithVoid();
    }

    private Uni<Invited> createWithInvite(final String name, final Role role, final UUID me) {
        final AppUser user = new AppUser();
        user.setName(name.strip());
        user.setRole(role);
        return this.appUserRepository.persist(user)
                .call(saved -> this.auditService.record(AuditAction.CREATED, AuditEntity.USER, saved.getId(), saved.getName()))
                .flatMap(saved -> this.inviteService.create(saved)
                        .map(token -> new Invited(this.toDto(saved, List.of(), me), token)));
    }

    /**
     * Removing or demoting an admin who can sign in (has a passkey) needs another admin who can — admins with only an
     * open invitation do not count. An admin without passkey can always go: that locks nobody out.
     */
    /** An admin who becomes an editor: only while another admin is left. */
    private Uni<Void> keepAnAdmin(final AppUser user, final Role role, final UUID id) {
        if (user.getRole() == Role.ADMIN && role != Role.ADMIN) {
            return this.requireOtherAdmin(id);
        }
        return Uni.createFrom().voidItem();
    }

    private Uni<Void> requireOtherAdmin(final UUID id) {
        return this.credentialRepository.countByUser(id)
                .flatMap(passkeys -> passkeys == 0 ? Uni.createFrom().item(1L) : this.appUserRepository.countOtherAdminsWithPasskey(id))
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

    private UserDto toDto(final AppUser user, final List<WebAuthnCredential> credentials, final UUID me) {
        final Instant lastUsed = credentials.stream().map(WebAuthnCredential::getLastUsedAt).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        return new UserDto(user.getId(), user.getName(), user.getRole(), credentials.size(), lastUsed, user.getId().equals(me));
    }
}
