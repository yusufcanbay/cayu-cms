package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.function.UnaryOperator;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.ContentContext;
import de.cayu.cms.core.component.control.ContentSteps;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;

/**
 * The format of a website template ({@code "format": "cayu-site-template", "version": n}) — templates are passed on and
 * loaded again later, also by a newer CaYu. A change of the format raises {@link #VERSION} and adds the step from the
 * one before to {@link #STEPS}; a template of an older version goes through every step up to now when it is read. One
 * of a newer version than this CaYu knows is refused (update CaYu first) — never read half. The blocks of its pages
 * have their own version ({@code "contentVersion"}, see ContentSteps) and are brought up to now as well.
 */
public final class TemplateFormat {

    public static final String FORMAT = "cayu-site-template";
    /** The edition of the file format (not how many versions are kept): a template file says which one it is written in. */
    public static final int VERSION = 15;
    /** How version 4 marked an entry below the main entry before it. */
    private static final String OLD_SUB = "sub";

    /** {@code STEPS.get(i)} turns version {@code i + 1} into {@code i + 2}. */
    private static final List<UnaryOperator<ObjectNode>> STEPS = List.of(TemplateFormat::withoutForeignPageLinks,
            TemplateFormat::withDaysFromToday, TemplateFormat::withContentVersion, TemplateFormat::withMenuLevels, TemplateFormat::withAddresses,
            TemplateFormat::withConsentField, TemplateFormat::withLanguagesAndVideos, TemplateFormat::withCalendar,
            TemplateFormat::withRegistration, TemplateFormat::withSocial, TemplateFormat::withFooter,
            TemplateFormat::withWaitlist, TemplateFormat::withCalendarLanguages, TemplateFormat::withPinboard);

    private TemplateFormat() {
    }

    /** A template of a newer version than this CaYu reads, or no template at all. */
    public static final class UnknownFormatException extends IllegalStateException {

        private final boolean newer;

        UnknownFormatException(final String message, final boolean newer) {
            super(message);
            this.newer = newer;
        }

        /** Made by a newer CaYu — updating this one helps. */
        public boolean isNewer() {
            return this.newer;
        }
    }

    /** Marks a template as one of this version. */
    public static ObjectNode stamped(final ObjectNode template) {
        template.put(TemplateJson.FORMAT, FORMAT);
        template.put(TemplateJson.VERSION, VERSION);
        template.put(TemplateJson.CONTENT_VERSION, ContentSteps.VERSION);
        return template;
    }

    /**
     * The template in the version of now: migrated step by step if it is older; one without a version counts as the
     * first. Works on a copy.
     */
    public static ObjectNode current(final JsonNode template) {
        if (!template.isObject()) {
            throw new UnknownFormatException("not a site template", false);
        }
        if (template.has(TemplateJson.FORMAT) && !FORMAT.equals(template.path(TemplateJson.FORMAT).asString())) {
            throw new UnknownFormatException("not a site template: " + template.path(TemplateJson.FORMAT).asString(), false);
        }
        final int version = template.path(TemplateJson.VERSION).asInt(1);
        if (version > VERSION) {
            throw new UnknownFormatException("site template of version " + version + ", this CaYu reads up to " + VERSION, true);
        }
        if (version < 1) {
            throw new UnknownFormatException("site template of version " + version, false);
        }
        final int contentVersion = template.path(TemplateJson.CONTENT_VERSION).asInt(1);
        if (contentVersion > ContentSteps.VERSION) {
            throw new UnknownFormatException("site template with content of version " + contentVersion + ", this CaYu reads up to "
                    + ContentSteps.VERSION, true);
        }
        if (contentVersion < 1) {
            throw new UnknownFormatException("site template with content of version " + contentVersion, false);
        }
        ObjectNode migrated = (ObjectNode) template.deepCopy();
        for (int step = version; step < VERSION; step++) {
            migrated = STEPS.get(step - 1).apply(migrated);
        }
        final ContentContext addresses = new Addresses(migrated);
        for (final JsonNode page : migrated.path(TemplateJson.PAGES)) {
            if (page.path(BlockJson.BLOCKS) instanceof ArrayNode blocks) {
                ContentSteps.applyTo(blocks, contentVersion, addresses);
            }
        }
        return stamped(migrated);
    }

