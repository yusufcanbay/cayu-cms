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

    /** Alt text of a map picture, e.g. "Karte: Lage von Hauptstraße 1, 12345 Musterstadt". */
    @Message
    String mapAlt(String address);

    @Message
    String planRoute();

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
    String mailYes();

    @Message
    String mailNo();

    @Message
    String mailSubject(String form);

    @Message
    String mailFooter(String site);

    @Message
    String mailWebhookFailed(String url);

    @Message
    String mailTestSubject(String site);

    @Message
    String mailTestText(String site);

    /** Mail of a warning (ServerWarnings): something new is wrong on the server. */
    @Message
    String warningSubject(String site);

    /** Something is fine again, something else still wrong. */
    @Message
    String warningBetterSubject(String site);

    /** Once a day, while something is still wrong. */
    @Message
    String warningReminderSubject(String site);

    /** All fine again. */
    @Message
    String warningClearSubject(String site);

    @Message
    String warningIntro(String site);

    @Message
    String warningClearText(String site);

    /** Headings of the lists in the mail. */
    @Message
    String warningNew();

    @Message
    String warningStill();

    @Message
    String warningSolved();

    /** Where to see more (the settings of the admin) and where the address of these mails is set. */
    @Message
    String warningFooter(String admin);

    /** The parts of the server, as the mail names them (HealthPart). */
    @Message
    String warningPartDatabase();

    @Message
    String warningPartWebsite();

    @Message
    String warningPartMedia();

    @Message
    String warningPartBuild();

    @Message
    String warningPartDisk();

    @Message
    String warningPartBackup();

    @Message
    String warningPartOutside();

    @Message
    String warningPartCertificate();

    /** What is wrong and what to do (HealthProblem). */
    @Message
    String warningProblemUnreachable();

    @Message
    String warningProblemNotWritable();

    @Message
    String warningProblemUnreadable();

    @Message
    String warningProblemAlmostFull();

    @Message
    String warningProblemBuildFailed();

    @Message
    String warningProblemDiskLow();

    @Message
    String warningProblemNoBackup();

    @Message
    String warningProblemBackupOld();

    @Message
    String warningProblemNotReachable();

    @Message
    String warningProblemCertificateInvalid();

    @Message
    String warningProblemCertificateExpiring();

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

    /** Mail to the warning address when the admins change (AdminChangeMail). */
    @Message
    String adminChangeSubject(String site);

    @Message
    String adminChangeBecameAdmin(String name, String site);

    @Message
    String adminChangeNoLongerAdmin(String name, String site);

    @Message
    String adminChangeRemoved(String name, String site);

    @Message
    String adminChangeNewDevice(String name, String site);

    @Message
    String adminChangeOwner(String name, String site);

    @Message
    String adminChangeBy(String by);

    /** No one signed in: a command on the server or the admin token of a script. */
    @Message
    String adminChangeByServer();

    @Message
    String adminChangeFooter(String admin);

    /** Mails of the review (ReviewMail, ticket #8). */
    @Message
    String reviewSubmittedSubject(String page);

    @Message
    String reviewSubmittedText(String page, String site);

    @Message
    String reviewRejectedSubject(String page);

    @Message
    String reviewRejectedText(String page, String reason);

    @Message
    String reviewPublishedSubject(String page);

    @Message
    String reviewPublishedText(String page, String site);

    @Message
    String reviewFooter(String link);

    // ---- registration for dates (ticket #31) ----

    @Message
    String eventRegister();

    @Message
    String registrationHeading();

    @Message
    String registrationName();

    @Message
    String registrationEmail();

    @Message
    String registrationEmailHint();

    @Message
    String registrationPersons();

    @Message
    String registrationDays();

    @Message
    String registrationDaysHint();

    @Message
    String registrationDayFull();

    @Message
    String registrationPlacesFree(int places);

    @Message
    String registrationFull();

    @Message
    String registrationConsent(int days);

    @Message
    String registrationSubmit();

    @Message
    String registrationClosed();

    @Message
    String registrationSentTitle();

    @Message
    String registrationSentText();

    @Message
    String registrationFailedTitle();

    @Message
    String registrationFailedText();

    @Message
    String registrationFullTitle();

    @Message
    String registrationFullText();

    @Message
    String registrationClosedTitle();

    @Message
    String registrationClosedText();

    @Message
    String registrationConfirmTitle();

    @Message
    String registrationConfirmText();

    @Message
    String registrationConfirmButton();

    @Message
    String registrationCancelTitle();

    @Message
    String registrationCancelText();

    @Message
    String registrationCancelButton();

    @Message
    String registrationConfirmedTitle();

    @Message
    String registrationConfirmedText();

    @Message
    String registrationCancelledTitle();

    @Message
    String registrationCancelledText();

    @Message
    String registrationInvalidTitle();

    @Message
    String registrationInvalidText();

    @Message
    String registrationMailConfirmSubject(String event);

    @Message
    String registrationMailConfirmText(String event, String when, String link);

    @Message
    String registrationMailConfirmedSubject(String event);

    @Message
    String registrationMailConfirmedText(String name, String event, String when, String persons, String link);

    @Message
    String registrationMailFooter(String site);

    @Message
    String registrationNotifySubject(String event);

    @Message
    String registrationNotifyText(String event, String when, String persons, String link);
}
