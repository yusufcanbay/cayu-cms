package de.cayu.cms.core.export.control;

import io.vertx.core.Context;
import io.vertx.core.Vertx;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.accessibility.control.AccessibilityWords;
import de.cayu.cms.core.accessibility.control.StatementService;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageRevisionRepository;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.control.FormTargetRepository;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.control.CurrentTemplate;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.social.control.SocialService;
import de.cayu.cms.core.template.control.PageTemplateRepository;

/**
 * An export ({@link ExportService}) brought back — from this website or from another CaYu: it replaces the website (pages, posts, menus, forms, the calendar, own page
 * templates, the settings of the website and its design), under the ids of the export, so the pages still name their photos and forms. Everything is
 * checked first, as if it were typed in; one thing wrong and nothing is changed. Before, the website as it was is kept on the server ({@link SiteBackups}).
 * Stay as they are: people and passkeys, the mail server, the AI check and the country (they belong to this server and its people, not to the content),
 * media already there (an id the website has keeps its file), and the people signed up for a date that comes back (ExportCalendar).
 * A webhook comes without its secret — that stays on the server it was made on — so its answers go by mail until it is set up again.
 */
@ApplicationScoped
public class ImportService {

    /** Settings of the website an export brings (the rest of what it has is left alone, see above). */
    private static final List<String> REPLACED = List.of(SiteSettingsService.HOME_PAGE, SiteSettingsService.SIGN_LANGUAGE, SiteSettingsService.DESIGN,
            AddressService.KEY, SocialService.KEY,
            StatementService.KEY, AccessibilityWords.KEY, SiteLaunch.KEY, CurrentTemplate.KEY, FooterJson.DRAFT, FooterJson.PUBLISHED);
    /** How the log names an import (audit.names in the admin). */
    public static final String LOGGED = "import";

    @Inject
    ImportArchive importArchive;

    @Inject
    ImportPlan importPlan;

    @Inject
    ExportCalendar exportCalendar;

    @Inject
    SiteBackups siteBackups;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    FormRepository formRepository;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    PageTemplateRepository pageTemplateRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    MediaService mediaService;

    @Inject
    MenuService menuService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AccessibilityWords accessibilityWords;

    @Inject
    AuditService auditService;

    /**
     * What came in: pages and posts, forms, media made anew (those already there are not counted), media neither in the file nor on this website (the
     * pages show nothing in their place), webhooks to set up again.
     */
    public record Report(int pages, int forms, int media, int mediaMissing, int webhooks) {
    }

    /**
     * How the export comes in: an import from a file (the website kept before, everything replaced) — or the website online brought back after a new
     * version was tried ({@code SiteVersions}): its forms stayed in the database all along (with their webhooks), and the own page templates are tools
     * of both versions, so neither is replaced, nor is the calendar (both versions share it, like the media — its categories keep the rights of the
     * editorial team); nothing to keep before, the new version was kept as a template.
     */
    record Mode(boolean backup, Set<UUID> keptForms, boolean templates, boolean calendar) {

        static final Mode IMPORT = new Mode(true, Set.of(), true, true);
    }

    public Uni<Report> importFile(final Path upload) {
        return this.run(upload, Mode.IMPORT, this.importArchive::read);
    }

    /** The website online again, from the export kept when a new version was started; {@code keptForms}: its forms, which never left. */
    public Uni<Report> restore(final Path kept, final Set<UUID> keptForms) {
        return this.run(kept, new Mode(false, keptForms, false, false), this.importArchive::readOwn);
    }

    private Uni<Report> run(final Path zip, final Mode mode, final Function<Path, ImportArchive.Read> reader) {
        // the media later go back to this context, so it is kept for the whole import
        final Context context = Vertx.currentContext();
        final Uni<ImportArchive.Read> read = Workers.blocking(context, () -> reader.apply(zip));
        return read.flatMap(found -> this.imported(found, mode, context)
                .onTermination().invoke(() -> this.importArchive.delete(found.directory())));
    }

