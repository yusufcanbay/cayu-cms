package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.setting.boundary.DesignChoice;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.control.SiteJson;

/**
 * What applying a website template and showing it before have in common: the basics in their {@code [[…]]}, the ids of
 * photos and forms, the texts in the website's language and the look.
 */
@ApplicationScoped
public class TemplateContent {

    /** Fields whose value must be one of a kind (a phone number …): a placeholder left there is dropped, not saved. */
    private static final Set<FieldKind> TYPED = Set.of(FieldKind.PHONE, FieldKind.EMAIL, FieldKind.URL, FieldKind.TIME,
            FieldKind.DATE, FieldKind.NUMBER);
    /**
     * A day counted from the one the template is opened on: {@code $date:+21}, or the first Friday from then {@code $date:+21:fri}, or
     * before it ({@code $date:-12}, the day of a post). "$date:", "+" or "-", 1 to 3 digits, optionally ":" and a weekday (see dayFrom).
     * "$date:+7" ✓, "$date:+21:fri" ✓, "$date:-7" ✓, "$date:7" ✗ (no sign), "$date:+21:friday" ✗ (only the first three letters).
     */
    private static final Pattern DATE = Pattern.compile("\\$date:([+-]\\d{1,3})(?::(mon|tue|wed|thu|fri|sat|sun))?");
    /** A weekday in DATE: its first three letters, "fri". */
    private static final int SHORT_WEEKDAY = 3;
    /** Templates that do not say: written in German. */
    private static final String DEFAULT_LANGUAGE = "de";

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    SiteClock siteClock;

    @Inject
    ObjectMapper objectMapper;

    /** The language the template's texts are written in ({@code {"de": …}}). */
    public String language(final JsonNode template) {
        return template.path(TemplateJson.LANGUAGE).asString(DEFAULT_LANGUAGE);
    }

    /** The further languages of the template ({@code "languages": ["en"]}) — valid language keys only, never its main one. */
    public Set<String> otherLanguages(final JsonNode template) {
        final String main = this.language(template);
        final Set<String> others = new LinkedHashSet<>();
        for (final JsonNode language : template.path(TemplateJson.LANGUAGES)) {
            final String key = language.asString("");
            if (key.matches(Languages.KEY_PATTERN) && !Languages.isEasy(key) && !key.equals(main)) {
                others.add(key);
            }
        }
        return others;
    }

