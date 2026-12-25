package de.cayu.cms.core.auth.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.boundary.UserCreateDto;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Role;

/**
 * Emergency access from the server (never over the internet): an invitation for the admin with this name — e.g. after
 * losing the only passkey — or, if there is none, for a new admin.
 */
@ApplicationScoped
public class RecoveryService {

    /** Result: the invitation token and whether the person is new. */
    public record Recovery(String name, String inviteToken, boolean created) {
    }

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    InviteService inviteService;

    @Inject
    AuditService auditService;

    @WithTransaction
    public Uni<Recovery> recover(final String name) {
        final String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > UserCreateDto.MAX_NAME) {
            return Uni.createFrom().failure(new IllegalArgumentException("name required (at most " + UserCreateDto.MAX_NAME + " characters)"));
        }
        return this.appUserRepository.findAdminByName(trimmed)
                .flatMap(existing -> {
                    if (existing != null) {
                        return this.inviteService.create(existing).map(token -> new Recovery(existing.getName(), token, false));
                    }
                    final AppUser user = new AppUser();
                    user.setName(trimmed);
                    user.setMainRole(Role.ADMIN);
                    return this.appUserRepository.persist(user)
                            .flatMap(saved -> this.inviteService.create(saved).map(token -> new Recovery(saved.getName(), token, true)));
                })
                .call(recovery -> this.auditService.record(AuditAction.CREATED, AuditEntity.RECOVERY, recovery.name(), recovery.name()))
                // security relevant: someone with access to the server created a way in
                .invoke(recovery -> Log.warnf("recovery: invitation link created for %s admin", recovery.created() ? "a new" : "an existing"));
    }
}
