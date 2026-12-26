package de.cayu.cms.core.version.control;

import tools.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.accessibility.control.StatementService;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.export.control.ExportService;
import de.cayu.cms.core.export.control.ImportService;
import de.cayu.cms.core.export.control.SiteBackups;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.FrameSettings;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.sitetemplate.control.CurrentTemplate;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.sitetemplate.control.SiteTemplateExport;

/**
 * A new version of the website, worked on while the one online stays as it is: started, the website is kept as an export ({@link ParkedSite}) and
 * emptied — but its forms stay (hidden in the admin) and keep taking the answers of the website outside, which nothing changes until the new version
 * goes online. The new version starts empty, so the admin offers the templates or an empty start, as for a new website; media, people, own page
 * templates, the mail server and the country are the same for both.
 * <ul>
 *     <li>{@link #goOnline}: the new version replaces the old one outside — its complete pages published, the old forms gone; the old website stays as
 *     a backup on the server.</li>
 *     <li>{@link #back}: the new version is kept as an own template (nothing lost), the website online comes back as it was, under its ids.</li>
 * </ul>
 */
@ApplicationScoped
public class SiteVersions {

    /** A new version is worked on already — or none, for going online or back. */
    private static final String STARTED = "version.started";
    private static final String NOT_STARTED = "version.notStarted";
    /** Starting, going online or back runs already (a double click, a second admin, an import from WordPress). */
    private static final String BUSY = "version.busy";
    /** Settings of the website online the new one does not take over: its pages are gone (the design stays until a template brings its own). */
    private static final List<String> LEFT = List.of(SiteSettingsService.HOME_PAGE, SiteSettingsService.SIGN_LANGUAGE, StatementService.KEY, SiteLaunch.KEY,
            CurrentTemplate.KEY, FooterJson.DRAFT, FooterJson.PUBLISHED);

    @Inject
    ParkedSite parkedSite;

    @Inject
    ExportService exportService;

    @Inject
    ImportService importService;

    @Inject
    SiteBackups siteBackups;

    @Inject
    SiteTemplateExport siteTemplateExport;

    @Inject
    SiteLaunch siteLaunch;

    @Inject
    PageRepository pageRepository;

    @Inject
    FormRepository formRepository;

    @Inject
    MenuService menuService;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    RegistrationSettings registrationSettings;

    @Inject
    FrameSettings frameSettings;

    @Inject
    AuditService auditService;

    /**
     * Only one of start, going online and back at a time: each checks first and acts afterwards, so two at once could both pass the check — a second
     * start would export the website already emptied over the kept one. In memory: one core per installation.
     */
    private final AtomicBoolean busy = new AtomicBoolean();

    /** Whether a new version is worked on, since when. */
    public record Status(boolean started, String since) {
    }

    public Uni<Status> status() {
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked.map(found -> found.map(SiteVersions::started).orElse(new Status(false, null)));
    }

    /** Without its time (an entry damaged or written by hand): none, not the word "null". */
    private static Status started(final ParkedSite.Parked parked) {
        if (parked.since() == null) {
            return new Status(true, null);
        }
        return new Status(true, parked.since().toString());
    }

    /** Keeps the website online and empties the admin for the new version. */
    public Uni<Void> start() {
        return this.alone(this::started);
    }

    private Uni<Void> started() {
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked
                .invoke(found -> {
                    if (found.isPresent()) {
                        throw ApiErrors.conflict(STARTED);
                    }
                })
                .chain(() -> this.exportService.export(true))
                .flatMap(file -> Workers.blocking(() -> this.moved(file, this.parkedSite.file())))
                .chain(this::emptied)
                .invoke(() -> Log.infof("new version of the website started, the website online kept"));
    }

    /** The website online remembered, its forms kept, the rest out — in one transaction. */
    @WithTransaction
    Uni<Void> emptied() {
        final Uni<List<Form>> forms = this.formRepository.listAll();
        final Uni<SiteSetting> site = this.siteSettingRepository.findById(SiteSettingsService.SITE);
        return forms.flatMap(found -> site.flatMap(setting -> this.parkedSite.remember(this.ids(found), this.valueOf(setting))))
                // pages take their translations, versions and menu entries with them (ON DELETE CASCADE)
                .chain(() -> this.pageRepository.deleteAll())
                .chain(() -> this.menuService.replace(Menu.MAIN, List.of()))
                .chain(() -> this.menuService.replace(Menu.FOOTER, List.of()))
                .chain(() -> Multi.createFrom().iterable(LEFT)
                        .onItem().transformToUniAndConcatenate(key -> this.siteSettingRepository.deleteById(key))
                        .collect().last())
                .chain(() -> this.auditService.record(AuditAction.CREATED, AuditEntity.SITE_SETTING, ParkedSite.KEY));
    }

