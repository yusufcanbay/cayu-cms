package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.PageView;

/**
 * What a search engine can read without guessing (schema.org as JSON-LD, ticket #9), made from what the website has: on the home page the
 * website itself — name, address, phone, mail, logo and opening hours —, on a post the post, and on every page the dates its events blocks show.
 * Nothing typed twice, no field of its own.
 */
@ApplicationScoped
public class StructuredData {

    private static final String CONTEXT = "https://schema.org";
    private static final String KEY_CONTEXT = "@context";
    private static final String KEY_TYPE = "@type";
    private static final String KEY_NAME = "name";
    private static final String KEY_URL = "url";
    private static final String KEY_IMAGE = "image";
    /** With opening hours the website is a place people come to (shown with its hours), else an organisation. */
    private static final String TYPE_PLACE = "LocalBusiness";
    private static final String TYPE_ORGANIZATION = "Organization";
    /** The start of a phone link (SiteTemplateExtensions.telHref) — schema.org takes the number after it, with its country code. */
    private static final String TEL = "tel:";

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteLayout layout;

    @Inject
    SiteMedia media;

    @Inject
    BlockTemplates blockTemplates;

    /**
     * The JSON-LD of a page, ready for {@code <script type="application/ld+json">} — null for a page that has nothing to say beyond its
     * text. A browser does not run it, so it is no script for the Content-Security-Policy.
     *
     * @param base       the address of the website
     * @param shareImage the picture of the page ({@link SharePreview#image}), or null
     */
    String of(final SiteModel model, final PageView page, final String base, final Map<String, String> shareImage) {
        final List<ObjectNode> things = new ArrayList<>();
        if (page.type() == PageType.POST) {
            things.add(this.post(model, page, base, shareImage));
        } else if (page.path().equals(model.homeHrefs().get(page.view()))) {
            things.add(this.website(model, page, base));
        }
        things.addAll(this.events(model, page));
        if (things.isEmpty()) {
            return null;
        }
        final ObjectNode data;
        if (things.size() == 1) {
            data = things.getFirst();
        } else {
            // several things on one page: one graph
            data = this.objectMapper.createObjectNode();
            data.putArray("@graph").addAll(things);
        }
        // every thing names the vocabulary once, at the top
        things.forEach(thing -> thing.remove(KEY_CONTEXT));
        final ObjectNode withContext = this.objectMapper.createObjectNode().put(KEY_CONTEXT, CONTEXT);
        withContext.setAll(data);
        final String json = this.objectMapper.writeValueAsString(withContext);
        // inside <script> a text could otherwise end it early ("</script>"); \u003c is the same character for a JSON reader
        return json.replace("<", "\\u003c");
    }

    /** The dates the events blocks of the page show (their own list or the calendar), each an Event — the same ones and as many as the page shows. */
    private List<ObjectNode> events(final SiteModel model, final PageView page) {
        final List<ObjectNode> events = new ArrayList<>();
        for (final JsonNode block : page.blocks()) {
            if (!Components.EVENTS.equals(block.path(BlockJson.TYPE).asString()) || !(block.get(BlockJson.DATA) instanceof final ObjectNode data)) {
                continue;
            }
            try {
                events.addAll(this.eventsOf(model, page, data));
            } catch (final RuntimeException exception) {
                // as with the block on the page: a broken one never takes the whole website down
                Log.warnf("dates of block '%s' could not be read for search engines, skipped (page %s): %s", block.path(BlockJson.ID).asString(), page.path(),
                        exception.getMessage());
            }
        }
        return events;
    }

    /** The dates one events block shows. */
    private List<ObjectNode> eventsOf(final SiteModel model, final PageView page, final ObjectNode data) {
        final Map<String, Object> values = this.blockTemplates.blockValues(Components.EVENTS, data, model, page.view(),
                model.country().locale(page.htmlLang()), SiteRenderer.PUBLIC);
        final List<ObjectNode> events = new ArrayList<>();
        if (values.get(Components.FIELD_EVENTS) instanceof final List<?> shown) {
            for (final Object entry : shown) {
                if (entry instanceof final Map<?, ?> date) {
                    events.add(this.event(model, page, date));
                }
            }
        }
        return events;
    }

    /** One date: its name, first and last day (with the times where given) and its place. */
    private ObjectNode event(final SiteModel model, final PageView page, final Map<?, ?> date) {
        final ObjectNode event = this.objectMapper.createObjectNode();
        event.put(KEY_TYPE, "Event");
        event.put(KEY_NAME, this.text(date.get(CalendarEvents.TITLE), model, page));
        final String first = String.valueOf(date.get(CalendarEvents.DATE));
        final String last = EventList.lastDay(date).toString();
        event.put("startDate", withTime(first, date.get(CalendarEvents.FROM)));
        final Object end = date.get(CalendarEvents.TO);
        if (!last.equals(first) || end instanceof String) {
            event.put("endDate", withTime(last, end));
        }
        final String place = this.text(date.get(CalendarEvents.PLACE), model, page);
        if (!place.isEmpty()) {
            final ObjectNode location = event.putObject("location");
            location.put(KEY_TYPE, "Place");
            location.put(KEY_NAME, place);
        }
        return event;
    }

