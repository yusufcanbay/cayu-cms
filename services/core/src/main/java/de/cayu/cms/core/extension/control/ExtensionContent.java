package de.cayu.cms.core.extension.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.publish.control.SiteModel;
import de.cayu.cms.core.publish.control.SiteModel.ExtensionLink;
import de.cayu.cms.core.publish.control.SiteModel.PageView;

/**
 * The HTML of the blocks of programs next to CaYu and their links in the header (ExtensionLinks), asked before the website is built (building is not reactive, asking is): for each such block in
 * each view {@code <address>render} with {@code {"block": key, "language": …, "values": data}}, the answer cleaned (ExtensionHtml). A program that
 * does not answer costs only its blocks — the rest of the website is built as always. While the frame for other programs is off nothing is asked.
 */
@ApplicationScoped
public class ExtensionContent {

    /** How many blocks are asked at once — the program next door is not flooded by a website with many pages. */
    static final int AT_ONCE = 4;
    private static final String BLOCK = "block";
    private static final String LANGUAGE = "language";
    private static final String VALUES = "values";

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    ExtensionClient extensionClient;

    @Inject
    ExtensionLinks extensionLinks;

    @Inject
    ObjectMapper objectMapper;

    /** One block of an extension on one page in one view. */
    private record Wanted(String key, String type, String language, JsonNode data) {
    }

    /** Where the HTML of a block in a view is found in SiteModel.extensions. */
    public static String key(final String blockId, final String view) {
        return blockId + "|" + view;
    }

    /** The website with the HTML of the blocks of its pages. */
    public Uni<SiteModel> added(final SiteModel model) {
        return this.added(model, model.pages());
    }

    /** The website with the HTML of the blocks of these pages (the preview: only the page shown). */
    public Uni<SiteModel> added(final SiteModel model, final List<PageView> pages) {
        if (!model.frames()) {
            return Uni.createFrom().item(model);
        }
        final Map<String, String> html = new ConcurrentHashMap<>();
        final Uni<Void> asked = Multi.createFrom().iterable(wanted(pages))
                .onItem().transformToUni(block -> this.asked(block, html)).merge(AT_ONCE)
                .collect().last().replaceWithVoid();
        final Uni<List<ExtensionLink>> links = this.extensionLinks.links();
        return Uni.combine().all().unis(asked, links).with((done, header) -> model.withExtensions(Map.copyOf(html), header));
    }

    private Uni<Void> asked(final Wanted wanted, final Map<String, String> html) {
        final Optional<ExtensionBlocks.Source> source = this.extensionBlocks.sourceOf(wanted.type());
        final String secret = source.map(this.extensionBlocks::secretOf).orElse(null);
        if (secret == null) {
            Log.warnf("block %s of type %s left out: no extension with a secret for it", wanted.key(), wanted.type());
            return Uni.createFrom().voidItem();
        }
        final ObjectNode question = this.objectMapper.createObjectNode().put(BLOCK, ExtensionBlocks.keyOf(wanted.type())).put(LANGUAGE, wanted.language());
        question.set(VALUES, wanted.data());
        final Uni<String> answer = this.extensionClient.post(source.get().address() + "render", secret, question.toString());
        return answer
                .invoke(text -> html.put(wanted.key(), ExtensionHtml.clean(text)))
                .onFailure().invoke(failure -> Log.warnf("block %s of %s left out: %s", wanted.key(), source.get().name(), failure.getMessage()))
                .onFailure().recoverWithNull()
                .replaceWithVoid();
    }

    /** The blocks of extensions on these pages, each in the view it stands in. */
    private static List<Wanted> wanted(final List<PageView> pages) {
        final List<Wanted> wanted = new ArrayList<>();
        for (final PageView page : pages) {
            for (final JsonNode block : page.blocks()) {
                final String type = block.path(BlockJson.TYPE).asText();
                if (type.startsWith(ExtensionBlocks.TYPE_PREFIX)) {
                    wanted.add(new Wanted(key(block.path(BlockJson.ID).asText(), page.view()), type, page.htmlLang(), block.path(BlockJson.DATA)));
                }
            }
        }
        return wanted;
    }
}