    /**
     * The new version outside: its complete pages online, the old forms gone, the old website kept as a backup; which pages went online. Published
     * first, forgotten last: fails the launch, the website online is still kept and going online can be tried again.
     */
    public Uni<SiteLaunch.Launched> goOnline() {
        return this.alone(this::wentOnline);
    }

    private Uni<SiteLaunch.Launched> wentOnline() {
        final Uni<ParkedSite.Parked> parked = this.required();
        return parked.flatMap(found -> this.siteLaunch.launch()
                .call(() -> this.unparked(found))
                .call(() -> Workers.blocking(this::adopted))
                .invoke(launched -> Log.infof("new version of the website online: %d pages", launched.published())));
    }

    /** The old website into the backups; not there, the new one is online all the same (a later start replaces the file). */
    private Path adopted() {
        final Path file = this.parkedSite.file();
        try {
            return this.siteBackups.adopt(file);
        } catch (final UncheckedIOException exception) {
            Log.warnf(exception, "website online before not kept as a backup, still at %s", file);
            return file;
        }
    }

    /** The old forms out and the website online forgotten — in one transaction; the website outside is written again afterwards. */
    @WithTransaction
    Uni<Void> unparked(final ParkedSite.Parked parked) {
        return Multi.createFrom().iterable(parked.forms())
                .onItem().transformToUniAndConcatenate(id -> this.formRepository.deleteRow(id))
                .collect().last()
                .chain(() -> this.parkedSite.forget())
                // only now: they are not kept with the old website, so going back would have found them without their pages
                .chain(() -> this.registrationSettings.forgetMissingPage())
                .chain(() -> this.frameSettings.forgetMissingPages())
                .chain(() -> this.auditService.record(AuditAction.PUBLISHED, AuditEntity.SITE_SETTING, ParkedSite.KEY));
    }

    /**
     * The new version kept as an own template named {@code name} (if it has pages; null: not kept), then the website online back as it was; the key of
     * the template, null if none was made.
     */
    public Uni<String> back(final String name) {
        return this.alone(() -> this.wentBack(name));
    }

    private Uni<String> wentBack(final String name) {
        final Uni<ParkedSite.Parked> parked = this.required();
        return parked.flatMap(found -> this.kept(name)
                .call(() -> this.importService.restore(this.parkedSite.file(), found.forms()))
                .call(() -> this.forgotten())
                .call(() -> Workers.blocking(() -> this.deleted(this.parkedSite.file())))
                .invoke(() -> Log.infof("new version of the website put aside, the website online back")));
    }

    @WithTransaction
    Uni<Void> forgotten() {
        return this.parkedSite.forget().chain(() -> this.auditService.record(AuditAction.RESTORED, AuditEntity.SITE_SETTING, ParkedSite.KEY));
    }

    /** The new version as an own template, its key — an empty one needs none, nor one put aside without a name (null). */
    private Uni<String> kept(final String name) {
        if (name == null) {
            return Uni.createFrom().nullItem();
        }
        final Uni<Long> pages = this.pageCount();
        return pages.flatMap(count -> {
            if (count == 0) {
                return Uni.createFrom().nullItem();
            }
            return this.siteTemplateExport.save(name, "");
        });
    }

    @WithSession
    Uni<Long> pageCount() {
        return this.pageRepository.count();
    }

    /** {@code work} unless another of start, online, back runs (409); free again when it ends, however. */
    private <T> Uni<T> alone(final Supplier<Uni<T>> work) {
        return Uni.createFrom().deferred(() -> {
            if (!this.busy.compareAndSet(false, true)) {
                throw ApiErrors.conflict(BUSY);
            }
            final Uni<T> running = work.get();
            return running.onTermination().invoke(() -> this.busy.set(false));
        });
    }

    private Uni<ParkedSite.Parked> required() {
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked.map(found -> found.orElseThrow(() -> ApiErrors.conflict(NOT_STARTED)));
    }

    private Set<UUID> ids(final List<Form> forms) {
        final Set<UUID> ids = new HashSet<>();
        forms.forEach(form -> ids.add(form.getId()));
        return ids;
    }

    private JsonNode valueOf(final SiteSetting setting) {
        if (setting == null) {
            return null;
        }
        return setting.getValue();
    }

    private Path moved(final Path file, final Path target) {
        try {
            Files.createDirectories(target.getParent());
            return Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private Path deleted(final Path file) {
        try {
            Files.deleteIfExists(file);
            return file;
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
