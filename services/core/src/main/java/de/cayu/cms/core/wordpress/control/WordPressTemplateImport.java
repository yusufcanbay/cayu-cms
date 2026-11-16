package de.cayu.cms.core.wordpress.control;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.version.control.ParkedSite;
import de.cayu.cms.core.version.control.SiteVersions;
import de.cayu.cms.core.wordpress.boundary.ImportReportDto;

/**
 * A WordPress website becomes an own website template — the website stays as it is: put aside for a moment as for a new version, the export brought
 * in there, kept as a template ("WordPress: <name of the old website>") with its photos, the website back. The photos stay with the template only,
 * not among the media of the website. From the collection it is looked at, tried as a new version or taken for an empty website, like any template.
 * While a new version is worked on, the export goes straight into it: then the people are building on purpose.
 */
@ApplicationScoped
public class WordPressTemplateImport {

    private static final String PREFIX = "WordPress: ";
    /** As long as a template's name may be (TemplateSaveDto). */
    private static final int NAME_LENGTH = 80;
    /** As long as the name of a website may be (SiteSettingsDto). */
    private static final int SITE_NAME_LENGTH = 100;

    @Inject
    WordPressImportService importService;

    @Inject
    SiteVersions siteVersions;

    @Inject
    ParkedSite parkedSite;

    @Inject
    MediaService mediaService;

    @Inject
    SiteSettingsService siteSettingsService;

    public Uni<ImportReportDto> importFile(final Path file) {
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked.flatMap(found -> {
            if (found.isPresent()) {
                return this.importService.importFile(file);
            }
            return this.asTemplate(file);
        });
    }

    /**
     * Beside the website: a new version started, the import into it, kept as a template, the website back. The photos of the import go out of the
     * media afterwards (the template has its own copies) — exactly those it made, not one someone else uploaded meanwhile.
     */
    private Uni<ImportReportDto> asTemplate(final Path file) {
        final Set<UUID> made = ConcurrentHashMap.newKeySet();
        return this.siteVersions.start()
                .chain(() -> this.importService.importFile(file, made)
                        .call(report -> this.named(report.siteTitle()))
                        .flatMap(report -> this.siteVersions.back(name(report.siteTitle())).map(report::asTemplate))
                        // anything went wrong after the start (also naming or going back): the website back, nothing kept
                        .onFailure().call(this::backAfterFailure))
                .onTermination().call(() -> this.withoutMedia(made))
                .invoke(report -> Log.infof("WordPress import kept as site template %s", report.template()));
    }

    private Uni<String> backAfterFailure() {
        final Uni<String> back = this.siteVersions.back(null);
        return back.onFailure().recoverWithItem(failure -> {
            Log.warnf("website not back after a failed import: %s", failure.getMessage());
            return null;
        });
    }

    /** The website of the template has the name of the WordPress website — not the one of the website it was made beside. */
    private Uni<Void> named(final String siteTitle) {
        if (siteTitle == null || siteTitle.isBlank()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        final String clean = siteTitle.replace('\r', ' ').replace('\n', ' ').strip();
        final String title = clean.length() <= SITE_NAME_LENGTH ? clean : clean.substring(0, SITE_NAME_LENGTH);
        return site.flatMap(found -> this.siteSettingsService.saveSite(new SiteSettingsDto(title, found.defaultLanguage(), found.languages(),
                found.easyLanguages(), found.footerText(), null))).replaceWithVoid();
    }

    /** The media the import made out of the media of the website: in the template now, or the import failed. */
    private Uni<Void> withoutMedia(final Set<UUID> made) {
        return Multi.createFrom().iterable(made)
                .onItem().transformToUniAndConcatenate(this::withoutMedium)
                .collect().last()
                .replaceWithVoid();
    }

    /** Not deleted (e.g. still on a page when going back failed): only a medium too many, the outcome of the import stays. */
    private Uni<Void> withoutMedium(final UUID id) {
        final Uni<Void> deleted = this.mediaService.delete(id);
        return deleted.onFailure().recoverWithItem(failure -> {
            Log.warnf("medium %s of a WordPress import not deleted: %s", id, failure.getMessage());
            return null;
        });
    }

    /** "WordPress: Vueo" — without what a template's name may not have ([ ] < >, line breaks), at most its length. */
    static String name(final String siteTitle) {
        String clean = siteTitle == null ? "" : siteTitle;
        for (final char forbidden : "[]<>\r\n".toCharArray()) {
            clean = clean.replace(forbidden, ' ');
        }
        clean = clean.strip();
        final String name = PREFIX + (clean.isEmpty() ? "Import" : clean);
        return name.length() <= NAME_LENGTH ? name : name.substring(0, NAME_LENGTH).strip();
    }
}
