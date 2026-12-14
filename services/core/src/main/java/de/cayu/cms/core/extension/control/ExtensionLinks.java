package de.cayu.cms.core.extension.control;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.publish.control.SiteModel.ExtensionLink;

/**
 * The links programs next to CaYu want in the header of the website (e.g. "Shop" beside "Suche"): CaYu asks {@code <address>site} for
 * {@code [{"name": {"de": "Shop"}, "href": "/shop/", "icon": "shopping-bag"}]}. Only paths of the same website; an icon CaYu does not have is
 * left out (the link stays); a program that does not answer brings no link.
 */
@ApplicationScoped
public class ExtensionLinks {

    /** Most links one program may put in the header — it is a row of a few buttons, not a menu. */
    static final int MAX_PER_EXTENSION = 2;
    /** Longest name of a link in the header. */
    static final int NAME_MAX = 30;

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    ExtensionClient extensionClient;

    @Inject
    ObjectMapper objectMapper;

    /** The links of all programs, in the order they are configured. */
    public Uni<List<ExtensionLink>> links() {
        final List<Uni<List<ExtensionLink>>> asked = this.extensionBlocks.sources().stream().map(this::linksOf).toList();
        if (asked.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return Uni.join().all(asked).andFailFast().map(lists -> lists.stream().flatMap(List::stream).toList());
    }

    private Uni<List<ExtensionLink>> linksOf(final ExtensionBlocks.Source source) {
        final String secret = this.extensionBlocks.secretOf(source);
        if (secret == null) {
            return Uni.createFrom().item(List.of());
        }
        final Uni<String> answer = this.extensionClient.get(source.address() + "site", secret);
        return answer
                .map(text -> this.valid(source, text))
                .onFailure().recoverWithItem(failure -> {
                    Log.warnf("extension %s: no links for the header (%s)", source.name(), failure.getMessage());
                    return List.of();
                });
    }

    /** The links of an answer that may go into the header. */
    List<ExtensionLink> valid(final ExtensionBlocks.Source source, final String text) {
        final List<ExtensionLink> links;
        try {
            links = this.objectMapper.readValue(text, new TypeReference<>() {
            });
        } catch (final JacksonException exception) {
            throw new ExtensionClient.NoAnswer("links are no list");
        }
        return links.stream()
                .filter(link -> {
                    final boolean ok = named(link) && sameSite(link.href());
                    if (!ok) {
                        Log.warnf("extension %s: link for the header left out, needs a name and a path like \"/shop/\"", source.name());
                    }
                    return ok;
                })
                .limit(MAX_PER_EXTENSION)
                .map(link -> new ExtensionLink(link.name(), link.href(), SiteIcons.exists(link.icon()) ? link.icon() : null))
                .toList();
    }

    private static boolean named(final ExtensionLink link) {
        return link.name() != null && !link.name().isEmpty()
                && link.name().values().stream().allMatch(name -> name != null && !name.isBlank() && name.length() <= NAME_MAX);
    }

    /** A path on the same website: "/" first, not "//" (another server), no spaces (✓ {@code /shop/}; ✗ {@code https://x/}, {@code //x/}). */
    private static boolean sameSite(final String href) {
        return href != null && href.startsWith("/") && !href.startsWith("//") && !href.contains(" ") && !href.contains("\\");
    }
}
