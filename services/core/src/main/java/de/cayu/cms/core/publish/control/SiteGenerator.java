package de.cayu.cms.core.publish.control;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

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
        return this.onWorker(this.siteModelLoader.load(this.sequence.incrementAndGet()), model -> {
                    this.renderAndWrite(model);
                    return model;
                })
                .onFailure().transform(SiteGenerationException::new)
                .replaceWithVoid();
    }

    /** HTML of a page draft as the editor shows it; null if the page does not exist. */
    public Uni<String> preview(final UUID pageId, final String view) {
        return this.onWorker(this.siteModelLoader.loadPreview(pageId, view),
                preview -> preview == null ? null : this.siteRenderer.renderPreview(preview.model(), preview.page()));
    }

    /** HTML of an earlier revision of a page, shown read-only in the editor; null if it has no such view. */
    public Uni<String> revisionPreview(final UUID pageId, final UUID revisionId, final String view) {
        return this.onWorker(this.siteModelLoader.loadRevisionPreview(pageId, revisionId, view),
                preview -> preview == null ? null : this.siteRenderer.renderPreview(preview.model(), preview.page()));
    }

    /**
     * Rendering and writing block, so they run on a worker thread — and afterwards the chain goes back to the caller's
     * thread: a request's database session lives there, and Hibernate Reactive refuses to use it anywhere else.
     */
    private <T, R> Uni<R> onWorker(final Uni<T> loaded, final Function<T, R> work) {
        final Context context = Vertx.currentContext();
        final Uni<R> done = loaded.emitOn(Infrastructure.getDefaultWorkerPool()).map(work);
        return context == null ? done : done.emitOn(runnable -> context.runOnContext(ignored -> runnable.run()));
    }

    private synchronized void renderAndWrite(final SiteModel model) {
        if (model.sequence() < this.lastWritten) {
            Log.debugf("generation %d skipped, newer state %d already written", model.sequence(), this.lastWritten);
            return;
        }
        this.siteWriter.write(this.siteRenderer.render(model));
        this.lastWritten = model.sequence();
    }
}
