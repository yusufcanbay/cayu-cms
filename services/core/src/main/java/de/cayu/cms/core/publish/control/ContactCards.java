package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.common.QrCodes;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;

/**
 * The contact cards of contact boxes with the option "show QR code": for each address one of them shows, a vCard ({@code /vcard/<id>.vcf}) and its
 * QR code ({@code /vcard/<id>.svg}) — written with the website, static like everything else. Without such a box there are none. In the editor the
 * box gets both as data addresses, as nothing is written there.
 */
@ApplicationScoped
public class ContactCards {

    private static final String VCF = ".vcf";
    private static final String SVG = ".svg";
    private static final String SVG_DATA = "data:image/svg+xml;base64,";
    private static final String VCARD_DATA = "data:text/vcard;charset=utf-8;base64,";
    /** The start of a phone link (SiteTemplateExtensions.telHref) — the card takes the number after it. */
    private static final String TEL = "tel:";

    @Inject
    SiteConfig siteConfig;

    /** The files of every address a contact box with a QR code shows, by their path below the website ({@code vcard/<id>.vcf}). */
    Map<String, byte[]> files(final SiteModel model) {
        final Set<String> shown = new LinkedHashSet<>();
        for (final SiteModel.PageView page : model.pages()) {
            for (final JsonNode block : page.blocks()) {
                if (ContactField.BLOCK.equals(block.path(BlockJson.TYPE).asString()) && block.path(BlockJson.OPTIONS).path(ContactField.SHOW_QR).asBoolean(false)) {
                    final String named = block.path(BlockJson.DATA).path(ContactField.ADDRESS).asString(null);
                    final JsonNode address = model.addresses().shown(named);
                    if (address != null) {
                        shown.add(address.path(AddressBook.ID).asString(""));
                    }
                }
            }
        }
        final Map<String, byte[]> files = new LinkedHashMap<>();
        for (final String id : shown) {
            if (!TextRules.isUuid(id)) {
                Log.warnf("address id %s is no id, its contact card left out", id);
                continue;
            }
            final String card = this.card(model.addresses().find(id), model);
            files.put(SitePaths.CONTACT_CARDS + "/" + id + VCF, card.getBytes(StandardCharsets.UTF_8));
            files.put(SitePaths.CONTACT_CARDS + "/" + id + SVG, QrCodes.svg(card).getBytes(StandardCharsets.UTF_8));
        }
        return files;
    }

    /** What the template of a contact box needs for its QR code and link: on the website the files, else data addresses. */
    Map<String, String> templateValues(final JsonNode address, final SiteModel model, final Mode mode) {
        final Map<String, String> values = new LinkedHashMap<>();
        values.put(TemplateData.CARD_NAME, cardName(address, model));
        final String id = address.path(AddressBook.ID).asString("");
        if (SiteRenderer.PUBLIC.equals(mode) && TextRules.isUuid(id)) {
            values.put(TemplateData.QR_SRC, "/" + SitePaths.CONTACT_CARDS + "/" + id + SVG);
            values.put(TemplateData.VCARD_HREF, "/" + SitePaths.CONTACT_CARDS + "/" + id + VCF);
            return values;
        }
        final String card = this.card(address, model);
        final Base64.Encoder base64 = Base64.getEncoder();
        values.put(TemplateData.QR_SRC, SVG_DATA + base64.encodeToString(QrCodes.svg(card).getBytes(StandardCharsets.UTF_8)));
        values.put(TemplateData.VCARD_HREF, VCARD_DATA + base64.encodeToString(card.getBytes(StandardCharsets.UTF_8)));
        return values;
    }

    /** The vCard of an address: its fields, the phone as dialled from abroad, the address of the website. */
    String card(final JsonNode address, final SiteModel model) {
        final String phone = address.path(ContactField.PHONE.key()).asString("").strip();
        String dialled = "";
        if (!phone.isEmpty()) {
            dialled = SiteTemplateExtensions.telHref(phone, model.country()).substring(TEL.length());
        }
        final VCard.Values values = new VCard.Values(cardName(address, model), text(address, ContactField.STREET), text(address, ContactField.POSTAL_CODE),
                text(address, ContactField.CITY), dialled, text(address, ContactField.EMAIL), SiteViews.baseUrl(this.siteConfig));
        return VCard.of(values);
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
