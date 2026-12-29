package de.cayu.cms.core.publish.control;

import io.quarkus.qute.i18n.Message;
import io.quarkus.qute.i18n.MessageBundle;

/**
 * Fixed texts of the generated website. All languages, including the default, live in
 * {@code messages/site_<language>.properties} — no texts in code. A new language = a new file.
 */
@MessageBundle(value = "site", locale = "de")
public interface SiteMessages {

    @Message
    String skipToContent();

    @Message
    String mainMenu();

    /** Button that closes the menu panel. */
    @Message
    String closeMenu();

    /** Button that opens the sub entries of a menu entry in the menu panel. */
    @Message
    String subPagesOf(String label);

    /** Name of the tabs with the sub pages of a main menu entry. */
    @Message
    String submenuOf(String label);

    /** First tab of a section: the main entry's own page. */
    @Message
    String overview();

    /** Name of the way to the current page through the menu ("Sie sind hier"). */
    @Message
    String breadcrumb();

    /** The first step of that way: the home page. */
    @Message
    String home();

    @Message
    String footerMenu();

    /** The name of the list of social media links in the footer (ticket #28). */
    @Message
    String socialMedia();

    @Message
    String languageMenu();

    @Message
    String easyLanguage();

    /** Link in the header to the page in German Sign Language. */
    @Message
    String signLanguage();

    @Message
    String normalLanguage();

    /** Behind a link in easy language that leads to a page in everyday language. */
    @Message
    String everydayLanguageNote();

    /** Events block whose dates are all past. */
    @Message
    String noEvents();

    /** In the editor only: an event that is past and no longer shown on the website. */
    @Message
    String eventPast();

    /** In the editor only: an event of the calendar that is not released yet and not shown on the website. */
    @Message
    String eventDraft();

    /** Pinboard block without a note. */
    @Message
    String noPinboardNotes();

    /** How long a note of the pinboard shows, before its date. */
    @Message
    String pinboardUntil();

    /** The link of a note. */
    @Message
    String pinboardMore();

    /** URL segment of the easy-language variant, e.g. "leichte-sprache". */
    @Message
    String easyLanguagePath();

    @Message
    String notFoundTitle();

    @Message
    String notFoundText();

    @Message
    String backHome();

    @Message
    String menu();

    /** Read out after a main menu entry that has sub pages (the eye sees a thin line below its label). */
    @Message
    String hasSubPages();

    /** Pause control of a hero whose background images change (WCAG 2.2.2). */
    @Message
    String slideshowPause();

    @Message
    String phone();

    @Message
    String email();

    @Message
    String mon();

    @Message
    String tue();

    @Message
    String wed();

    @Message
    String thu();

    @Message
    String fri();

    @Message
    String sat();

    @Message
    String sun();

    // short names of the days, for the opening hours in the QR code of a contact card (as short as a phone shows them)
    @Message
    String monShort();

    @Message
    String tueShort();

    @Message
    String wedShort();

    @Message
    String thuShort();

    @Message
    String friShort();

    @Message
    String satShort();

    @Message
    String sunShort();

    /** Alt text of a map picture, e.g. "Karte: Lage von Hauptstraße 1, 12345 Musterstadt". */
    @Message
    String mapAlt(String address);

    /** First word of the file name of a map picture: "karte-hauptstrasse-1". */
    @Message
    String mapFile();

    @Message
    String planRoute();

    /** Alt text of the QR code of a contact box, e.g. "QR-Code: Kontakt von Praxis Dr. Muster speichern". */
    @Message
    String contactQrAlt(String name);

    /** Above the two buttons of a contact box: what they are for, e.g. "Kontakt in Ihr Adressbuch übernehmen:". */
    @Message
    String cardIntro();

    /** The link next to it to the contact card — for whoever reads the website on the phone and cannot scan its own screen. */
    @Message
    String saveContact();

    /** The button that opens the QR code of an address large in a window. */
    @Message
    String showQr();

    @Message
    String closeQr();

    /** Under the QR code: how to take it onto the phone. */
    @Message
    String scanQr();

    /** The bank account of a donation block: what each line is. */
    @Message
    String donationHolder();

    @Message
    String donationIban();

    @Message
    String donationPurpose();

    @Message
    String donationAmount();

    /** Alt text of its QR code, e.g. "QR-Code: Überweisung an Förderverein Muster". */
    @Message
    String donationQrAlt(String holder);

    /** Under the code: what to do with it. */
    @Message
    String donationScan();