    private Uni<Report> imported(final ImportArchive.Read read, final Mode mode, final Context context) {
        final Uni<ImportPlan.Plan> planned = Workers.blocking(context, () -> this.importPlan.planned(read, mode));
        final Uni<Void> kept;
        if (mode.backup()) {
            kept = this.siteBackups.keep().replaceWithVoid();
        } else {
            kept = Uni.createFrom().voidItem();
        }
        return planned.flatMap(plan -> kept
                .chain(() -> this.existingMedia())
                .flatMap(existing -> this.imported(plan, mode, existing)))
                .invoke(report -> Log.infof("export imported: %d pages, %d forms, %d media (%d missing), %d webhooks to set up again", report.pages(),
                        report.forms(), report.media(), report.mediaMissing(), report.webhooks()));
    }

    /** The new media, then everything else; {@code existing}: the media the website has. */
    private Uni<Report> imported(final ImportPlan.Plan plan, final Mode mode, final Set<UUID> existing) {
        final int missing = missingMedia(plan, existing).size();
        final Uni<List<UUID>> media = this.mediaMade(plan, existing);
        return media.flatMap(made -> this.replaced(plan, mode)
                .onFailure().call(() -> this.mediaRemoved(made))
                .map(_ -> new Report(plan.pages().size(), plan.forms().size(), made.size(), missing, plan.webhooks())));
    }

    /** The media the export lists without their file, unless the website has them. */
    private static Set<UUID> missingMedia(final ImportPlan.Plan plan, final Set<UUID> existing) {
        final Set<UUID> missing = new HashSet<>(plan.altTexts().keySet());
        missing.removeAll(plan.media().keySet());
        missing.removeAll(existing);
        return missing;
    }

    /** The ids of the media the website has — their files stay, the export does not bring them again. */
    @WithSession
    Uni<Set<UUID>> existingMedia() {
        return this.mediaRepository.listAll().map(media -> {
            final Set<UUID> ids = new HashSet<>();
            media.forEach(medium -> ids.add(medium.getId()));
            return ids;
        });
    }

    /** Each new medium like an upload, one after another, in its own transaction; the ids made. */
    private Uni<List<UUID>> mediaMade(final ImportPlan.Plan plan, final Set<UUID> existing) {
        final List<UUID> made = new ArrayList<>();
        return Multi.createFrom().iterable(plan.media().entrySet())
                .filter(entry -> !existing.contains(entry.getKey()))
                .onItem().transformToUniAndConcatenate(entry -> this.mediaService.imported(entry.getKey(), entry.getValue().file(), entry.getValue().fileName(),
                                plan.altTexts().getOrDefault(entry.getKey(), Map.of()))
                        .invoke(_ -> made.add(entry.getKey())))
                .collect().last()
                .map(_ -> made)
                .onFailure().call(() -> this.mediaRemoved(made));
    }

    /** The media made for an import that failed later — the website stays as it was. */
    private Uni<Void> mediaRemoved(final List<UUID> made) {
        return Multi.createFrom().iterable(made)
                .onItem().transformToUniAndConcatenate(id -> this.mediaService.delete(id).onFailure().recoverWithNull())
                .collect().last().replaceWithVoid();
    }

    /** The old website out, the export in — all in one transaction. */
    @WithTransaction
    Uni<Void> replaced(final ImportPlan.Plan plan, final Mode mode) {
        return this.emptied(mode)
                .chain(() -> this.siteSettingsService.saveSite(plan.site()))
                .chain(() -> this.persisted(plan))
                .chain(() -> this.calendarReplaced(plan))
                .chain(() -> this.menusSaved(plan.menus()))
                .chain(() -> this.settingsSaved(plan))
                .chain(() -> this.auditService.record(AuditAction.RESTORED, AuditEntity.SITE_SETTING, LOGGED));
    }

