package de.cayu.cms.core.setting.boundary;

/** Corners of tiles, buttons and photos: as the tokens round them (default), a little or not at all. */
public enum Corners implements DesignChoice {
    ROUNDED,
    SOFT,
    SQUARE;

    /** Prefix of the class on the website — the same in design-choices.json and tokens.css ({@code cayu-corners-…}). */
    public static final String CLASS_PREFIX = "cayu-corners-";

    /** {@code cayu-corners-soft} on {@code <html>}: the tokens of the corners (design-system/css/tokens.css). */
    public String htmlClass() {
        return CLASS_PREFIX + this.key();
    }
}
