package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.QrCodes;
import de.cayu.cms.core.common.SecretTokens;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;

/**
 * The contact cards of contact boxes with the option "show QR code": the address the box shows as a vCard ({@code /vcard/<name>.vcf}) and its QR code
 * ({@code /vcard/<name>.svg}) — written with the website, static like everything else. With the opening hours of the page (its first block
 * opening-hours), else those of the footer, in the language of the page. The name is taken from the card itself: two pages that show the same address
 * with other hours get two cards, the same card is written once. Every publishing writes the whole website anew, so a card nobody shows any more is
 * gone. Without such a box there are none. In the editor the box gets both as data addresses, as nothing is written there.
 */
@ApplicationScoped
public class ContactCards {

    private static final String VCF = ".vcf";
    private static final String SVG = ".svg";
    private static final String SVG_DATA = "data:image/svg+xml;base64,";
    private static final String VCARD_DATA = "data:text/vcard;charset=utf-8;base64,";
    /** The start of a phone link (SiteTemplateExtensions.telHref) — the card takes the number after it. */
    private static final String TEL = "tel:";
    /** Hex digits of the SHA-256 of a card in its file name: 64 bits — no two of the few cards of a website share them. */
    private static final int NAME_DIGITS = 16;

    // the days of the block opening-hours (choices in components/opening-hours.json)
    private static final String MON = "mon";
    private static final String TUE = "tue";
    private static final String WED = "wed";
    private static final String THU = "thu";
    private static final String FRI = "fri";
    private static final String SAT = "sat";
    private static final String SUN = "sun";
    /** The order of the week; an unknown day comes first (index -1). */
    private static final List<String> WEEK = List.of(MON, TUE, WED, THU, FRI, SAT, SUN);
    /** Between the days (or groups of days) of the opening hours. */
    private static final String PART_SEPARATOR = "; ";

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteLayout layout;

    /** The files of every card a contact box with a QR code shows, by their path below the website ({@code vcard/<name>.vcf}). */
    Map<String, byte[]> files(final SiteModel model) {
        final Map<String, byte[]> files = new LinkedHashMap<>();
        for (final PageView page : model.pages()) {
            for (final JsonNode block : page.blocks()) {
                final JsonNode address = shownBy(block, model);
                if (address != null) {
                    final VCard.Values values = this.values(address, model, page);
                    final String card = VCard.of(values);
                    final String name = fileName(card);
                    files.put(SitePaths.CONTACT_CARDS + "/" + name + VCF, card.getBytes(StandardCharsets.UTF_8));
                    files.put(SitePaths.CONTACT_CARDS + "/" + name + SVG, QrCodes.svg(VCard.forQr(values)).getBytes(StandardCharsets.UTF_8));
                }
            }
        }
        return files;
    }

    /**
     * Into the resolved address of a contact box with a QR code ({@code data.address}): its name for the alt text, and the QR code and card — on the
     * website their files, else data addresses. Any other block stays as it is.
     */
    void addTo(final ObjectNode data, final JsonNode block, final SiteModel model, final PageView page, final Mode mode) {
        final JsonNode address = shownBy(block, model);
        if (address == null || !data.path(ContactField.ADDRESS).isObject()) {
            return;
        }
        final ObjectNode resolved = (ObjectNode) data.get(ContactField.ADDRESS);
        final VCard.Values values = this.values(address, model, page);
        final String card = VCard.of(values);
        resolved.put(TemplateData.CARD_NAME, values.name());
        if (SiteRenderer.PUBLIC.equals(mode)) {
            final String name = fileName(card);
            resolved.put(TemplateData.QR_SRC, "/" + SitePaths.CONTACT_CARDS + "/" + name + SVG);
            resolved.put(TemplateData.VCARD_HREF, "/" + SitePaths.CONTACT_CARDS + "/" + name + VCF);
            return;
        }
        final Base64.Encoder base64 = Base64.getEncoder();
        final String qr = QrCodes.svg(VCard.forQr(values));
        resolved.put(TemplateData.QR_SRC, SVG_DATA + base64.encodeToString(qr.getBytes(StandardCharsets.UTF_8)));
        resolved.put(TemplateData.VCARD_HREF, VCARD_DATA + base64.encodeToString(card.getBytes(StandardCharsets.UTF_8)));
    }

    /** The address a contact box with a QR code shows; null for any other block (or while the website has no address). */
    private static JsonNode shownBy(final JsonNode block, final SiteModel model) {
        if (!ContactField.BLOCK.equals(block.path(BlockJson.TYPE).asString()) || !block.path(BlockJson.OPTIONS).path(ContactField.SHOW_QR).asBoolean(false)) {
            return null;
        }
        final String named = block.path(BlockJson.DATA).path(ContactField.ADDRESS).asString(null);
        return model.addresses().shown(named);
    }

    /** The card of an address on this page: its fields, the phone as dialled from abroad, the address of the website, the opening hours. */
    VCard.Values values(final JsonNode address, final SiteModel model, final PageView page) {
        final String phone = text(address, ContactField.PHONE);
        String dialled = "";
        if (!phone.isEmpty()) {
            dialled = SiteTemplateExtensions.telHref(phone, model.country()).substring(TEL.length());
        }
        final List<Map<String, String>> days = this.hoursOf(model, page);
        final String locale = model.country().locale(page.htmlLang()).toLanguageTag();
        final String hours = hoursNote(days, page.view(), locale);
        final String shortHours = shortHoursNote(days, page.view(), locale);
        return new VCard.Values(cardName(address, model), text(address, ContactField.STREET), text(address, ContactField.POSTAL_CODE),
                text(address, ContactField.CITY), dialled, text(address, ContactField.EMAIL), SiteViews.baseUrl(this.siteConfig), hours, shortHours);
    }