    private Uni<Void> emptied(final Mode mode) {
        final Uni<Long> templates;
        if (mode.templates()) {
            templates = this.pageTemplateRepository.deleteAll();
        } else {
            templates = Uni.createFrom().item(0L);
        }
        // pages take their translations, versions and menu entries with them, forms their further recipients (ON DELETE CASCADE)
        return this.pageRepository.deleteAll()
                .chain(() -> this.formRepository.deleteAllBut(mode.keptForms()))
                .chain(() -> templates)
                .chain(() -> this.menuService.replace(Menu.MAIN, List.of()))
                .chain(() -> this.menuService.replace(Menu.FOOTER, List.of()))
                .chain(() -> Multi.createFrom().iterable(REPLACED)
                        .onItem().transformToUniAndConcatenate(key -> this.siteSettingRepository.deleteById(key))
                        .collect().last())
                .chain(() -> this.pageRepository.flush())
                .replaceWithVoid();
    }

    private Uni<Void> persisted(final ImportPlan.Plan plan) {
        return Multi.createFrom().iterable(plan.forms())
                .onItem().transformToUniAndConcatenate(form -> this.formRepository.persist(form))
                .collect().last()
                .chain(() -> Multi.createFrom().iterable(plan.targets())
                        .onItem().transformToUniAndConcatenate(target -> this.formTargetRepository.persist(target))
                        .collect().last())
                .chain(() -> Multi.createFrom().iterable(plan.pages())
                        .onItem().transformToUniAndConcatenate(page -> this.pageRepository.persist(page))
                        .collect().last())
                .chain(() -> Multi.createFrom().iterable(plan.templates())
                        .onItem().transformToUniAndConcatenate(template -> this.pageTemplateRepository.persist(template))
                        .collect().last())
                .chain(() -> this.pageRepository.flush())
                .chain(() -> this.revisionsPersisted(plan.revisions()));
    }

    /** The versions with the times of the export (persisting sets them to now, so they are set again afterwards). */
    private Uni<Void> revisionsPersisted(final List<ImportPlan.Revision> revisions) {
        return Multi.createFrom().iterable(revisions)
                .onItem().transformToUniAndConcatenate(revision -> {
                    final PageRevision entity = PageRevision.imported(revision.page(), revision.reason(), revision.translations(), revision.content());
                    entity.setId(revision.id());
                    return this.pageRevisionRepository.persist(entity);
                })
                .collect().last()
                .chain(() -> this.pageRevisionRepository.flush())
                .chain(() -> Multi.createFrom().iterable(revisions)
                        .onItem().transformToUniAndConcatenate(revision -> this.pageRevisionRepository.keepDates(revision.id(), revision.created(), revision.modified()))
                        .collect().last())
                .replaceWithVoid();
    }

    /** The calendar of the export — none to replace when going back from a new version (null). */
    private Uni<Void> calendarReplaced(final ImportPlan.Plan plan) {
        if (plan.calendar() == null) {
            return Uni.createFrom().voidItem();
        }
        return this.exportCalendar.replaced(plan.calendar());
    }

    private Uni<Void> menusSaved(final Map<Menu, List<MenuItemDto>> menus) {
        return Multi.createFrom().iterable(menus.entrySet())
                .onItem().transformToUniAndConcatenate(menu -> this.menuService.replace(menu.getKey(), menu.getValue()))
                .collect().last()
                .replaceWithVoid();
    }

    private Uni<Void> settingsSaved(final ImportPlan.Plan plan) {
        final Uni<?> design;
        if (plan.design() != null) {
            design = this.siteSettingsService.saveDesign(plan.design());
        } else {
            design = Uni.createFrom().voidItem();
        }
        return design
                .chain(() -> Multi.createFrom().iterable(plan.settings().entrySet())
                        .onItem().transformToUniAndConcatenate(setting -> this.siteSettingRepository.upsert(setting.getKey(), setting.getValue()))
                        .collect().last())
                .chain(() -> Multi.createFrom().iterable(plan.words())
                        .onItem().transformToUniAndConcatenate(words -> this.accessibilityWords.save(words))
                        .collect().last())
                .replaceWithVoid();
    }
}
