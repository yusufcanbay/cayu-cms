package de.cayu.cms.core.publish.control;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.extension.control.ExtensionContent;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.version.control.ParkedSite;

/**
 * Rebuilds the whole public website from the published state. Small sites → a full rebuild is fast and
 * always consistent (menus, links, sitemap).
 *
 * <p>Concurrent calls: each run gets a sequence number when it starts loading; writing is serialized and a
 * run whose data is older than what was already written is skipped.</p>
 */
@ApplicationScoped
public class SiteGenerator {

    private final AtomicLong sequence = new AtomicLong();
    private long lastWritten;

    @Inject
    SiteModelLoader siteModelLoader;

    @Inject
    ExtensionContent extensionContent;

    @Inject
    SiteRenderer siteRenderer;

    @Inject
    SiteLayout siteLayout;

    @Inject
    PreviewDesigns previewDesigns;

    @Inject
    SiteWriter siteWriter;

    @Inject
    SiteBuilds siteBuilds;

    @Inject
    ParkedSite parkedSite;

    /** Writes the website outside — not while a new version is worked on: until it goes online, the people see the one online (ParkedSite). */
    public Uni<Void> generate() {
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked.flatMap(found -> {
            if (found.isPresent()) {
                return this.renderedOnly();
            }
            return this.written();
        });
    }

    /**
     * While a new version is worked on: built in memory and thrown away — nothing goes outside, but the state of the server still says whether the
     * website can be built (an update checks that, and goes back if not).
     */
    private Uni<Void> renderedOnly() {
        final long run = this.sequence.incrementAndGet();
        final Uni<SiteModel> loaded = this.siteModelLoader.load(run).flatMap(this.extensionContent::added);
        final Uni<SiteFiles> rendered = this.onWorker(loaded, this.siteRenderer::render);
        return rendered
                .invoke(files -> Log.debugf("website built but not written (run %d): a new version is worked on", run))
                .invoke(this.siteBuilds::succeeded)
                .onFailure().invoke(this.siteBuilds::failed)
                .onFailure().transform(SiteGenerationException::new)
                .replaceWithVoid();
    }

    private Uni<Void> written() {
        // each run gets a number, so an older run never overwrites a newer website
        final long run = this.sequence.incrementAndGet();
        final Uni<SiteModel> loaded = this.siteModelLoader.load(run).flatMap(this.extensionContent::added);
        final Uni<Boolean> written = this.onWorker(loaded, this::renderAndWrite);
        return written
                .invoke(this::remember)
                .onFailure().invoke(this.siteBuilds::failed)
                .onFailure().transform(SiteGenerationException::new)
                .replaceWithVoid();
    }

    /** A run a newer one overtook wrote nothing — it counts neither way. */
    private void remember(final boolean wrote) {
        if (wrote) {
            this.siteBuilds.succeeded();
        }
    }

    /** HTML of a page draft as the editor shows it; null if the page does not exist. */
    public Uni<String> preview(final UUID pageId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(pageId, view).flatMap(this::withExtensions);
        return this.onWorker(loaded, this::renderPreview);
    }

    /** HTML of a page draft as the website will show it (no edit marks); null if the page does not exist. */
    public Uni<String> previewAsOnWebsite(final UUID pageId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(pageId, view).flatMap(this::withExtensions);
        return this.onWorker(loaded, this::renderAsOnWebsite);
    }

    /**
     * Like {@link #previewAsOnWebsite(UUID, String)}, with a design that is not saved (checked before: SiteSettingsService.checkedDesign) — the
     * design page shows a choice at once, the website stays as it is.
     */
    public Uni<String> previewWithDesign(final UUID pageId, final String view, final DesignDto design) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(pageId, view)
                .invoke(preview -> this.tryOut(preview, design))
                .flatMap(this::withExtensions);
        return this.onWorker(loaded, this::renderAsOnWebsite);
    }

    /** The loaded model is this preview's own, so the design is set on it; its stylesheets are asked for by their version afterwards. */
    private void tryOut(final SiteModelLoader.Preview preview, final DesignDto design) {
        if (preview == null) {
            return;
        }
        final SiteModel model = preview.model().setDesign(design).setTheme(design.theme());
        final String version = this.siteLayout.assetVersion(model);
        this.previewDesigns.keep(version, design);
    }

    private String renderAsOnWebsite(final SiteModelLoader.Preview preview) {
        if (preview == null) {
            return null;
        }
        return this.siteRenderer.renderAsOnWebsite(preview.model(), preview.page());
    }

    /** HTML of a page draft for the accessibility check (blocks marked, links as on the website); null if none. */
    public Uni<String> forCheck(final UUID pageId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(pageId, view).flatMap(this::withExtensions);
        return this.onWorker(loaded, this::renderForCheck);
    }

    /** The model for checking many pages in a row ({@link #forCheck(SiteModel, UUID, String)}) — loaded once, not again for every page. */
    public Uni<SiteModel> modelForCheck() {
        return this.siteModelLoader.loadForPreviews();
    }

    /** Like {@link #forCheck(UUID, String)}, with the model of {@link #modelForCheck()}. */
    public Uni<String> forCheck(final SiteModel model, final UUID pageId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(model, pageId, view).flatMap(this::withExtensions);
        return this.onWorker(loaded, this::renderForCheck);
    }

    private String renderForCheck(final SiteModelLoader.Preview preview) {
        if (preview == null) {
            return null;
        }
        return this.siteRenderer.renderForCheck(preview.model(), preview.page());
    }

    /** HTML of an earlier revision of a page, shown read-only in the editor; null if it has no such view. */
    public Uni<String> revisionPreview(final UUID pageId, final UUID revisionId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadRevisionPreview(pageId, revisionId, view).flatMap(this::withExtensions);
        return this.onWorker(loaded, this::renderPreview);
    }

    private String renderPreview(final SiteModelLoader.Preview preview) {
        if (preview == null) {
            return null;
        }
        return this.siteRenderer.renderPreview(preview.model(), preview.page());
    }

    /** Rendering and writing block, so they run on a worker thread, then back on the caller's thread (Workers). */
    private <T, R> Uni<R> onWorker(final Uni<T> loaded, final Function<T, R> work) {
        return Workers.then(loaded, work);
    }

    /**
     * Whether the website was written (false: a newer state was already written, this one is skipped). Everything is rendered in memory first —
     * a failure there writes nothing, the website online stays as it is. Package-private for WebsiteStaysOnlineTest.
     */
    synchronized boolean renderAndWrite(final SiteModel model) {
        if (model.sequence() < this.lastWritten) {
            Log.debugf("generation %d skipped, newer state %d already written", model.sequence(), this.lastWritten);
            return false;
        }
        final long start = System.nanoTime();
        final SiteFiles files = this.siteRenderer.render(model);
        final long rendered = System.nanoTime();
        this.siteWriter.write(files);
        this.lastWritten = model.sequence();
        final long done = System.nanoTime();
        Log.infof("website generated (run %d): rendered in %d ms, written in %d ms", model.sequence(),
                (rendered - start) / 1_000_000, (done - rendered) / 1_000_000);
        return true;
    }

    /** A preview with the HTML of the blocks of programs next to CaYu on its page — only that page is asked for. */
    private Uni<SiteModelLoader.Preview> withExtensions(final SiteModelLoader.Preview preview) {
        if (preview == null) {
            return Uni.createFrom().nullItem();
        }
        final Uni<SiteModel> model = this.extensionContent.added(preview.model(), List.of(preview.page()));
        return model.map(added -> new SiteModelLoader.Preview(added, preview.page()));
    }
}