    /**
     * Where the content steps put an address that moves out of a block of the template: the main one — all its values the placeholders of the
     * basics ({@code [[Name]]} …) — stays the one typed before the template is applied; any other becomes one of the template's addresses.
     */
    private static final class Addresses implements ContentContext {

        private final ObjectNode template;

        Addresses(final ObjectNode template) {
            this.template = template;
        }

        @Override
        public String address(final ObjectNode values) {
            boolean main = true;
            for (final ContactField field : ContactField.values()) {
                final JsonNode value = values.get(field.key());
                main = main && (value == null || value.asString().equals("[[" + field.placeholder() + "]]"));
            }
            if (main) {
                return null;
            }
            if (!(this.template.get(TemplateJson.ADDRESSES) instanceof ArrayNode)) {
                this.template.putArray(TemplateJson.ADDRESSES);
            }
            final ArrayNode list = (ArrayNode) this.template.get(TemplateJson.ADDRESSES);
            for (final JsonNode address : list) {
                if (AddressBook.values(address).equals(AddressBook.values(values))) {
                    return TemplateJson.ADDRESS_REF + address.path(TemplateJson.KEY).asString();
                }
            }
            final String key = "a" + (list.size() + 1);
            final ObjectNode added = AddressBook.values(values);
            added.put(TemplateJson.KEY, key);
            list.add(added);
            return TemplateJson.ADDRESS_REF + key;
        }
    }

    /**
     * 1 → 2: the page a checkbox links ({@code linkPageId}) is named in the form's {@code links} by its key in the
     * template. Version 1 carried the id of the website it was made of — it means nothing elsewhere, so the link goes.
     */
    private static ObjectNode withoutForeignPageLinks(final ObjectNode template) {
        for (final JsonNode form : template.path(TemplateJson.FORMS)) {
            for (final ObjectNode field : FormDefinition.fields(form.path(TemplateJson.DEFINITION))) {
                field.remove(FormJson.LINK_PAGE_ID);
                field.remove(FormJson.LINK_LABEL);
            }
        }
        return template;
    }

    /**
     * 2 → 3: a date may be counted from the day the template is opened ({@code "$date:+21:fri"}), so its events are never
     * past; a template may come with easy language ({@code "easyLanguage": true}, texts in {@code "de-x-easy"}, a page's
     * {@code "easyTitle"}). Older templates have neither — nothing to change; an older CaYu refuses the new ones instead
     * of saving "$date:…" as a day.
     */
    private static ObjectNode withDaysFromToday(final ObjectNode template) {
        return template;
    }

    /**
     * 3 → 4: the blocks of the pages carry their version ({@code "contentVersion"}); older templates have none and count
     * as the first. Nothing to change — an older CaYu refuses the new ones instead of reading blocks it does not know.
     */
    private static ObjectNode withContentVersion(final ObjectNode template) {
        return template;
    }

    /**
     * 5 → 6: a contact box shows one of the website's addresses ({@code "address": "$address:a1"}, or none for the main one) instead of its own;
     * addresses besides the main one come in {@code "addresses"}. Nothing to change here — the blocks follow their own step (ContentSteps); an
     * older CaYu refuses the new ones instead of reading contact boxes without an address.
     */
    private static ObjectNode withAddresses(final ObjectNode template) {
        return template;
    }

    /**
     * 6 → 7: the consent to the privacy policy is a field of the form ({@code "type": "consent"}) — before, the form block always asked for it
     * below the fields; now every form of the template gets it as its last field, so the website asks as before.
     */
    private static ObjectNode withConsentField(final ObjectNode template) {
        for (final JsonNode form : template.path(TemplateJson.FORMS)) {
            FormDefinition.withConsentAtEnd(form.path(TemplateJson.DEFINITION));
        }
        return template;
    }

