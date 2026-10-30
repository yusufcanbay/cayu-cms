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

    /**
     * An element whose width is a number option (e.g. {@code imageWidth}): in the editor it gets a handle to drag it
     * wider or narrower. The block's element showing the width carries a class ending in {@code --w<value>}, so the
     * editor can show the new width while dragging.
     */
    public RawString resize(final String option) {
        return this.active ? new RawString(" data-cayu-resize=\"" + option + "\"") : NONE;
    }

    /**
     * An image whose section can be chosen (e.g. the round photo of the team, field {@code image} with
     * {@code imageCropX/Y/Zoom} beside it): in the editor it is dragged to move the section and gets a slider to zoom.
     * {@code source} is the whole image, from which the editor draws the section while it changes.
     */
    public RawString crop(final String list, final Integer index, final String name, final String source) {
        if (!this.active || source == null) {
            return NONE;
        }
        return new RawString(" data-cayu-crop=\"" + list + "[" + index + "]." + name + "\" data-cayu-crop-src=\""
                + source.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;") + "\"");
    }

    /**
     * An entry of a list shown in the page (e.g. a row of the opening hours): in the editor a click opens its fields in
     * a small dialog.
     */
    public RawString item(final String list, final Integer index) {
        return this.active ? new RawString(" data-cayu-item=\"" + list + "[" + index + "]\"") : NONE;
    }

    /**
     * An entry of a list whose texts are typed in the page (e.g. a question of the FAQ): in the editor it gets buttons
     * to move it up, down and remove it.
     */
    public RawString entry(final String list, final Integer index) {
        return this.active ? new RawString(" data-cayu-entry=\"" + list + "[" + index + "]\"") : NONE;
    }

    /**
     * Where a link leads (a button, the link of a card): in the editor a 🔗 beside it chooses a page or an address. Also
     * on an empty placeholder, where a link can be added.
     */
    public RawString link(final String name) {
        return this.active ? new RawString(" data-cayu-link=\"" + name + "\"") : NONE;
    }

    /** Where the link of a list item leads, e.g. {@code items[2].link}. */
    public RawString link(final String list, final Integer index, final String name) {
        return this.link(list + "[" + index + "]." + name);
    }

    /** The place for "add an entry" below such a list: the new entry appears empty, ready to type in. */
    public RawString entryAdd(final String list) {
        return this.active ? new RawString(" data-cayu-entry-add=\"" + list + "\"") : NONE;
    }

    /** The place for "add an entry" below a list shown in the page (only in the editor). */
    public RawString itemAdd(final String list) {
        return this.active ? new RawString(" data-cayu-item-add=\"" + list + "\"") : NONE;
    }

    /** Something of the whole website in the header ({@code name}, {@code logo}): in the editor changed right there. */
    public RawString site(final String what) {
        return this.active ? new RawString(" data-cayu-site=\"" + what + "\"") : NONE;
    }

    /** Stars of a rating (a choice 1–5): in the editor a click on a star sets it. */
    public RawString rating(final String name) {
        return this.active ? new RawString(" data-cayu-rating=\"" + name + "\"") : NONE;
    }

    /** The date of a post ({@code 2026-10-24} or empty): in the editor a click opens the calendar. */
    public RawString pageDate(final String iso) {
        return this.active ? new RawString(" data-cayu-page-date=\"" + (iso == null ? "" : iso) + "\"") : NONE;
    }

    /** A text of the page itself, typed where it shows (e.g. the short text below a post's title). */
    public RawString pageField(final String name) {
        return this.active ? new RawString(" data-cayu-page-field=\"" + name + "\"") : NONE;
    }

    /** A link to a post (latest posts): in the editor it opens that post, its texts are edited there. */
    public RawString post(final String pageId) {
        return this.active ? new RawString(" data-cayu-post=\"" + pageId + "\"") : NONE;
    }

    /** The place below a form shown in the page: in the editor a button opens that form in the form builder. */
    public RawString formEdit(final String formId) {
        return this.active ? new RawString(" data-cayu-form-edit=\"" + formId + "\"") : NONE;
    }

    /** A menu (MAIN, FOOTER): the editor edits the entry of the open page in it beside the page. */
    public RawString menu(final String menu) {
        return this.active ? new RawString(" data-cayu-menu=\"" + menu + "\"") : NONE;
    }

    /**
     * A main entry of the main menu, at its place in the stored menu: in the editor admins drag it to another place (or
     * move it with arrow buttons).
     */
    public RawString menuEntry(final Integer position) {
        return this.active ? new RawString(" data-cayu-menu-entry=\"" + position + "\"") : NONE;
    }

    /** A menu entry leading to a page: in the editor a click opens that page. */
    public RawString menuLink(final String pageId) {
        return this.active && pageId != null ? new RawString(" data-cayu-page=\"" + pageId + "\"") : NONE;
    }

    /** Field of a list item, e.g. {@code items[2].title}. */
    public RawString field(final String list, final Integer index, final String name) {
        return this.field(list + "[" + index + "]." + name);
    }
}