    /** The days of the first block opening-hours of the page — without one those the footer shows, else none. */
    private List<Map<String, String>> hoursOf(final SiteModel model, final PageView page) {
        for (final JsonNode block : page.blocks()) {
            if (Components.OPENING_HOURS.equals(block.path(BlockJson.TYPE).asString())) {
                return SiteLayout.daysOf(block.path(BlockJson.DATA));
            }
        }
        if (SiteLayout.showsHours(model)) {
            return this.layout.footerHours(model, page.view());
        }
        return List.of();
    }

    /**
     * The opening hours as one line, as the block opening-hours shows them — its day names and times in the language and country of the page, one day
     * after the other: "Öffnungszeiten: Montag 08:00–12:00, 15:00–18:00; Dienstag 08:00–12:00". Empty for none.
     */
    static String hoursNote(final List<Map<String, String>> days, final String view, final String locale) {
        if (days.isEmpty()) {
            return "";
        }
        final SiteMessages texts = SiteTexts.messages(Languages.base(view));
        final List<String> parts = new ArrayList<>();
        for (final Map<String, String> day : days) {
            parts.add(dayName(texts, day.get(SiteLayout.DAY)) + " " + times(day, locale));
        }
        return texts.footerHours() + ": " + String.join(PART_SEPARATOR, parts);
    }

    /**
     * The opening hours shorter, for the QR code: short day names, days with the same times together, in the order of the week, each group where its
     * first day is: "Öffnungszeiten: Mo, Di, Do 08:00–12:00, 15:00–18:00; Mi, Fr 08:00–12:00". Empty for none.
     */
    static String shortHoursNote(final List<Map<String, String>> days, final String view, final String locale) {
        if (days.isEmpty()) {
            return "";
        }
        final SiteMessages texts = SiteTexts.messages(Languages.base(view));
        final List<Map<String, String>> inWeek = new ArrayList<>(days);
        inWeek.sort(Comparator.comparingInt(day -> WEEK.indexOf(day.get(SiteLayout.DAY))));
        // times → the short names of their days, in the order of the first day
        final Map<String, List<String>> groups = new LinkedHashMap<>();
        for (final Map<String, String> day : inWeek) {
            groups.computeIfAbsent(times(day, locale), _ -> new ArrayList<>()).add(shortDayName(texts, day.get(SiteLayout.DAY)));
        }
        final List<String> parts = new ArrayList<>();
        groups.forEach((times, names) -> parts.add(String.join(", ", names) + " " + times));
        return texts.footerHours() + ": " + String.join(PART_SEPARATOR, parts);
    }

    /** The times of a day: "08:00–12:00", after a break ", 15:00–18:00". */
    private static String times(final Map<String, String> day, final String locale) {
        final StringBuilder times = new StringBuilder(SiteTemplateExtensions.clock(day.get(SiteLayout.FROM), locale)).append('–')
                .append(SiteTemplateExtensions.clock(day.get(SiteLayout.TO), locale));
        final String from2 = day.getOrDefault(SiteLayout.FROM2, "");
        final String to2 = day.getOrDefault(SiteLayout.TO2, "");
        if (!from2.isEmpty() && !to2.isEmpty()) {
            times.append(", ").append(SiteTemplateExtensions.clock(from2, locale)).append('–').append(SiteTemplateExtensions.clock(to2, locale));
        }
        return times.toString();
    }

    /** The short name of a day ({@code mon} → "Mo"); an unknown one as it is. */
    private static String shortDayName(final SiteMessages texts, final String day) {
        return switch (day) {
            case MON -> texts.monShort();
            case TUE -> texts.tueShort();
            case WED -> texts.wedShort();
            case THU -> texts.thuShort();
            case FRI -> texts.friShort();
            case SAT -> texts.satShort();
            case SUN -> texts.sunShort();
            // the component allows no other day (choices in opening-hours.json); stored by hand, it is shown as it is
            default -> day;
        };
    }

    /** The name of a day as the block opening-hours writes it ({@code mon} → "Montag"); an unknown one as it is. */
    private static String dayName(final SiteMessages texts, final String day) {
        return switch (day) {
            case MON -> texts.mon();
            case TUE -> texts.tue();
            case WED -> texts.wed();
            case THU -> texts.thu();
            case FRI -> texts.fri();
            case SAT -> texts.sat();
            case SUN -> texts.sun();
            // the component allows no other day (choices in opening-hours.json); stored by hand, it is shown as it is
            default -> day;
        };
    }

    /** The name of the files of a card: the start of its SHA-256 — another card, another name. */
    static String fileName(final String card) {
        return SecretTokens.hash(card).substring(0, NAME_DIGITS);
    }

    /** The name of the address — else of the website: a card needs one. */
    static String cardName(final JsonNode address, final SiteModel model) {
        final String name = text(address, ContactField.NAME);
        if (name.isEmpty()) {
            return model.siteName();
        }
        return name;
    }

    private static String text(final JsonNode address, final ContactField field) {
        return address.path(field.key()).asString("").strip();
    }
}
