package de.cayu.cms.core.health.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.health.boundary.WarningsDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Where the mails of a warning go: the address set in the admin (setting {@value #KEY}) — or, without one, the mail address of the website's main
 * address. Not part of an export: a copy of the website on another server warns its own people.
 */
@ApplicationScoped
public class WarningSettings {

    public static final String KEY = "warnings";
    /** The name in the setting {@value #KEY}. */
    private static final String TO = "to";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithTransaction
    public Uni<WarningsDto> get() {
        return this.current();
    }

    @WithTransaction
    public Uni<WarningsDto> save(final WarningsDto given) {
        final String to = given.to() == null ? "" : given.to().strip();
        final Uni<?> stored;
        if (to.isEmpty()) {
            stored = this.siteSettingRepository.deleteById(KEY);
        } else {
            final ObjectNode value = this.objectMapper.createObjectNode().put(TO, to);
            stored = this.siteSettingRepository.upsert(KEY, value);
        }
        return stored
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("warnings: address %s", to.isEmpty() ? "of the main address" : "set"))
                .chain(this::current);
    }

    /** The address the next warning goes to, null when there is none at all. */
    @WithSession
    public Uni<String> recipient() {
        return this.current().map(WarningSettings::recipientOf);
    }

    private static String recipientOf(final WarningsDto warnings) {
        if (!warnings.to().isEmpty()) {
            return warnings.to();
        }
        return warnings.defaultTo();
    }

    private Uni<WarningsDto> current() {
        final Uni<SiteSetting> own = this.siteSettingRepository.findById(KEY);
        return own.flatMap(setting -> this.withDefault(setting == null ? "" : setting.getValue().path(TO).asText("")));
    }

    private Uni<WarningsDto> withDefault(final String to) {
        final Uni<SiteSetting> addresses = this.siteSettingRepository.findById(AddressService.KEY);
        return addresses.map(setting -> new WarningsDto(to, mainMail(setting)));
    }

    /** The mail address of the main address, null without one. */
    private static String mainMail(final SiteSetting addresses) {
        final ObjectNode main = AddressService.book(addresses).main();
        final String mail = main == null ? "" : main.path(ContactField.EMAIL.key()).asText("");
        return mail.isEmpty() ? null : mail;
    }
}
