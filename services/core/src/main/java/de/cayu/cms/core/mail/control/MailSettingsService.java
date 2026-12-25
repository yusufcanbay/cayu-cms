package de.cayu.cms.core.mail.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.mail.boundary.MailSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The mail server set in the admin (site setting "mail", password sealed by {@link SecretBox}) — or, as long as none is
 * set there, the one of the installation (CAYU_SMTP_*, read by the Quarkus mailer). Changing it needs no restart.
 */
@ApplicationScoped
public class MailSettingsService {

    public static final String KEY = "mail";
    public static final String ADMIN = "admin";
    public static final String INSTALLATION = "installation";
    /** Names in the setting {@value #KEY}; the password is kept sealed (SecretBox). */
    private static final String HOST = "host";
    private static final String PORT = "port";
    private static final String SECURITY = "security";
    private static final String USERNAME = "username";
    private static final String PASSWORD = "password";
    private static final String FROM = "from";
    /** The default way to the mail server: plain connection, then encrypted (port 587). */
    private static final String STARTTLS = "starttls";
    private static final int DEFAULT_PORT = 587;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SecretBox secretBox;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @ConfigProperty(name = "quarkus.mailer.mock", defaultValue = "false")
    boolean testMode;

    @ConfigProperty(name = "quarkus.mailer.host", defaultValue = "localhost")
    String installedHost;

    @ConfigProperty(name = "quarkus.mailer.port", defaultValue = "587")
    int installedPort;

    @ConfigProperty(name = "quarkus.mailer.username")
    Optional<String> installedUsername;

    @ConfigProperty(name = "quarkus.mailer.password")
    Optional<String> installedPassword;

    @ConfigProperty(name = "quarkus.mailer.from", defaultValue = "website@localhost")
    String installedFrom;

    /** A mail server with its password in plain — only for sending, never handed out. */
    public record Server(String host, int port, String security, String username, String password, String from) {
    }

    public boolean isTestMode() {
        return this.testMode;
    }

    /** What the admin shows: the server set there, else the one of the installation — never a password. */
    @WithTransaction
    public Uni<MailSettingsDto> get() {
        return this.siteSettingRepository.findById(KEY).map(this::toDto);
    }

    /** The server set in the admin, if there is one (else the mails go out over the installation's). */
    @WithSession
    public Uni<Optional<Server>> stored() {
        return this.siteSettingRepository.findById(KEY).map(setting -> Optional.ofNullable(setting)
                .map(SiteSetting::getValue)
                .map(value -> new Server(value.path(HOST).asString(), value.path(PORT).asInt(DEFAULT_PORT),
                        value.path(SECURITY).asString(STARTTLS), this.textOrNull(value, USERNAME),
                        this.secretBox.open(this.textOrNull(value, PASSWORD)), value.path(FROM).asString())));
    }

    /**
     * The server as typed (for a test mail): without a new password the one stored here, else the installation's — but only for the server
     * it was given for, so a changed host or port never takes a stored password somewhere else.
     */
    public Uni<Server> typed(final MailSettingsDto given) {
        final String username = TextRules.strippedOrNull(given.username());
        final String host = given.host().strip();
        if (given.password() != null) {
            return Uni.createFrom().item(new Server(host, given.port(), given.security(), username,
                    given.password().isEmpty() ? null : given.password(), given.from().strip()));
        }
        return this.stored().map(server -> new Server(host, given.port(), given.security(), username,
                this.keptPassword(server, host, given.port()), given.from().strip()));
    }

    /** The stored password (or the installation's, when none is stored) if it was given for this host and port; else none. */
    private String keptPassword(final Optional<Server> stored, final String host, final int port) {
        if (stored.isPresent()) {
            final Server server = stored.get();
            if (sameServer(server.host(), server.port(), host, port)) {
                return server.password();
            }
            return null;
        }
        if (sameServer(this.installedHost, this.installedPort, host, port)) {
            return this.passwordOfInstallation().orElse(null);
        }
        return null;
    }

    private static boolean sameServer(final String host, final int port, final String otherHost, final int otherPort) {
        return host != null && host.strip().equalsIgnoreCase(otherHost) && port == otherPort;
    }

