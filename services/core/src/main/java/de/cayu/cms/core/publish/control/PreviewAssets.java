package de.cayu.cms.core.publish.control;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The files a preview needs — tokens and fonts of the design system, the script of forms with steps — only those,
 * nothing else from the classpath. Shared by the editor preview and the preview of website templates.
 */
public final class PreviewAssets {

    /**
     * The files the preview may serve from the design system, nothing else: "forms.js", "design-system/css/tokens.css"
     * or a font "design-system/fonts/<name>.woff2" (name: letters, digits, ".", "_", "-").
     * "design-system/fonts/Roboto-Regular.woff2" ✓, "design-system/fonts/../x.woff2" ✗ ("/" not allowed in the name).
     */
    private static final Pattern DESIGN_SYSTEM_ASSET =
            Pattern.compile("^(forms\\.js|design-system/(css/tokens\\.css|fonts/[A-Za-z0-9._-]+\\.woff2))$");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "css", "text/css; charset=utf-8",
            "woff2", "font/woff2",
            "js", "text/javascript; charset=utf-8");

    private PreviewAssets() {
    }

    public static String css() {
        return CONTENT_TYPES.get("css");
    }

    /** {@code design-system/css/tokens.css}, one of its fonts or {@code forms.js}; 404 for anything else. */
    public static Response asset(final String path) {
        if (!DESIGN_SYSTEM_ASSET.matcher(path).matches()) {
            throw new NotFoundException();
        }
        final String extension = path.substring(path.lastIndexOf('.') + 1);
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream("site-assets/" + path)) {
            if (in == null) {
                throw new NotFoundException();
            }
            return Response.ok(in.readAllBytes(), CONTENT_TYPES.getOrDefault(extension, "application/octet-stream")).build();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
