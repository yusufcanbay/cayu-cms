package de.cayu.cms.core.publish.control;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateData;

/**
 * Markers for the editor. On the public website everything renders empty; in the editor preview
 * {@code {edit.field('text')}} becomes {@code  data-cayu-field="text"}, so the admin can make that element editable.
 * {@code edit.active} lets templates also render empty optional elements, so they can be filled in.
 */
@TemplateData
public final class EditMarks {

    public static final EditMarks OFF = new EditMarks(false);
    public static final EditMarks ON = new EditMarks(true);
    private static final RawString NONE = new RawString("");

    private final boolean active;

    private EditMarks(final boolean active) {
        this.active = active;
    }

    public boolean isActive() {
        return this.active;
    }

    public RawString field(final String name) {
        return this.active ? new RawString(" data-cayu-field=\"" + name + "\"") : NONE;
    }

    /** A link to a post (latest posts): in the editor it opens that post, its texts are edited there. */
    public RawString post(final String pageId) {
        return this.active ? new RawString(" data-cayu-post=\"" + pageId + "\"") : NONE;
    }

    /** An entry of the main menu (its place in the saved menu): in the editor it offers to add a sub page. */
    public RawString menu(final Integer position) {
        return this.active ? new RawString(" data-cayu-menu=\"" + position + "\"") : NONE;
    }

    /** Field of a list item, e.g. {@code items[2].title}. */
    public RawString field(final String list, final Integer index, final String name) {
        return this.field(list + "[" + index + "]." + name);
    }
}