    /** The setting as stored: the server, the sender and the password sealed (the stored one kept when none is typed). */
    private ObjectNode value(final MailSettingsDto given, final SiteSetting existing) {
        final String sealed = this.sealedPassword(given, existing);
        final ObjectNode value = this.objectMapper.createObjectNode()
                .put(HOST, given.host().strip())
                .put(PORT, given.port())
                .put(SECURITY, given.security())
                .put(FROM, given.from().strip());
        final String username = given.username() == null ? "" : given.username().strip();
        if (!username.isEmpty()) {
            value.put(USERNAME, username);
        }
        if (sealed != null) {
            value.put(PASSWORD, sealed);
        }
        return value;
    }

    @WithTransaction
    public Uni<MailSettingsDto> save(final MailSettingsDto given) {
        // the stored setting first: an empty password keeps the one there
        return this.siteSettingRepository.findById(KEY)
                .flatMap(existing -> this.siteSettingRepository.upsert(KEY, this.value(given, existing)))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(_ -> Log.infof("mail server saved: %s:%s (%s)", given.host(), given.port(), given.security()))
                .map(this::toDto);
    }

    /** Back to the mail server of the installation. */
    @WithTransaction
    public Uni<MailSettingsDto> reset() {
        return this.siteSettingRepository.deleteById(KEY)
                .call(deleted -> deleted ? this.auditService.record(AuditAction.DELETED, AuditEntity.SITE_SETTING, KEY) : Uni.createFrom().voidItem())
                .invoke(_ -> Log.infof("mail server: back to the one of the installation"))
                .map(ignored -> this.toDto(null));
    }

    /**
     * The password as SecretBox.resealed keeps it — spaces at its ends belong to it. The one of before is only kept for the same host and port:
     * whoever changes the server types the password again.
     */
    private String sealedPassword(final MailSettingsDto given, final SiteSetting existing) {
        final String before = this.sealedBefore(existing, given.host().strip(), given.port());
        return this.secretBox.resealed(given.password(), before);
    }

    /** The password used until now for this host and port, sealed: the stored one — saved for the first time, the installation's. */
    private String sealedBefore(final SiteSetting existing, final String host, final int port) {
        if (existing == null || existing.getValue() == null) {
            if (!sameServer(this.installedHost, this.installedPort, host, port)) {
                return null;
            }
            return this.passwordOfInstallation().map(this.secretBox::seal).orElse(null);
        }
        final JsonNode value = existing.getValue();
        if (!sameServer(value.path(HOST).asString(null), value.path(PORT).asInt(DEFAULT_PORT), host, port)) {
            return null;
        }
        return this.textOrNull(value, PASSWORD);
    }

    private Optional<String> passwordOfInstallation() {
        return this.installedPassword.filter(text -> !text.isBlank());
    }

    private MailSettingsDto toDto(final SiteSetting setting) {
        if (setting == null || setting.getValue() == null) {
            final String username = this.installedUsername.filter(text -> !text.isBlank()).orElse(null);
            final boolean hasPassword = this.passwordOfInstallation().isPresent();
            return new MailSettingsDto(this.installedHost, this.installedPort, STARTTLS, username, null, this.installedFrom,
                    hasPassword, INSTALLATION, this.testMode);
        }
        final JsonNode value = setting.getValue();
        // a password sealed with another key cannot be used: it counts as missing, so it is typed in again
        final String sealed = this.textOrNull(value, PASSWORD);
        final boolean hasPassword = sealed != null && this.secretBox.open(sealed) != null;
        return new MailSettingsDto(value.path(HOST).asString(), value.path(PORT).asInt(DEFAULT_PORT), value.path(SECURITY).asString(STARTTLS),
                this.textOrNull(value, USERNAME), null, value.path(FROM).asString(), hasPassword, ADMIN, this.testMode);
    }

    private String textOrNull(final JsonNode value, final String field) {
        final JsonNode node = value == null ? null : value.get(field);
        if (node == null || !node.isString() || node.asString().isEmpty()) {
            return null;
        }
        return node.asString();
    }
}
