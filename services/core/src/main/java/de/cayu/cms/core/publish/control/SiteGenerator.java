package de.cayu.cms.core.publish.control;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.Context;
import io.vertx.core.Vertx;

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
    SiteRenderer siteRenderer;

    @Inject
    SiteWriter siteWriter;

    public Uni<Void> generate() {
        // each run gets a number, so an older run never overwrites a newer website
        final long run = this.sequence.incrementAndGet();
        final Uni<SiteModel> loaded = this.siteModelLoader.load(run);
        final Uni<Boolean> written = this.onWorker(loaded, this::renderAndWrite);
        return written
                .onFailure().transform(SiteGenerationException::new)
                .replaceWithVoid();
    }

    /** HTML of a page draft as the editor shows it; null if the page does not exist. */
    public Uni<String> preview(final UUID pageId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(pageId, view);
        return this.onWorker(loaded, this::renderPreview);
    }

    /** HTML of a page draft for the accessibility check (blocks marked, links as on the website); null if none. */
    public Uni<String> forCheck(final UUID pageId, final String view) {
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadPreview(pageId, view);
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
        final Uni<SiteModelLoader.Preview> loaded = this.siteModelLoader.loadRevisionPreview(pageId, revisionId, view);
        return this.onWorker(loaded, this::renderPreview);
    }

    private String renderPreview(final SiteModelLoader.Preview preview) {
        if (preview == null) {
            return null;
        }
        return this.siteRenderer.renderPreview(preview.model(), preview.page());
    }

    /**
     * Rendering and writing block, so they run on a worker thread — and afterwards the chain goes back to the caller's
     * thread: a request's database session lives there, and Hibernate Reactive refuses to use it anywhere else.
     */
    private <T, R> Uni<R> onWorker(final Uni<T> loaded, final Function<T, R> work) {
        final Uni<R> done = loaded
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(work);
        final Context context = Vertx.currentContext();
        if (context == null) {
            return done;
        }
        return done.emitOn(runnable -> context.runOnContext(ignored -> runnable.run()));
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
}
