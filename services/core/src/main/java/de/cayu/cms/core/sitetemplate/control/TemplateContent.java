package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.setting.boundary.DesignDto;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What applying a website template and showing it before have in common: the basics in their {@code [[…]]}, the ids of
 * photos and forms, the texts in the website's language and the look.
 */
@ApplicationScoped
public class TemplateContent {

    /** The six basics asked for before a template is applied — the same placeholders in every template. */
    public static final List<String> BASICS = List.of("Name", "Straße und Hausnummer", "PLZ", "Ort", "Telefon", "E-Mail");

    /** Fields whose value must be one of a kind (a phone number …): a placeholder left there is dropped, not saved. */
    private static final Set<FieldKind> TYPED = Set.of(FieldKind.PHONE, FieldKind.EMAIL, FieldKind.URL, FieldKind.TIME,
            FieldKind.DATE, FieldKind.NUMBER);
    /**
     * A day counted from the one the template is opened on: {@code $date:+21}, or the first Friday from then
     * {@code $date:+21:fri}. "$date:", "+", 1 to 3 digits (group 1), optionally ":" and a weekday (group 2).
     * "$date:+7" ✓, "$date:+21:fri" ✓, "$date:-7" ✗, "$date:+21:friday" ✗ (only the first three letters).
     */
    private static final Pattern DATE = Pattern.compile("\\$date:\\+(\\d{1,3})(?::(mon|tue|wed|thu|fri|sat|sun))?");
    private static final List<String> WEEKDAYS = List.of("mon", "tue", "wed", "thu", "fri", "sat", "sun");
    /** The day changes in German time, as on the website. */
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Templates that do not say: written in German. */
    private static final String DEFAULT_LANGUAGE = "de";

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ObjectMapper objectMapper;

    /** The language the template's texts are written in ({@code {"de": …}}). */
    public String language(final JsonNode template) {
        return template.path("language").asText(DEFAULT_LANGUAGE);
    }

