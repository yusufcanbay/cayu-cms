package de.cayu.cms.core.content.control;

/**
 * The names in the content of a page, written once — what PageContentValidator checks and the renderer, the
 * templates and the statement read and write:
 * {@code {"blocks": [{"type": "text", "id": "b1", "show": "all|normal|easy", "data": {...}, "options": {...}}]}}.
 */
public final class BlockJson {

    /** The list of blocks of a page. */
    public static final String BLOCKS = "blocks";
    /** The component of a block: "text", "hero" … */
    public static final String TYPE = "type";
    /** The id of a block within its page. */
    public static final String ID = "id";
    /** What the editor fills in (texts per view, images, links). */
    public static final String DATA = "data";
    /** How the block looks (choices of its component). */
    public static final String OPTIONS = "options";
    /** In which views the block is shown: {@link #SHOW_ALL}, {@link #SHOW_NORMAL} or {@link #SHOW_EASY}. */
    public static final String SHOW = "show";
    /** In every view — also when "show" is missing. */
    public static final String SHOW_ALL = "all";
    /** Only in the views in Alltags-Sprache. */
    public static final String SHOW_NORMAL = "normal";
    /** Only in the views in Leichte Sprache. */
    public static final String SHOW_EASY = "easy";

    private BlockJson() {
    }
}
