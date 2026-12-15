package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.boundary.PasswordSetupDto;
import de.cayu.cms.core.auth.boundary.PasswordSignInDto;
import de.cayu.cms.core.auth.boundary.SignInWaysDto;
import de.cayu.cms.core.auth.boundary.TotpSetupDto;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Invite;
import de.cayu.cms.core.auth.entity.PasswordLogin;
import de.cayu.cms.core.auth.entity.RecoveryCode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.QrCodes;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.mail.control.SecretBox;

/**
 * Signing in without a passkey: login name + password + a code from an authenticator app, or a recovery code instead of the app code. For
 * computers without a passkey store (Linux) and people without a phone that holds passkeys. Set up with an invitation, like a passkey; a new
 * invitation sets up a new password and app (lost phone, forgotten password) and ends the person's sessions.
 */
@ApplicationScoped
public class PasswordLoginService {

    /** Signing in did not work — the same answer whatever was wrong (name, password or code), so nobody learns which names exist. */
    public static final String SIGN_IN_FAILED = "auth.signInFailed";
    public static final String CONFIRM_FAILED = "auth.confirmFailed";
    private static final String CODE_WRONG = "auth.codeWrong";
    private static final String INVITE_INVALID = "auth.inviteInvalid";
    private static final String TOO_MANY_ATTEMPTS = "auth.tooManyAttempts";
    /** Password + code is the person's only way in: it stays until a passkey is added. */
    static final String LAST_WAY = "auth.passwordLast";

    /** The clock the app codes are checked against — tests move it on ({@link #useClock}). */
    private Clock clock = Clock.systemUTC();

    @ConfigProperty(name = "cayu.product-name", defaultValue = "CaYu CMS")
    String productName;

    @Inject
    SecretBox secretBox;

    @Inject
    InviteService inviteService;

    @Inject
    PasswordLoginRepository loginRepository;

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    RecoveryCodeRepository recoveryCodeRepository;

    @Inject
    WebAuthnCredentialRepository credentialRepository;

    @Inject
    AuditService auditService;

    @Inject
    SignInLimiter limiter;

    @Inject
    PasskeyOnlySettings passkeyOnly;

    /** What the person chose, checked and hashed — stored in the transaction. */
    record Wanted(String loginName, String passwordHash, String totpSecret) {
    }

    /** Set up: the person and the recovery codes, raw — shown once. */
    public record Registered(AppUser user, List<String> recoveryCodes) {
    }

    /** A new secret for the authenticator app of the invited person (nothing stored yet — the setup sends it back with a code). */
    public Uni<TotpSetupDto> totpFor(final String token) {
        final Uni<Void> allowed = this.passkeyOnly.requirePasswordAllowed();
        return allowed
                .chain(() -> this.inviteService.findUsable(token))
                .onItem().ifNull().failWith(NotFoundException::new)
                .map(found -> this.totpSetup(found.getUser().getName()));
    }

    private TotpSetupDto totpSetup(final String account) {
        final String secret = Totp.newSecret();
        final String uri = Totp.uri(this.productName, account, secret);
        return new TotpSetupDto(secret, uri, QrCodes.svg(uri));
    }

    /**
     * Password + code for the person of a valid invitation; the code proves the app has the secret. The invitation is used up with it. A
     * login the person had before is replaced, and their sessions end.
     */
    public Uni<Registered> register(final String token, final PasswordSetupDto dto) {
        final Uni<Void> allowed = this.passkeyOnly.requirePasswordAllowed();
        return allowed.chain(() -> this.registerAllowed(token, dto));
    }

    private Uni<Registered> registerAllowed(final String token, final PasswordSetupDto dto) {
        final long step = this.matchingStep(dto.secret(), dto.code(), 0);
        if (step < 0) {
            return Uni.createFrom().failure(ApiErrors.badRequest(CODE_WRONG));
        }
        final String loginName = normalized(dto.loginName());
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        return invite
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .flatMap(_ -> Workers.blocking(() -> PasswordHashing.hash(dto.password().toCharArray())))
                .flatMap(hash -> this.store(token, new Wanted(loginName, hash, dto.secret()), step));
    }

