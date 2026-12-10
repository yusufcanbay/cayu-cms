package de.cayu.cms.core.extension.control;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.publish.control.FrameSettings;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * A program next to CaYu published a change (a price, a new product): the website is built again at once, with its new HTML — nobody has to press
 * anything in CaYu as well. Only when a page online shows a block of that program; with the frame off, an unknown name or a wrong secret nothing
 * happens (the caller answers 404, as if there were no such address).
 */
@ApplicationScoped
public class ExtensionChanges {

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    FrameSettings frameSettings;

    @Inject
    PageRepository pageRepository;

    @Inject
    SiteGenerator siteGenerator;

    /** Whether the program {@code id} is known with this secret — then the website is built again if a page uses one of its blocks. */
    public Uni<Boolean> changed(final String id, final String secret) {
        final Optional<ExtensionBlocks.Source> source = this.extensionBlocks.sources().stream().filter(known -> known.id().equals(id)).findFirst();
        if (source.isEmpty() || !this.rightSecret(source.get(), secret)) {
            Log.debugf("change of extension %s refused: unknown or wrong secret", id);
            return Uni.createFrom().item(false);
        }
        final Uni<Boolean> enabled = this.frameSettings.enabled();
        return enabled.flatMap(on -> {
            if (!on) {
                return Uni.createFrom().item(false);
            }
            // its blocks may have changed too (a new category): asked again
            this.extensionBlocks.forget();
            return this.rebuiltIfUsed(source.get()).replaceWith(true);
        });
    }

    private Uni<Void> rebuiltIfUsed(final ExtensionBlocks.Source source) {
        final Uni<Boolean> used = this.used(source);
        return used.flatMap(yes -> {
            if (!yes) {
                Log.debugf("extension %s changed, no page online shows its blocks: nothing to build", source.name());
                return Uni.createFrom().voidItem();
            }
            Log.infof("extension %s changed: website built again", source.name());
            return this.siteGenerator.generate();
        });
    }

    /** Whether a page online has a block of this program. */
    @WithSession
    Uni<Boolean> used(final ExtensionBlocks.Source source) {
        final String prefix = ExtensionBlocks.TYPE_PREFIX + source.id() + ":";
        final Uni<List<Page>> pages = this.pageRepository.findWithTranslations(false);
        return pages.map(list -> list.stream().anyMatch(page -> hasBlock(page, prefix)));
    }

    private static boolean hasBlock(final Page page, final String prefix) {
        for (final JsonNode block : page.getPublishedContent().path(BlockJson.BLOCKS)) {
            if (block.path(BlockJson.TYPE).asText().startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** Compared in constant time: how long it takes says nothing about how much of a guess was right. */
    private boolean rightSecret(final ExtensionBlocks.Source source, final String secret) {
        final String known = this.extensionBlocks.secretOf(source);
        if (known == null || secret == null) {
            return false;
        }
        return MessageDigest.isEqual(known.getBytes(StandardCharsets.UTF_8), secret.getBytes(StandardCharsets.UTF_8));
    }
}
