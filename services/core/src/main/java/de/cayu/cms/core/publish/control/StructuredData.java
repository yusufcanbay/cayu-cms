package de.cayu.cms.core.publish.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.PageView;

/**
 * What a search engine can read without guessing (schema.org as JSON-LD, ticket #9), made from what the website has: on the home page the
 * website itself — name, address, phone, mail, logo and opening hours — and on a post the post. Nothing typed twice, no field of its own.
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

    /**
     * The JSON-LD of a page, ready for {@code <script type="application/ld+json">} — null for a page that has nothing to say beyond its
     * text. A browser does not run it, so it is no script for the Content-Security-Policy.
     *
     * @param base       the address of the website
     * @param shareImage the picture of the page ({@link SharePreview#image}), or null
     */
    String of(final SiteModel model, final PageView page, final String base, final Map<String, String> shareImage) {
        final ObjectNode data;
        if (page.type() == PageType.POST) {
            data = this.post(model, page, base, shareImage);
        } else if (page.path().equals(model.homeHrefs().get(page.view()))) {
            data = this.website(model, page, base);
        } else {
            return null;
        }
        final String json = this.objectMapper.writeValueAsString(data);
        // inside <script> a text could otherwise end it early ("</script>"); \u003c is the same character for a JSON reader
        return json.replace("<", "\\u003c");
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

    /** One opening time of a day ({@code mon} … {@code sun}); a second time of the day only if both its ends are there. */
    private void addHours(final ArrayNode hours, final String day, final String opens, final String closes) {
        if (opens.isEmpty() || closes.isEmpty()) {
            return;
        }
        final ObjectNode entry = hours.addObject();
        entry.put(KEY_TYPE, "OpeningHoursSpecification");
        entry.put("dayOfWeek", CONTEXT + "/" + dayName(day));
        entry.put("opens", opens);
        entry.put("closes", closes);
    }

    /** The day of the block as schema.org names it — the choices of opening-hours.json. */
    private static String dayName(final String day) {
        return switch (day) {
            case "mon" -> "Monday";
            case "tue" -> "Tuesday";
            case "wed" -> "Wednesday";
            case "thu" -> "Thursday";
            case "fri" -> "Friday";
            case "sat" -> "Saturday";
            case "sun" -> "Sunday";
            default -> throw new IllegalArgumentException("unknown day " + day);
        };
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
