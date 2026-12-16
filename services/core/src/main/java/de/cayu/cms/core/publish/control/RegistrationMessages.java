package de.cayu.cms.core.publish.control;

import io.quarkus.qute.i18n.Message;
import io.quarkus.qute.i18n.MessageBundle;

/**
 * Texts of the registration for dates (ticket #31): the page of a date with its form, the pages behind the links of the mails, the mails to the
 * visitor and to the website. In {@code messages/registration_<language>.properties}, in the templates as {@code {registration:…}}.
 */
@MessageBundle(value = "registration", locale = "de")
public interface RegistrationMessages {
    @Message
    String heading();

    @Message
    String name();

    @Message
    String email();

    @Message
    String emailHint();

    @Message
    String persons();

    @Message
    String days();

    @Message
    String daysHint();

    @Message
    String dayFull();

    @Message
    String placesFree(int places);

    @Message
    String full();

    @Message
    String consent(int days);

    @Message
    String submit();

    @Message
    String closed();

    @Message
    String sentTitle();

    @Message
    String sentText();

    @Message
    String failedTitle();

    @Message
    String failedText();

    @Message
    String fullTitle();

    @Message
    String fullText();

    @Message
    String closedTitle();

    @Message
    String closedText();

    @Message
    String confirmTitle();

    @Message
    String confirmText();

    @Message
    String confirmButton();

    @Message
    String cancelTitle();

    @Message
    String cancelText();

    @Message
    String cancelButton();

    @Message
    String confirmedTitle();

    @Message
    String confirmedText();

    @Message
    String cancelledTitle();

    @Message
    String cancelledText();

    @Message
    String invalidTitle();

    @Message
    String invalidText();

    @Message
    String mailConfirmSubject(String event);

    @Message
    String mailConfirmText(String event, String when, String link);

    @Message
    String mailConfirmedSubject(String event);

    @Message
    String mailConfirmedText(String name, String event, String when, String persons, String link);

    @Message
    String mailFooter(String site);

    @Message
    String notifySubject(String event);

    @Message
    String notifyText(String event, String when, String persons, String link);

    // the waiting list (ticket #42)

    @Message
    String waitlistOpen();

    @Message
    String dayWaitlist();

    @Message
    String waitingTitle();

    @Message
    String waitingText();

    @Message
    String mailWaitingSubject(String event);

    @Message
    String mailWaitingText(String name, String event, String when, String persons, String position, String link);

    @Message
    String mailMovedUpText(String name, String event, String when, String persons, String link);
}