    /** The button that copies the IBAN, and what is said after it. */
    @Message
    String copyIban();

    @Message
    String ibanCopied();

    @Message
    String ibanNotCopied();

    /** Said after a link that opens a new tab (only for screen readers), e.g. "(öffnet in neuem Tab)". */
    String opensNewTab();

    /** Attribution required by OpenStreetMap (after "©"). */
    @Message
    String osmContributors();

    /** Name of the subtitle track of a video (shown in the player's subtitle menu). */
    @Message
    String captions();

    /** Shown by browsers that cannot play the video. */
    @Message
    String videoFallback();

    /** Opens the written version of a video. */
    @Message
    String transcript();

    /** Title of the blog index and of its link. */
    @Message
    String posts();

    @Message
    String allPosts();

    /** Editor only: a "latest posts" block while nothing is published yet. */
    @Message
    String noPosts();

    /** Screen-reader text of the stars in a quote, e.g. "4 von 5 Sternen". */
    @Message
    String ratingOf(int rating);

    /** Name of a gallery link whose image has no alt text. */
    @Message
    String openImage();

    /** Name of the window with the large image, when the image has no alt text. */
    @Message
    String largeImage();

    /** Button that closes the window with the large image. */
    @Message
    String closeImage();

    /** Gallery shown as two rows: opens the remaining images, e.g. "Alle 20 Bilder zeigen". */
    @Message
    String showAllImages(int count);

    /** Gallery shown as two rows, the remaining images open: closes them again. */
    @Message
    String showFewerImages();

    @Message
    String showAllEvents(int count);

    @Message
    String showFewerEvents();

    /** The page of past dates of an events block, the link to it and its title. */
    @Message
    String eventsArchive();

    @Message
    String eventsArchiveNone();

    /** The month view of an events block (ticket #32): the link to it, the links between the months and their group, a row head ("Week 51"). */
    @Message
    String eventsMonth();

    @Message
    String monthPrevious();

    @Message
    String monthNext();

    @Message
    String monthNavigation();

    @Message
    String monthWeek(int number);

    /** The calendar file of an events block to subscribe to: the link, and the words before its address to copy into a calendar app. */
    @Message
    String eventsSubscribe();

    @Message
    String eventsSubscribeHint();

    /** Alt text of the QR code to subscribe to the dates of an events block. */
    String eventsQrAlt();

    /** Below that QR code: how to use it. */
    String eventsScanQr();

    /** On the page of past dates: back to the page with the coming ones. */
    @Message
    String eventsUpcoming();

    /** Name of the scrollable row of a gallery (a focusable region, scrolled with the arrow keys). */
    @Message
    String imagesToScroll();

    /** Button of the scrollable gallery row, where the browser draws one. */
    @Message
    String previousImages();

    @Message
    String nextImages();

    @Message
    String formSubmit();

    @Message
    String formRequired();

    String formRequiredBefore();

    String formRequiredAfter();

    @Message
    String formConsent();

    @Message
    String formConsentLink();

    @Message
    String formSentTitle();

    @Message
    String formSentText();

    @Message
    String formFailedTitle();

    @Message
    String formFailedText();

    @Message
    String search();

    @Message
    String searchLabel();

    @Message
    String searchButton();

    /** For the search script: %count% and %query% are filled in in the browser. */
    @Message
    String searchResults();

    @Message
    String searchOne();

    @Message
    String searchNone();

    /** For the search script: the index could not be loaded (no network). */
    @Message
    String searchFailed();

    @Message
    String searchAll();

    @Message
    String formNext();

    @Message
    String formBack();

    /** For the form script: %step% and %count% are filled in in the browser. */
    @Message
    String formProgress();

    /** Example basics of a website template that is passed on (instead of those of the website it was made of). */
    @Message
    String exampleName();

    @Message
    String exampleStreet();

    @Message
    String examplePostalCode();

    @Message
    String exampleCity();

    @Message
    String examplePhone();

    @Message
    String exampleEmail();

    /** Headings of the footer with columns. */
    @Message
    String footerContact();

    @Message
    String footerHours();

    /** WordPress import: title of a page or post that had none. */
    @Message
    String importUntitled();

    /** WordPress import: address of a post that had neither address nor title (then -2, -3 …). */
    @Message
    String importPostSlug();

    /** WordPress import: the same for a page. */
    @Message
    String importPageSlug();

    /** The link to sign up for a date (events block). */
    @Message
    String eventRegister();
}