    /** A text of the template that is one text ({@code "Team"}) or one per language ({@code {"de": "Team", "en": "Team"}}): the one in it. */
    public static String text(final JsonNode value, final String language) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        return value.isObject() ? value.path(language).asString("") : value.asString("");
    }

    /** A text of the template in each of the given languages it has; one text counts for the first of them. */
    public static Map<String, String> texts(final JsonNode value, final List<String> languages) {
        final Map<String, String> texts = new LinkedHashMap<>();
        if (value != null && value.isString()) {
            texts.put(languages.getFirst(), value.asString());
            return texts;
        }
        for (final String language : languages) {
            final String text = text(value, language);
            if (!text.isEmpty()) {
                texts.put(language, text);
            }
        }
        return texts;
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
        } catch (final JacksonException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * {@code "$media:hero"} → the id of the photo, {@code "$form:contact"} → the id of the form, {@code "$date:+21:fri"} →
     * a day from today (the dates of a template are never past when it is opened).
     */
    public JsonNode resolved(final JsonNode node, final Map<String, String> ids) {
        if (node.isString() && ids.containsKey(node.asString())) {
            return this.objectMapper.getNodeFactory().stringNode(ids.get(node.asString()));
        }
        if (node.isString() && node.asString().startsWith("$date:")) {
            final LocalDate today = this.siteClock.today();
            return this.objectMapper.getNodeFactory().stringNode(dayFrom(node.asString(), today));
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
        return this.inLanguage(node, from, language, Set.of());
    }

    /**
     * Like {@link #inLanguage(JsonNode, String, String)} for a template in further languages ({@code others}): a website in its main language
     * keeps them all; one with another main language gets only the main texts — the others are left out, they are no language of it.
     */
    public JsonNode inLanguage(final JsonNode node, final String from, final String language, final Set<String> others) {
        if (language.equals(from)) {
            return node;
        }
        if (node.isObject()) {
            final ObjectNode object = (ObjectNode) node;
            final String fromEasy = Languages.easy(from);
            final Set<String> textKeys = new HashSet<>(Set.of(from, fromEasy));
            others.forEach(other -> {
                textKeys.add(other);
                textKeys.add(Languages.easy(other));
            });
            final boolean text = object.has(from) && textKeys.containsAll(iterableToSet(object.propertyNames().iterator()));
            if (text) {
                others.forEach(other -> {
                    object.remove(other);
                    object.remove(Languages.easy(other));
                });
                object.set(language, object.remove(from));
                // a language without easy language (Leichte Sprache, Easy Read) leaves those texts out
                final JsonNode easy = object.remove(fromEasy);
                if (easy != null && Languages.EASY_SUPPORTED.contains(language)) {
                    object.set(Languages.easy(language), easy);
                }
            }
            object.properties().forEach(entry -> this.inLanguage(entry.getValue(), from, language, others));
        } else if (node.isArray()) {
            node.forEach(item -> this.inLanguage(item, from, language, others));
        }
        return node;
    }

    private static Set<String> iterableToSet(final Iterator<String> names) {
        final Set<String> set = new HashSet<>();
        names.forEachRemaining(set::add);
        return set;
    }

    /** The kind of a page in a template — a page if it says none. */
    static PageType pageType(final JsonNode page) {
        return PageType.valueOf(pageTypeName(page));
    }

    /** Whether CaYu knows the kind the page says (a template from somebody else can say anything). */
    static boolean hasKnownPageType(final JsonNode page) {
        final String name = pageTypeName(page);
        return Arrays.stream(PageType.values()).anyMatch(type -> type.name().equals(name));
    }

    private static String pageTypeName(final JsonNode page) {
        return page.path(TemplateJson.TYPE).asString(PageType.PAGE.name());
    }

    /** {@code $date:+21} → the day 21 days after {@code today}, {@code $date:+21:fri} → the first Friday from then; else unchanged. */
    static String dayFrom(final String token, final LocalDate today) {
        // the parts of a DATE
        // how many days later: 21
        final int days = 1;
        // the weekday from then on: fri — null without
        final int weekday = 2;
        final Matcher matcher = DATE.matcher(token);
        if (!matcher.matches()) {
            return token;
        }
        final LocalDate day = today.plusDays(Long.parseLong(matcher.group(days)));
        final String weekdayName = matcher.group(weekday);
        if (weekdayName == null) {
            return day.toString();
        }
        final DayOfWeek next = weekdayOf(weekdayName);
        return day.with(TemporalAdjusters.nextOrSame(next)).toString();
    }

    /** "fri" → FRIDAY: by its name, never by its place in a list. DATE lets only the seven through. */
    private static DayOfWeek weekdayOf(final String shortName) {
        for (final DayOfWeek day : DayOfWeek.values()) {
            final String name = day.name().substring(0, SHORT_WEEKDAY).toLowerCase(Locale.ROOT);
            if (name.equals(shortName)) {
                return day;
            }
        }
        throw new IllegalArgumentException("no weekday: " + shortName);
    }

    /**
     * The addresses of a website made from the template ({@code template} with the basics already in their {@code [[…]]}): the main one from the
     * basics, then those the template brings — a value still a {@code [[…]]} (not typed in) left out, an address like one before made once. Each
     * gets its id from {@code newId}; {@code ids} learns which one a {@code $address:a2} stands for.
     */
    public ArrayNode addresses(final JsonNode template, final Map<String, String> basics, final Supplier<String> newId, final Map<String, String> ids) {
        final AddressBook book = new AddressBook(this.objectMapper.createArrayNode(), newId);
        final ObjectNode main = this.objectMapper.createObjectNode();
        for (final ContactField field : ContactField.values()) {
            final String value = basics.get(field.placeholder());
            if (value != null && !value.isBlank() && !value.contains("[[")) {
                main.put(field.key(), value.strip());
            }
        }
        if (!main.isEmpty()) {
            book.address(main);
        }
        for (final JsonNode address : template.path(TemplateJson.ADDRESSES)) {
            final ObjectNode values = AddressBook.values(address);
            values.properties().removeIf(value -> value.getValue().asString().contains("[["));
            if (!values.isEmpty()) {
                ids.put(TemplateJson.ADDRESS_REF + address.path(TemplateJson.KEY).asString(), book.address(values));
            }
        }
        return book.list();
    }

    /**
     * A phone number, mail address … not typed in yet: left out (the field stays empty), never saved as "[[…]]". So is an address the template
     * does not bring ({@code $address:…} still there) — the block shows the main one — and a category of dates that did not come
     * ({@code $category:…}).
     */
    public void withoutTypedPlaceholders(final JsonNode block) {
        this.componentRegistry.find(block.path(BlockJson.TYPE).asString()).ifPresent(schema -> {
            if (block.path(BlockJson.DATA).isObject()) {
                this.withoutTypedPlaceholders(schema.fields(), (ObjectNode) block.path(BlockJson.DATA));
            }
        });
    }

    /** The template's look on top of the default one (never a logo — that is the website's own). */
    public DesignDto design(final JsonNode given) {
        final DesignDto base = DesignDto.DEFAULT;
        final JsonNode palettes = given.path(SiteJson.CUSTOM_PALETTES);
        return new DesignDto(given.path(SiteJson.COLOR).asString(base.color()), DesignChoice.read(given, SiteJson.SCHEME, base.scheme()),
                DesignChoice.read(given, SiteJson.CORNERS, base.corners()), DesignChoice.read(given, SiteJson.FONT, base.font()), DesignChoice.read(given, SiteJson.NAV, base.nav()),
                null, true, given.path(SiteJson.THEME).asString(base.theme()), given.path(SiteJson.CUSTOM_COLOR).asString(null),
                palettes.isObject() ? palettes : null, DesignChoice.read(given, SiteJson.BACKGROUND, base.background()),
                given.path(SiteJson.ACCENT_COLOR).asString(null), DesignChoice.read(given, SiteJson.PORTRAITS, base.portraits()),
                given.path(SiteJson.STICKY_HEADER).asBoolean(base.stickyHeader()),
                given.path(SiteJson.CONTACT_BAR).asBoolean(base.contactBar()), DesignChoice.read(given, SiteJson.FOOTER, base.footer()),
                DesignChoice.read(given, SiteJson.WIDTH, base.width()), DesignChoice.read(given, SiteJson.HEADER_TONE, base.headerTone()),
                given.path(SiteJson.HEADER_ON_PHOTO).asBoolean(base.headerOnPhoto()));
    }

    /** The basics a template is shown with before it is applied ({@code "example"}), as placeholder name → value. */
    public Map<String, String> example(final JsonNode template) {
        final Map<String, String> example = new LinkedHashMap<>();
        for (final String name : ContactField.placeholders()) {
            final String value = template.path(TemplateJson.EXAMPLE).path(name).asString(null);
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
            } else if (field.kind() == FieldKind.ADDRESS && entry.getValue().asString().startsWith(TemplateJson.ADDRESS_REF)) {
                entries.remove();
            } else if (field.kind() == FieldKind.CATEGORIES && entry.getValue() instanceof final ArrayNode categories) {
                // a category the calendar did not take (it had dates already): the block shows the dates of the others, or all
                categories.removeIf(category -> category.asString().startsWith(TemplateJson.CATEGORY_REF));
            }
        }
    }
}
