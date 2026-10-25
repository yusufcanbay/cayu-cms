package de.cayu.cms.core.publish.control;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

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
        return this.siteModelLoader.load(this.sequence.incrementAndGet())
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .invoke(this::renderAndWrite)
                .onFailure().transform(SiteGenerationException::new)
                .replaceWithVoid();
    }

    /** HTML of a page draft as the editor shows it; null if the page does not exist. */
    public Uni<String> preview(final UUID pageId, final String view) {
        return this.siteModelLoader.loadPreview(pageId, view)
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(preview -> preview == null ? null : this.siteRenderer.renderPreview(preview.model(), preview.page()));
    }

    /** HTML of an earlier revision of a page, shown read-only in the editor; null if it has no such view. */
    public Uni<String> revisionPreview(final UUID pageId, final UUID revisionId, final String view) {
        return this.siteModelLoader.loadRevisionPreview(pageId, revisionId, view)
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(preview -> preview == null ? null : this.siteRenderer.renderPreview(preview.model(), preview.page()));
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