    /** Hashed and checked: stored with new recovery codes, and the invitation used — once (checked again in the transaction). */
    @WithTransaction
    Uni<Registered> store(final String token, final Wanted wanted, final long step) {
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        return invite
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .call(usable -> this.requireNameFree(wanted.loginName(), usable.getUser().getId()))
                .call(usable -> this.storeLogin(usable.getUser(), wanted, step))
                .invoke(Invite::markUsed)
                .flatMap(usable -> this.replaceRecoveryCodes(usable.getUser()).map(codes -> new Registered(usable.getUser(), codes)))
                .call(registered -> this.auditService.record(AuditAction.CREATED, AuditEntity.PASSWORD_LOGIN, registered.user().getId(),
                        registered.user().getName()))
                .invoke(registered -> Log.infof("user %s: password + code set up with an invitation", registered.user().getId()));
    }

    private Uni<Void> requireNameFree(final String loginName, final UUID userId) {
        final Uni<PasswordLogin> other = this.loginRepository.findByLoginName(loginName);
        return other.invoke(found -> {
            if (found != null && !found.getUserId().equals(userId)) {
                throw ApiErrors.conflict("auth.loginNameTaken");
            }
        }).replaceWithVoid();
    }

    private Uni<Void> storeLogin(final AppUser user, final Wanted wanted, final long step) {
        final Uni<PasswordLogin> existing = this.loginRepository.findById(user.getId());
        return existing.flatMap(found -> {
            if (found == null) {
                final PasswordLogin login = PasswordLogin.of(user, wanted.loginName(), wanted.passwordHash(), this.secretBox.seal(wanted.totpSecret()));
                login.setLastTotpStep(step);
                return this.loginRepository.persist(login).replaceWithVoid();
            }
            found.replace(wanted.loginName(), wanted.passwordHash(), this.secretBox.seal(wanted.totpSecret()));
            found.setLastTotpStep(step);
            // the old password or phone may be in the wrong hands
            user.endSessions();
            return Uni.createFrom().voidItem();
        });
    }

    /** A new secret for the authenticator app of the signed-in person (nothing stored yet — setUp sends it back with a code). */
    @WithSession
    public Uni<TotpSetupDto> totpForUser(final UUID userId) {
        final Uni<Void> allowed = this.passkeyOnly.requirePasswordAllowed();
        return allowed
                .chain(() -> this.appUserRepository.findById(userId))
                .onItem().ifNull().failWith(NotFoundException::new)
                .map(found -> this.totpSetup(found.getName()));
    }

    /**
     * Password + code added later by the signed-in person in "Meine Anmeldung" (ticket #4), or changed: the code proves the app has the secret.
     * Returns the new recovery codes and the session generation — a login replaced ends the person's other sessions.
     */
    public Uni<SetUp> setUp(final UUID userId, final PasswordSetupDto dto) {
        final Uni<Void> allowed = this.passkeyOnly.requirePasswordAllowed();
        return allowed.chain(() -> this.setUpAllowed(userId, dto));
    }

    private Uni<SetUp> setUpAllowed(final UUID userId, final PasswordSetupDto dto) {
        final long step = this.matchingStep(dto.secret(), dto.code(), 0);
        if (step < 0) {
            return Uni.createFrom().failure(ApiErrors.badRequest(CODE_WRONG));
        }
        final String loginName = normalized(dto.loginName());
        final Uni<String> hash = Workers.blocking(() -> PasswordHashing.hash(dto.password().toCharArray()));
        return hash.flatMap(hashed -> this.storeFor(userId, new Wanted(loginName, hashed, dto.secret()), step));
    }

    /** New recovery codes, shown once, and the session generation after the change. */
    public record SetUp(List<String> recoveryCodes, int sessionGeneration) {
    }

