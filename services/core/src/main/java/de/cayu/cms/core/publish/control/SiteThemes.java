package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Template;

import de.cayu.cms.core.common.Resources;

/** The theme of a website: which one, its templates (or those of the theme it builds on), its stylesheet, the files of the design system. */
@ApplicationScoped
public class SiteThemes {

    /** Files and folders of the theme and of the design system. */
    private static final String THEMES = "themes/";
    static final String TOKENS_CSS = "design-system/css/tokens.css";
    private static final String FONT_FILES = "design-system/fonts/";
    /** The search page of a theme — a theme without it has no search. */
    static final String SEARCH_TEMPLATE = "search";

    @Inject
    Engine engine;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    ThemeRegistry themeRegistry;

    /** What every website gets from the design system — read once at the start (loadDesignSystemAssets). */
    private List<String> designSystemAssets;

    /**
     * tokens.css with the font files it names and their licences (fonts/index.json of the design system — a font is added there, not here); a
     * visitor's browser loads only the font in use.
     */
    @PostConstruct
    void loadDesignSystemAssets() {
        final List<String> fonts = Resources.readIndex(this.objectMapper, SiteAssets.resource(FONT_FILES));
        final List<String> assets = new ArrayList<>();
        assets.add(TOKENS_CSS);
        fonts.forEach(font -> assets.add(FONT_FILES + font));
        this.designSystemAssets = List.copyOf(assets);
    }
    /** Theme from the settings if it exists, otherwise the default theme. */
    public String themeOf(final SiteModel model) {
        final String theme = model.theme();
        if (this.themeRegistry.exists(theme)) {
            return theme;
        }
        Log.warnf("theme '%s' not found, using '%s'", theme, ThemeRegistry.DEFAULT_THEME);
        return ThemeRegistry.DEFAULT_THEME;
    }
    /** {@code themes/<theme>/<name>}, else the same template of the theme it builds on; null if neither has it. */
    Template template(final String theme, final String name) {
        final Template own = this.engine.getTemplate(THEMES + theme + "/" + name);
        if (own != null) {
            return own;
        }
        return this.themeRegistry.base(theme).map(base -> this.engine.getTemplate(THEMES + base + "/" + name)).orElse(null);
    }
    /** The theme's stylesheet — after the one of the theme it builds on, so it only needs to say what differs. */
    public byte[] themeCss(final String theme) {
        final byte[] own = this.readAsset(THEMES + theme + "/" + SiteAssets.THEME_CSS);
        final Optional<String> base = this.themeRegistry.base(theme);
        if (base.isEmpty()) {
            return own;
        }
        final byte[] parent = this.readAsset(THEMES + base.get() + "/" + SiteAssets.THEME_CSS);
        final byte[] combined = new byte[parent.length + 1 + own.length];
        System.arraycopy(parent, 0, combined, 0, parent.length);
        combined[parent.length] = '\n';
        System.arraycopy(own, 0, combined, parent.length + 1, own.length);
        return combined;
    }
    boolean hasSearch(final String theme) {
        return this.template(theme, SEARCH_TEMPLATE) != null;
    }
    byte[] readAsset(final String asset) {
        try (InputStream in = SiteAssets.open(asset)) {
            if (in == null) {
                throw new IllegalStateException("site asset missing: " + asset);
            }
            return in.readAllBytes();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    List<String> designSystemAssets() {
        return this.designSystemAssets;
    }
}