    /** {@code 2027-01-12} or with a time {@code 2027-01-12T15:00} (local time of the place, as on the page). */
    private static String withTime(final String day, final Object time) {
        if (time instanceof final String clock && !clock.isBlank()) {
            return day + "T" + clock;
        }
        return day;
    }

    /** A text of a date: one string from the calendar, or the texts per language of the block's own list. */
    private String text(final Object value, final SiteModel model, final PageView page) {
        if (value instanceof final Map<?, ?> texts) {
            final Map<String, String> byLanguage = new LinkedHashMap<>();
            texts.forEach((language, text) -> byLanguage.put(String.valueOf(language), String.valueOf(text)));
            return CalendarEvents.text(byLanguage, page.view(), model.defaultLanguage());
        }
        if (value instanceof final String text) {
            return text;
        }
        return "";
    }

    private ObjectNode website(final SiteModel model, final PageView page, final String base) {
        final List<Map<String, String>> days = this.layout.footerHours(model, page.view());
        final ObjectNode site = this.objectMapper.createObjectNode();
        site.put(KEY_CONTEXT, CONTEXT);
        site.put(KEY_TYPE, days.isEmpty() ? TYPE_ORGANIZATION : TYPE_PLACE);
        site.put(KEY_NAME, model.siteName());
        site.put(KEY_URL, base + page.path());
        final MediaFile logo = this.layout.logo(model);
        if (logo != null) {
            final String path = this.media.mediaUrl(SiteRenderer.PUBLIC, logo, this.media.srcWidth(logo));
            site.put("logo", base + path);
        }
        final Map<String, String> address = SiteViews.addressValues(model.addresses().main());
        if (address != null) {
            this.addContact(site, address, model.country());
        }
        if (!days.isEmpty()) {
            final ArrayNode hours = site.putArray("openingHoursSpecification");
            for (final Map<String, String> day : days) {
                this.addHours(hours, day.get(SiteLayout.DAY), day.get(SiteLayout.FROM), day.get(SiteLayout.TO));
                this.addHours(hours, day.get(SiteLayout.DAY), day.get(SiteLayout.FROM2), day.get(SiteLayout.TO2));
            }
        }
        return site;
    }

    /** Street, postal code, town and country as one PostalAddress (if any of them is there), phone with country code, mail. */
    private void addContact(final ObjectNode site, final Map<String, String> address, final SiteModel.SiteCountry country) {
        final String street = address.get(ContactField.STREET.key());
        final String postalCode = address.get(ContactField.POSTAL_CODE.key());
        final String city = address.get(ContactField.CITY.key());
        if (!street.isEmpty() || !postalCode.isEmpty() || !city.isEmpty()) {
            final ObjectNode postal = site.putObject("address");
            postal.put(KEY_TYPE, "PostalAddress");
            putIfThere(postal, "streetAddress", street);
            putIfThere(postal, "postalCode", postalCode);
            putIfThere(postal, "addressLocality", city);
            postal.put("addressCountry", country.code());
        }
        final String phone = address.get(ContactField.PHONE.key());
        if (!phone.isEmpty()) {
            final String href = SiteTemplateExtensions.telHref(phone, country);
            site.put("telephone", href.substring(TEL.length()));
        }
        putIfThere(site, "email", address.get(ContactField.EMAIL.key()));
    }

    /** One opening time of a day; a second time of the day only if both its ends are there. A day schema.org does not have (stored by hand) is left out. */
    private void addHours(final ArrayNode hours, final String day, final String opens, final String closes) {
        final Optional<DayOfWeek> known = WeekDays.of(day);
        if (known.isEmpty() || opens.isEmpty() || closes.isEmpty()) {
            return;
        }
        final ObjectNode entry = hours.addObject();
        entry.put(KEY_TYPE, "OpeningHoursSpecification");
        entry.put("dayOfWeek", CONTEXT + "/" + known.get().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        entry.put("opens", opens);
        entry.put("closes", closes);
    }

    private ObjectNode post(final SiteModel model, final PageView page, final String base, final Map<String, String> shareImage) {
        final ObjectNode post = this.objectMapper.createObjectNode();
        post.put(KEY_CONTEXT, CONTEXT);
        post.put(KEY_TYPE, "BlogPosting");
        post.put("headline", page.title());
        post.put(KEY_URL, base + page.path());
        post.put("inLanguage", page.htmlLang());
        if (page.postDate() != null) {
            post.put("datePublished", page.postDate().toString());
        }
        putIfThere(post, "description", page.description() == null ? "" : page.description());
        if (shareImage != null) {
            post.put(KEY_IMAGE, shareImage.get(TemplateData.SRC));
        }
        final ObjectNode publisher = post.putObject("publisher");
        publisher.put(KEY_TYPE, TYPE_ORGANIZATION);
        publisher.put(KEY_NAME, model.siteName());
        return post;
    }

    private static void putIfThere(final ObjectNode node, final String key, final String value) {
        if (!value.isEmpty()) {
            node.put(key, value);
        }
    }
}
