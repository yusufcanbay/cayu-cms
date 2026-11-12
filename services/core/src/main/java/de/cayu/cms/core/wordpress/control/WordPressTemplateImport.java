package de.cayu.cms.core.wordpress.control;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.media.boundary.MediaDto;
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

    private Uni<ImportReportDto> asTemplate(final Path file) {
        final Uni<Set<UUID>> before = this.mediaIds();
        return before.flatMap(media -> this.siteVersions.start()
                .chain(() -> this.importService.importFile(file))
                // something went wrong: the website back, nothing kept
                .onFailure().call(() -> this.siteVersions.back(null).onFailure().invoke(failure -> Log.warnf("website not back after a failed import: %s",
                        failure.getMessage())))
                .call(report -> this.named(report.siteTitle()))
                .flatMap(report -> this.siteVersions.back(name(report.siteTitle()))
                        .call(() -> this.withoutNewMedia(media))
                        .map(report::asTemplate)))
                .invoke(report -> Log.infof("WordPress import kept as site template %s", report.template()));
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

    /** The photos of the import are in the template now — out of the media of the website. */
    private Uni<Void> withoutNewMedia(final Set<UUID> before) {
        final Uni<List<MediaDto>> all = this.mediaService.findAll();
        return all.flatMap(media -> Multi.createFrom().iterable(media)
                .filter(medium -> !before.contains(medium.id()))
                .onItem().transformToUniAndConcatenate(medium -> this.mediaService.delete(medium.id()))
                .collect().last()
                .replaceWithVoid());
    }

    private Uni<Set<UUID>> mediaIds() {
        final Uni<List<MediaDto>> all = this.mediaService.findAll();
        return all.map(media -> {
            final Set<UUID> ids = new HashSet<>();
            media.forEach(medium -> ids.add(medium.id()));
            return ids;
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
