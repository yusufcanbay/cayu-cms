package de.cayu.cms.core.mail.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
                .map(value -> new Server(value.path(HOST).asText(), value.path(PORT).asInt(DEFAULT_PORT),
                        value.path(SECURITY).asText(STARTTLS), this.textOrNull(value, USERNAME),
                        this.secretBox.open(this.textOrNull(value, PASSWORD)), value.path(FROM).asText())));
    }

    /** The server as typed (for a test mail): without a new password the one stored here, else the installation's. */
    public Uni<Server> typed(final MailSettingsDto given) {
        final String username = given.username() == null || given.username().isBlank() ? null : given.username().strip();
        if (given.password() != null) {
            return Uni.createFrom().item(new Server(given.host().strip(), given.port(), given.security(), username,
                    given.password().isEmpty() ? null : given.password(), given.from().strip()));
        }
        return this.stored().map(server -> new Server(given.host().strip(), given.port(), given.security(), username,
                server.map(Server::password).orElse(this.installedPassword.filter(text -> !text.isBlank()).orElse(null)),
                given.from().strip()));
    }

    @WithTransaction
    public Uni<MailSettingsDto> save(final MailSettingsDto given) {
        return this.siteSettingRepository.findById(KEY)
                .flatMap(existing -> {
                    final String sealed = this.sealedPassword(given.password(), existing);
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
                    final SiteSetting setting = existing != null ? existing : new SiteSetting();
                    setting.setKey(KEY);
                    setting.setValue(value);
                    final Uni<SiteSetting> saved = existing != null ? Uni.createFrom().item(setting)
                            : this.siteSettingRepository.persist(setting);
                    return saved.call(ignored -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY));
                })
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

    /** null keeps the stored password, "" removes it, anything else is sealed anew. */
    private String sealedPassword(final String given, final SiteSetting existing) {
        if (given == null) {
            return existing == null ? null : this.textOrNull(existing.getValue(), PASSWORD);
        }
        if (given.isEmpty()) {
            return null;
        }
        return this.secretBox.seal(given);
    }

    private MailSettingsDto toDto(final SiteSetting setting) {
        if (setting == null || setting.getValue() == null) {
            final String username = this.installedUsername.filter(text -> !text.isBlank()).orElse(null);
            final boolean hasPassword = this.installedPassword.filter(text -> !text.isBlank()).isPresent();
            return new MailSettingsDto(this.installedHost, this.installedPort, STARTTLS, username, null, this.installedFrom,
                    hasPassword, INSTALLATION, this.testMode);
        }
        final JsonNode value = setting.getValue();
        // a password sealed with another key cannot be used: it counts as missing, so it is typed in again
        final String sealed = this.textOrNull(value, PASSWORD);
        final boolean hasPassword = sealed != null && this.secretBox.open(sealed) != null;
        return new MailSettingsDto(value.path(HOST).asText(), value.path(PORT).asInt(DEFAULT_PORT), value.path(SECURITY).asText(STARTTLS),
                this.textOrNull(value, USERNAME), null, value.path(FROM).asText(), hasPassword, ADMIN, this.testMode);
    }

    private String textOrNull(final JsonNode value, final String field) {
        final JsonNode node = value == null ? null : value.get(field);
        return node == null || !node.isTextual() || node.asText().isEmpty() ? null : node.asText();
    }
}
