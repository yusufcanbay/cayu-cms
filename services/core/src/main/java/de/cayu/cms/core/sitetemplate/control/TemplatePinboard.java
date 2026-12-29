package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.pinboard.boundary.PinboardNoteDto;
import de.cayu.cms.core.pinboard.boundary.PinboardTextDto;
import de.cayu.cms.core.pinboard.control.PinboardNoteRepository;
import de.cayu.cms.core.pinboard.control.PinboardRules;
import de.cayu.cms.core.pinboard.control.PinboardService;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;
import de.cayu.cms.core.publish.control.PinboardNotes;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * The notes of the pinboard of a website template ({@code "pinboard"}, see TemplateJson): the last day counted from today ({@code "$date:+28"}), so a
 * template never comes with notes that are over; the picture by its key ({@code $media:m1}). Applied, the notes come in as drafts — and only onto an empty
 * pinboard, like the dates of the calendar (TemplateCalendar). Going online (SiteLaunch) puts them online.
 */
@ApplicationScoped
public class TemplatePinboard {

    /** The picture and the link of a note are written like fields of a block: the key of the photo, the address of a page. */
    private static final Map<String, FieldSchema> REFERENCES = Map.of(TemplateJson.IMAGE, FieldSchema.of(FieldKind.MEDIA),
            TemplateJson.LINK, FieldSchema.of(FieldKind.URL));

    @Inject
    PinboardNoteRepository noteRepository;

    @Inject
    TemplateFields templateFields;

    @Inject
    TemplateContent templateContent;

    @Inject
    SiteClock siteClock;

    @Inject
    Validator validator;

    @Inject
    ObjectMapper objectMapper;

    /** One note of a template, read: its last day, its texts per view, the picture as the template names it (its key, or the id of the medium made). */
    private record TemplateNote(LocalDate until, Map<String, PinboardTextDto> texts, String image, String link) {
    }

    /** The notes as the template writes them — left out: those without texts in its language, those over and those further away than a template can count. */
    ArrayNode written(final List<PinboardNote> notes, final TemplateFields.Refs refs) {
        final LocalDate today = this.siteClock.today();
        final ArrayNode list = this.objectMapper.createArrayNode();
        for (final PinboardNote note : notes) {
            final long days = ChronoUnit.DAYS.between(today, note.getVisibleUntil());
            if (!note.getTexts().containsKey(refs.language) || days < 0 || days > TemplateCalendar.MAX_DAYS) {
                continue;
            }
            final ObjectNode entry = list.addObject();
            entry.put(TemplateJson.UNTIL, TemplateCalendar.relative(note.getVisibleUntil(), today));
            final ObjectNode titles = entry.putObject(TemplateJson.TITLE);
            final ObjectNode texts = entry.putObject(TemplateJson.TEXT);
            note.getTexts().forEach((view, text) -> {
                titles.put(view, text.getTitle());
                texts.put(view, text.getText());
            });
            if (note.getImageId() != null) {
                entry.put(TemplateJson.IMAGE, note.getImageId().toString());
            }
            if (note.getLinkUrl() != null) {
                entry.put(TemplateJson.LINK, note.getLinkUrl());
            }
            this.templateFields.fields(REFERENCES, entry, refs);
        }
        return list;
    }

    /** The notes of the template as drafts, only onto an empty pinboard — in the transaction of the template, after its photos ({@code ids}). */
    Uni<Void> created(final JsonNode template, final String from, final String language, final Set<String> others, final Map<String, String> ids) {
        // texts in several languages move to the website's as those of the pages do
        final JsonNode list = this.templateContent.inLanguage(template.path(TemplateJson.PINBOARD).deepCopy(), from, language, others);
        // put up at the same moment: their ids decide, the last one made comes first
        final Instant now = Instant.now();
        final List<PinboardNote> notes = new ArrayList<>();
        for (final TemplateNote read : this.notes(list, language, ids)) {
            final PinboardNote note = new PinboardNote();
            PinboardService.apply(note, new PinboardNoteDto(null, read.until(), read.texts(), TextRules.uuidOrNull(read.image()), read.link(),
                    PinboardNoteStatus.DRAFT, null));
            note.setPostedAt(now);
            // the last one first: the newest shows first, so they keep the order of the template
            notes.addFirst(note);
        }
        if (notes.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<Long> existing = this.noteRepository.count();
        return existing.flatMap(count -> {
            if (count > 0) {
                Log.infof("pinboard of the template left out: the pinboard has notes already");
                return Uni.createFrom().voidItem();
            }
            return Multi.createFrom().iterable(notes)
                    .onItem().transformToUniAndConcatenate(note -> this.noteRepository.persist(note))
                    .collect().last()
                    .invoke(() -> Log.infof("pinboard of the template applied: %d notes", notes.size()))
                    .replaceWithVoid();
        });
    }

    /** The notes of the template as its preview shows them, online; a photo keeps its key as its id (SiteTemplatePreview). */
    List<PinboardNotes.Note> preview(final JsonNode template, final String language, final Map<String, String> ids) {
        final List<PinboardNotes.Note> shown = new ArrayList<>();
        for (final TemplateNote read : this.notes(template.path(TemplateJson.PINBOARD), language, ids)) {
            final Map<String, String> titles = new HashMap<>();
            final Map<String, String> texts = new HashMap<>();
            read.texts().forEach((view, text) -> {
                titles.put(view, text.title());
                texts.put(view, text.text());
            });
            shown.add(new PinboardNotes.Note("note-" + (shown.size() + 1), read.until(), titles, texts, read.image(), read.link(), false));
        }
        return shown;
    }

    /** The notes of the template, each checked as if it were typed in — one that is not sensible (a template edited by hand) is left out. */
    private List<TemplateNote> notes(final JsonNode list, final String language, final Map<String, String> ids) {
        final List<TemplateNote> notes = new ArrayList<>();
        for (final JsonNode given : list) {
            final TemplateNote note = this.note(given, language, ids);
            if (note != null) {
                notes.add(note);
            }
        }
        return notes;
    }

    private TemplateNote note(final JsonNode given, final String language, final Map<String, String> ids) {
        try {
            final LocalDate until = LocalDate.parse(TemplateContent.dayFrom(given.path(TemplateJson.UNTIL).asString(""), this.siteClock.today()));
            final Map<String, String> titles = TemplateCalendar.texts(given.path(TemplateJson.TITLE), language);
            final Map<String, String> bodies = TemplateCalendar.texts(given.path(TemplateJson.TEXT), language);
            final Map<String, PinboardTextDto> texts = new LinkedHashMap<>();
            titles.forEach((view, title) -> texts.put(view, new PinboardTextDto(title, bodies.get(view))));
            final String link = given.path(TemplateJson.LINK).asString(null);
            final PinboardNoteDto dto = new PinboardNoteDto(null, until, texts, null, link, PinboardNoteStatus.DRAFT, null);
            if (!this.validator.validate(dto).isEmpty()) {
                Log.warnf("note of a template left out: not complete");
                return null;
            }
            PinboardRules.checkLink(dto);
            // a photo the template does not bring: the note comes without
            final String image = ids.get(given.path(TemplateJson.IMAGE).asString(""));
            return new TemplateNote(until, texts, image, link);
        } catch (final BadRequestException | DateTimeParseException exception) {
            Log.warnf("note of a template left out: %s", exception.getClass().getSimpleName());
            return null;
        }
    }
}