    /** Hashed and checked: stored with new recovery codes. */
    @WithTransaction
    Uni<SetUp> storeFor(final UUID userId, final Wanted wanted, final long step) {
        final Uni<AppUser> user = this.appUserRepository.findById(userId);
        return user
                .onItem().ifNull().failWith(NotFoundException::new)
                .call(found -> this.requireNameFree(wanted.loginName(), userId))
                .call(found -> this.storeLogin(found, wanted, step))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.PASSWORD_LOGIN, userId, found.getName()))
                .flatMap(found -> this.replaceRecoveryCodes(found).map(codes -> new SetUp(codes, found.getSessionGeneration())))
                .invoke(_ -> Log.infof("user %s: password + code set up in the account", userId));
    }

    /**
     * Password + code removed by the person — only while a passkey is left (else no way back in). All other sessions end (one may be open on a
     * computer that used the password); returns the new session generation.
     */
    @WithTransaction
    public Uni<Integer> remove(final UUID userId) {
        final Uni<PasswordLogin> login = this.loginRepository.findWithUser(userId);
        return login
                .onItem().ifNull().failWith(NotFoundException::new)
                .call(_ -> this.credentialRepository.countByUser(userId).invoke(passkeys -> {
                    if (passkeys == 0) {
                        throw ApiErrors.conflict(LAST_WAY);
                    }
                }))
                .call(_ -> this.recoveryCodeRepository.deleteByUser(userId))
                .call(_ -> this.loginRepository.deleteRow(userId))
                .call(found -> this.auditService.record(AuditAction.DELETED, AuditEntity.PASSWORD_LOGIN, userId, found.getUser().getName()))
                .invoke(found -> found.getUser().endSessions())
                .invoke(_ -> Log.infof("user %s: password + code removed, other sessions ended", userId))
                .map(found -> found.getUser().getSessionGeneration());
    }

    /** Ten new recovery codes; the old ones are void. */
    private Uni<List<String>> replaceRecoveryCodes(final AppUser user) {
        final List<String> codes = RecoveryCodes.create();
        final List<RecoveryCode> rows = codes.stream().map(code -> RecoveryCode.of(RecoveryCodes.hash(code), user)).toList();
        return this.recoveryCodeRepository.deleteByUser(user.getId())
                .call(_ -> this.recoveryCodeRepository.persist(rows))
                .replaceWith(codes);
    }

    /**
     * Login name, password and code (or recovery code) right: the person, to start a session. While only passkeys are allowed, refused before the name is
     * looked at — the same answer for every name.
     */
    public Uni<AppUser> signIn(final PasswordSignInDto dto, final String client) {
        final Uni<Void> allowed = this.passkeyOnly.requirePasswordAllowed();
        return allowed.chain(() -> this.signInAllowed(dto, client));
    }

    private Uni<AppUser> signInAllowed(final PasswordSignInDto dto, final String client) {
        final String loginName = normalized(dto.loginName());
        if (!this.limiter.allow(loginName, client)) {
            return Uni.createFrom().failure(ApiErrors.tooManyRequests(TOO_MANY_ATTEMPTS));
        }
        final Uni<PasswordLogin> login = this.findLogin(loginName);
        return login
                .flatMap(found -> Workers.blocking(() -> passwordMatches(found, dto.password())).map(matches -> {
                    if (!matches) {
                        Log.infof("sign-in with password refused");
                        throw ApiErrors.badRequest(SIGN_IN_FAILED);
                    }
                    return found.getUserId();
                }))
                .flatMap(userId -> this.acceptCode(userId, dto.code(), SIGN_IN_FAILED));
    }

    @WithSession
    Uni<PasswordLogin> findLogin(final String loginName) {
        return this.loginRepository.findByLoginName(loginName);
    }

    /** An unknown name takes as long as a wrong password: the time says nothing either. */
    private static boolean passwordMatches(final PasswordLogin login, final String password) {
        final char[] typed = password.toCharArray();
        if (login == null) {
            PasswordHashing.spendTime(typed);
            return false;
        }
        return PasswordHashing.matches(typed, login.getPasswordHash());
    }

    /** Confirming a protected action with the app code (or a recovery code) of the signed-in person. */
    public Uni<Void> confirm(final UUID userId, final String code, final String client) {
        final Uni<Void> allowed = this.passkeyOnly.requirePasswordAllowed();
        return allowed.chain(() -> this.confirmAllowed(userId, code, client));
    }

    private Uni<Void> confirmAllowed(final UUID userId, final String code, final String client) {
        if (!this.limiter.allow(userId.toString(), client)) {
            return Uni.createFrom().failure(ApiErrors.tooManyRequests(TOO_MANY_ATTEMPTS));
        }
        return this.acceptCode(userId, code, CONFIRM_FAILED).replaceWithVoid();
    }

    /**
     * The app code of this moment (each counts once) or one of the recovery codes (used up with it); otherwise refused with {@code failure}.
     */
    @WithTransaction
    Uni<AppUser> acceptCode(final UUID userId, final String code, final String failure) {
        final Uni<PasswordLogin> login = this.loginRepository.findWithUser(userId);
        return login
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(failure))
                .flatMap(found -> {
                    final String secret = this.totpSecretOf(found);
                    final long step = this.matchingStep(secret, code, found.getLastTotpStep());
                    if (step >= 0) {
                        found.setLastTotpStep(step);
                        return Uni.createFrom().item(found.getUser());
                    }
                    return this.useRecoveryCode(found.getUser(), code, failure);
                });
    }

    /**
     * The secret of the app, opened; a plain one from before V5 is sealed now (saved with the transaction). Null when it cannot be opened (the
     * session key changed): no app code fits then, the person needs a recovery code or a new invitation.
     */
    private String totpSecretOf(final PasswordLogin login) {
        final String stored = login.getTotpSecret();
        if (SecretBox.isSealed(stored)) {
            return this.secretBox.open(stored);
        }
        login.setTotpSecret(this.secretBox.seal(stored));
        Log.infof("user %s: app secret sealed", login.getUserId());
        return stored;
    }

    private Uni<AppUser> useRecoveryCode(final AppUser user, final String code, final String failure) {
        final String normalized = RecoveryCodes.normalized(code);
        if (normalized == null) {
            Log.infof("user %s: app code refused", user.getId());
            return Uni.createFrom().failure(ApiErrors.badRequest(failure));
        }
        final Uni<Long> deleted = this.recoveryCodeRepository.deleteOfUser(RecoveryCodes.hash(normalized), user.getId());
        return deleted.map(count -> {
            if (count == 0) {
                Log.infof("user %s: recovery code refused", user.getId());
                throw ApiErrors.badRequest(failure);
            }
            Log.warnf("user %s: signed in with a recovery code", user.getId());
            return user;
        });
    }

    /** How the person can sign in — for "Meine Anmeldung" and the confirmation dialog. */
    @WithSession
    public Uni<SignInWaysDto> signInWays(final UUID userId) {
        final Uni<Long> passkeys = this.credentialRepository.countByUser(userId);
        return passkeys.flatMap(count -> this.loginRepository.findById(userId).flatMap(login -> {
            if (login == null) {
                return Uni.createFrom().item(new SignInWaysDto(count, false, null, 0));
            }
            return this.recoveryCodeRepository.countByUser(userId).map(codes -> new SignInWaysDto(count, true, login.getLoginName(), codes));
        }));
    }

    /** New recovery codes for the person (the old ones are void) — e.g. when the paper is lost or most are used. */
    @WithTransaction
    public Uni<List<String>> newRecoveryCodes(final UUID userId) {
        final Uni<PasswordLogin> login = this.loginRepository.findWithUser(userId);
        return login
                .onItem().ifNull().failWith(NotFoundException::new)
                .flatMap(found -> this.replaceRecoveryCodes(found.getUser())
                        .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.PASSWORD_LOGIN, userId, found.getUser().getName())))
                .invoke(_ -> Log.infof("user %s: new recovery codes", userId));
    }

    /** For tests (through the CDI proxy, so a method and not the field). */
    void useClock(final Clock clock) {
        this.clock = clock;
    }

    /** -1 for a code that is not right or a secret that is no Base32. */
    private long matchingStep(final String secret, final String code, final long lastUsed) {
        if (secret == null) {
            // sealed with another key: unreadable, no code fits it
            return -1;
        }
        try {
            return Totp.matchingStep(secret, code.strip(), this.clock.instant(), lastUsed);
        } catch (final IllegalArgumentException notBase32) {
            // a secret the admin did not hand out: no code fits it
            return -1;
        }
    }

    private static String normalized(final String loginName) {
        return loginName.strip().toLowerCase(Locale.ROOT);
    }
}
