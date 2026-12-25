package de.cayu.cms.core.publish.control;

import io.quarkus.qute.i18n.Message;
import io.quarkus.qute.i18n.MessageBundle;

/**
 * Texts of the mails to the people running the website: answers of forms, warnings of the server, changes of admins, the review of pages, the test mail.
 * In {@code messages/mail_<language>.properties}.
 */
@MessageBundle(value = "mail", locale = "de")
public interface MailMessages {

    @Message
    String mailYes();

    @Message
    String mailNo();

    /** Answer to a text field in a test sending to a webhook. */
    @Message
    String sampleAnswer();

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

    /** Mail of a new version with new features (UpdateNotice): a person starts it in the admin. */
    @Message
    String updateAvailableSubject(String site, String version);

    @Message
    String updateAvailableText(String site, String version, String running, String admin);

    /** Mail of an update that did not work (UpdateNotice): the version before runs on. */
    @Message
    String updateFailedSubject(String site, String version);

    @Message
    String updateFailedText(String site, String version, String running, String admin);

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
}
