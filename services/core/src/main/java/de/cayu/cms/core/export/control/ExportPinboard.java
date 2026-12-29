package de.cayu.cms.core.export.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.core.JacksonException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.pinboard.boundary.PinboardNoteDto;
import de.cayu.cms.core.pinboard.control.PinboardNoteRepository;
import de.cayu.cms.core.pinboard.control.PinboardRules;
import de.cayu.cms.core.pinboard.control.PinboardService;
import de.cayu.cms.core.pinboard.entity.PinboardNote;

/**
 * The notes of the pinboard in an export ({@code "pinboard": […]}, from format version 12), as the admin sends them (PinboardNoteDto: its names are part of
 * the format — renamed → raise FORMAT_VERSION). Read back, each note is checked as if it were typed in; one that is over comes too, it can be put up again.
 */
@ApplicationScoped
public class ExportPinboard {

    @Inject
    PinboardNoteRepository noteRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    Validator validator;

    @Inject
    ObjectMapper objectMapper;

    /** Not a pinboard as the export writes it. */
    static final class BadPinboardException extends IllegalArgumentException {

        BadPinboardException(final String message) {
            super(message);
        }
    }

    public Uni<List<PinboardNote>> load() {
        return this.noteRepository.listNewestFirst();
    }

    ArrayNode written(final List<PinboardNote> notes) {
        final ArrayNode list = this.objectMapper.createArrayNode();
        notes.forEach(note -> {
            final PinboardNoteDto dto = PinboardService.toDto(note);
            list.add(this.objectMapper.<JsonNode>valueToTree(dto));
        });
        return list;
    }

    /** The notes of an export, checked; {@code views}: the language views of the website they come to — texts of others are left out. */
    List<PinboardNote> read(final JsonNode list, final Set<String> views) {
        final List<PinboardNote> notes = new ArrayList<>();
        final Set<UUID> ids = new HashSet<>();
        for (final JsonNode given : list) {
            final PinboardNoteDto dto = this.valid(given);
            if (dto.id() == null || !ids.add(dto.id())) {
                throw new BadPinboardException("note without id or twice");
            }
            if (dto.postedAt() == null) {
                throw new BadPinboardException("note without the day it was put up");
            }
            final PinboardNote note = new PinboardNote();
            note.setId(dto.id());
            note.setPostedAt(dto.postedAt());
            PinboardService.apply(note, dto);
            note.getTexts().keySet().retainAll(views);
            if (note.getTexts().isEmpty()) {
                throw new BadPinboardException("note without texts in a view of the website");
            }
            notes.add(note);
        }
        return notes;
    }

    /** The notes of the export instead of those there — in the caller's transaction; a picture the website does not have is left out. */
    Uni<Void> replaced(final List<PinboardNote> notes) {
        // any order: a set of ids
        final Uni<List<Media>> media = this.mediaRepository.listAll();
        return media.invoke(found -> {
                    final Set<UUID> known = found.stream().map(Media::getId).collect(Collectors.toSet());
                    notes.stream().filter(note -> !known.contains(note.getImageId())).forEach(note -> note.setImageId(null));
                })
                .chain(() -> this.noteRepository.deleteAll())
                .chain(() -> Multi.createFrom().iterable(notes)
                        .onItem().transformToUniAndConcatenate(note -> this.noteRepository.persist(note))
                        .collect().last())
                .chain(() -> this.noteRepository.flush())
                .invoke(() -> Log.infof("pinboard imported: %d notes", notes.size()));
    }

    private PinboardNoteDto valid(final JsonNode given) {
        final PinboardNoteDto dto;
        try {
            dto = this.objectMapper.treeToValue(given, PinboardNoteDto.class);
        } catch (final JacksonException exception) {
            // not of the form written by the export (the message would quote the file)
            throw new BadPinboardException("part of the pinboard not readable");
        }
        if (dto == null || !this.validator.validate(dto).isEmpty()) {
            throw new BadPinboardException("part of the pinboard not valid");
        }
        try {
            PinboardRules.checkLink(dto);
        } catch (final BadRequestException exception) {
            // the code says which rule, never what the file says
            throw new BadPinboardException("note against " + exception.getMessage());
        }
        return dto;
    }
}