    /**
     * 7 → 8: a template may come in further languages ({@code "languages": ["en"]}, texts {@code {"de": …, "en": …}}, a page's {@code "views"},
     * a menu label or an alt text as {@code {"de": …, "en": …}} instead of one text), with videos and subtitles besides photos (.webm, .mp4,
     * .vtt), posts with their day ({@code "postDate": "$date:-12"}) and links to its pages ({@code "$page:kontakt"}). Older templates have none of it — nothing to change; an older CaYu
     * refuses the new ones instead of applying half of them.
     */
    private static ObjectNode withLanguagesAndVideos(final ObjectNode template) {
        return template;
    }

    /**
     * 8 → 9: a template may bring dates of the calendar ({@code "calendar"}: categories and dates, days from today), and the block "Termine" may show
     * them ({@code "source": "calendar"}, categories as {@code "$category:c1"}). Older templates have none — nothing to change; an older CaYu
     * refuses the new ones instead of showing empty blocks.
     */
    private static ObjectNode withCalendar(final ObjectNode template) {
        return template;
    }

    /**
     * 9 → 10: a date of the calendar may let people sign up ({@code "registration"}: places, persons, choice of days, last day from today; ticket #31).
     * Older templates have none — nothing to change; an older CaYu refuses the new ones instead of dropping the registration.
     */
    private static ObjectNode withRegistration(final ObjectNode template) {
        return template;
    }

    /**
     * 10 → 11: an own template may bring the website's social media links ({@code "social"}: platform and address; ticket #28). Older templates have
     * none — nothing to change; an older CaYu refuses the new ones instead of dropping the links.
     */
    private static ObjectNode withSocial(final ObjectNode template) {
        return template;
    }

    /**
     * 11 → 12: an own template may bring the footer whole ({@code "footer"}: blocks, legal pages, columns; ticket #45). Older templates have none —
     * nothing to change: the website made from them gets the footer made from their footer menu; an older CaYu refuses the new ones instead of
     * dropping the footer.
     */
    private static ObjectNode withFooter(final ObjectNode template) {
        return template;
    }

    /**
     * 12 → 13: the registration of a date may have a waiting list ({@code "waitlist": true}; ticket #42). Older templates have none — read as off,
     * nothing to change; an older CaYu refuses the new ones instead of dropping the waiting list.
     */
    private static ObjectNode withWaitlist(final ObjectNode template) {
        return template;
    }

    /**
     * 13 → 14: title, place and note of a date of the calendar, and the name of a category, may come in each language of the template
     * ({@code {"de": …, "de-x-easy": …, "en": …}}) like the texts of a page, instead of one text in its main language. Older templates have one text —
     * read as the main language, nothing to change; an older CaYu refuses the new ones instead of dropping the other languages.
     */
    private static ObjectNode withCalendarLanguages(final ObjectNode template) {
        return template;
    }

    /**
     * 14 → 15: a template may bring notes of the pinboard ({@code "pinboard"}; ticket #55) and the block that shows them. Older templates have none —
     * nothing to change; an older CaYu refuses the new ones instead of dropping the notes.
     */
    private static ObjectNode withPinboard(final ObjectNode template) {
        return template;
    }

    /**
     * 4 → 5: a menu entry says how deep it is ({@code "level": 1}, up to three levels) instead of only whether it is below
     * the main entry before it ({@code "sub": true}).
     */
    private static ObjectNode withMenuLevels(final ObjectNode template) {
        for (final JsonNode menu : template.path(TemplateJson.MENUS)) {
            for (final JsonNode entry : menu) {
                if (entry instanceof final ObjectNode item && item.has(OLD_SUB)) {
                    if (item.path(OLD_SUB).asBoolean(false)) {
                        item.put(TemplateJson.LEVEL, 1);
                    }
                    item.remove(OLD_SUB);
                }
            }
        }
        return template;
    }
}
