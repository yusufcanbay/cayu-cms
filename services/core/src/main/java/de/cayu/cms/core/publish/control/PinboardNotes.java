package de.cayu.cms.core.publish.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.pinboard.control.PinboardRules;
import de.cayu.cms.core.pinboard.entity.PinboardNote;

/**
 * The notes of the pinboard (ticket #55) as a pinboard block shows them: the newest first, those over left out — the website is made anew every night, so
 * a note disappears the day after its last one. The editor shows the same ones and the drafts, marked.
 */
@ApplicationScoped
public class PinboardNotes {

    /** What the block shows: all notes, or only the latest (on the home page, beside a page with all of them). */
    private static final String SHOWN = "shown";
    private static final String LATEST = "latest";
    /** So many are "the latest": one row on a wide screen. */
    static final int LATEST_COUNT = 3;
    /** The keys the template gets: the notes of the block, and of each its texts, last day, picture, link and whether it is a draft. */
    static final String NOTES = "notes";
    private static final String ID = "id";
    private static final String TITLE = "title";
    private static final String TEXT = "text";
    private static final String UNTIL = "until";
    private static final String IMAGE = "image";
    private static final String LINK = "link";
    private static final String DRAFT = "draft";
    /** The picture and the link of a note are resolved like fields of a block: sizes and description of the medium, the address of a page in this view. */
    private static final Map<String, FieldSchema> RESOLVED = Map.of(IMAGE, FieldSchema.of(FieldKind.MEDIA), LINK, FieldSchema.of(FieldKind.URL));

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteClock siteClock;

    @Inject
    BlockFields blockFields;

    /** One note as the generator needs it, titles and texts per view — loaded once per website build. {@code imageId}, {@code link}: null without one. */
    public record Note(String id, LocalDate visibleUntil, Map<String, String> titles, Map<String, String> texts, String imageId, String link, boolean draft) {

        static Note of(final PinboardNote note) {
            final Map<String, String> titles = new LinkedHashMap<>();
            final Map<String, String> texts = new LinkedHashMap<>();
            note.getTexts().forEach((view, text) -> {
                titles.put(view, text.getTitle());
                texts.put(view, text.getText());
            });
            String image = null;
            if (note.getImageId() != null) {
                image = note.getImageId().toString();
            }
            return new Note(note.getId().toString(), note.getVisibleUntil(), titles, texts, image, note.getLinkUrl(), !note.isPublished());
        }
    }

    /** Puts the notes the block shows into its {@code data}. */
    void addTo(final ObjectNode data, final BlockFields.Shown shown, final Locale locale) {
        final LocalDate today = this.siteClock.today();
        List<Note> notes = shown.model().pinboard().stream().filter(note -> !PinboardRules.isOver(note.visibleUntil(), today)).toList();
        if (LATEST.equals(data.path(SHOWN).asString("")) && notes.size() > LATEST_COUNT) {
            notes = notes.subList(0, LATEST_COUNT);
        }
        final DateTimeFormatter written = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale);
        final ArrayNode list = data.putArray(NOTES);
        for (final Note note : notes) {
            final ObjectNode entry = this.entry(note, shown, written);
            list.add(entry);
        }
    }

    /** One note in the view of the page: its texts in this view, else in its language, else in the main language of the website. */
    private ObjectNode entry(final Note note, final BlockFields.Shown shown, final DateTimeFormatter written) {
        final String mainLanguage = shown.model().defaultLanguage();
        final ObjectNode entry = this.objectMapper.createObjectNode();
        entry.put(ID, note.id());
        entry.put(TITLE, CalendarEvents.text(note.titles(), shown.view(), mainLanguage));
        entry.put(TEXT, CalendarEvents.text(note.texts(), shown.view(), mainLanguage));
        entry.putObject(UNTIL)
                .put(TemplateData.ISO, note.visibleUntil().toString())
                .put(TemplateData.LABEL, written.format(note.visibleUntil()));
        entry.put(IMAGE, note.imageId());
        entry.put(LINK, note.link());
        entry.put(DRAFT, note.draft());
        this.blockFields.resolve(RESOLVED, entry, shown);
        return entry;
    }
}