    /** The given basics (placeholder name → value) in their {@code [[…]]} — as JSON text, so a name with quotes stays a name. */
    public JsonNode filledIn(final JsonNode template, final Map<String, String> basics) {
        try {
            String json = this.objectMapper.writeValueAsString(template);
            for (final Map.Entry<String, String> value : basics.entrySet()) {
                if (value.getValue() != null && !value.getValue().isBlank()) {
                    final String quoted = this.objectMapper.writeValueAsString(value.getValue().strip());
                    json = json.replace("[[" + value.getKey() + "]]", quoted.substring(1, quoted.length() - 1));
                }
            }
            return this.objectMapper.readTree(json);
        } catch (final JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * {@code "$media:hero"} → the id of the photo, {@code "$form:contact"} → the id of the form, {@code "$date:+21:fri"} →
     * a day from today (the dates of a template are never past when it is opened).
     */
    public JsonNode resolved(final JsonNode node, final Map<String, String> ids) {
        if (node.isTextual() && ids.containsKey(node.asText())) {
            return this.objectMapper.getNodeFactory().textNode(ids.get(node.asText()));
        }
        if (node.isTextual() && node.asText().startsWith("$date:")) {
            final LocalDate today = LocalDate.now(ZONE);
            return this.objectMapper.getNodeFactory().textNode(dayFrom(node.asText(), today));
        }
        if (node.isObject()) {
            final ObjectNode object = (ObjectNode) node;
            object.properties().forEach(entry -> entry.setValue(this.resolved(entry.getValue(), ids)));
        } else if (node.isArray()) {
            final ArrayNode array = (ArrayNode) node;
            for (int index = 0; index < array.size(); index++) {
                array.set(index, this.resolved(array.get(index), ids));
            }
        }
        return node;
    }

    /**
     * Texts written in the template's language ({@code {"de": …}}, with its easy language {@code "de-x-easy"}); a website
     * with another main language gets them there.
     */
    public JsonNode inLanguage(final JsonNode node, final String from, final String language) {
        if (language.equals(from)) {
            return node;
        }
        if (node.isObject()) {
            final ObjectNode object = (ObjectNode) node;
            final String fromEasy = Languages.easy(from);
            final boolean text = object.has(from) && (object.size() == 1 || object.size() == 2 && object.has(fromEasy));
            if (text) {
                object.set(language, object.remove(from));
                // a language without easy language (Leichte Sprache, Easy Read) leaves those texts out
                final JsonNode easy = object.remove(fromEasy);
                if (easy != null && Languages.EASY_SUPPORTED.contains(language)) {
                    object.set(Languages.easy(language), easy);
                }
            }
            object.properties().forEach(entry -> this.inLanguage(entry.getValue(), from, language));
        } else if (node.isArray()) {
            node.forEach(item -> this.inLanguage(item, from, language));
        }
        return node;
    }

    /** {@code $date:+21} → the day 21 days after {@code today}, {@code $date:+21:fri} → the first Friday from then; else unchanged. */
    static String dayFrom(final String token, final LocalDate today) {
        final Matcher matcher = DATE.matcher(token);
        if (!matcher.matches()) {
            return token;
        }
        final LocalDate day = today.plusDays(Long.parseLong(matcher.group(1)));
        if (matcher.group(2) == null) {
            return day.toString();
        }
        final DayOfWeek weekday = DayOfWeek.of(WEEKDAYS.indexOf(matcher.group(2)) + 1);
        return day.with(TemporalAdjusters.nextOrSame(weekday)).toString();
    }

    /** A phone number, mail address … not typed in yet: left out (the field stays empty), never saved as "[[…]]". */
    public void withoutTypedPlaceholders(final JsonNode block) {
        this.componentRegistry.find(block.path("type").asText()).ifPresent(schema -> {
            if (block.path(BlockJson.DATA).isObject()) {
                this.withoutTypedPlaceholders(schema.fields(), (ObjectNode) block.path(BlockJson.DATA));
            }
        });
    }

    /** The template's look on top of the default one (never a logo — that is the website's own). */
    public DesignDto design(final JsonNode given) {
        final DesignDto base = DesignDto.DEFAULT;
        final JsonNode palettes = given.path("customPalettes");
        return new DesignDto(given.path("color").asText(base.color()), given.path("scheme").asText(base.scheme()),
                given.path("corners").asText(base.corners()), given.path("font").asText(base.font()), given.path("nav").asText(base.nav()),
                null, true, given.path("theme").asText(base.theme()), given.path("customColor").asText(null),
                palettes.isObject() ? palettes : null, given.path("background").asText(base.background()),
                given.path("accentColor").asText(null), given.path("portraits").asText(base.portraits()),
                given.path("stickyHeader").asBoolean(base.stickyHeader()), given.path("footer").asText(base.footer()));
    }

    /** The basics a template is shown with before it is applied ({@code "example"}), as placeholder name → value. */
    public Map<String, String> example(final JsonNode template) {
        final Map<String, String> example = new LinkedHashMap<>();
        for (final String name : BASICS) {
            final String value = template.path("example").path(name).asText(null);
            if (value != null) {
                example.put(name, value);
            }
        }
        return example;
    }

    private void withoutTypedPlaceholders(final Map<String, FieldSchema> fields, final ObjectNode data) {
        final Iterator<Map.Entry<String, JsonNode>> entries = data.properties().iterator();
        while (entries.hasNext()) {
            final Map.Entry<String, JsonNode> entry = entries.next();
            final FieldSchema field = fields.get(entry.getKey());
            if (field == null) {
                continue;
            }
            if (field.kind() == FieldKind.LIST && entry.getValue().isArray()) {
                entry.getValue().forEach(item -> {
                    if (item.isObject()) {
                        this.withoutTypedPlaceholders(field.fields(), (ObjectNode) item);
                    }
                });
            } else if (TYPED.contains(field.kind()) && entry.getValue().toString().contains("[[")) {
                entries.remove();
            }
        }
    }

    /** The fields of a form definition — of every step, or of the older shape without steps. */
    public static List<ObjectNode> formFields(final JsonNode definition) {
        final List<ObjectNode> fields = new ArrayList<>();
        definition.path(FormJson.STEPS).forEach(step -> step.path(FormJson.FIELDS).forEach(field -> fields.add((ObjectNode) field)));
        definition.path(FormJson.FIELDS).forEach(field -> fields.add((ObjectNode) field));
        return fields;
    }

    /** The field with this id in a form definition, or null. */
    public static ObjectNode formField(final JsonNode definition, final String id) {
        return formFields(definition).stream().filter(field -> id.equals(field.path("id").asText())).findFirst().orElse(null);
    }
}
