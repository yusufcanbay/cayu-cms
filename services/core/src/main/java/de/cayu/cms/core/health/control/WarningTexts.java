package de.cayu.cms.core.health.control;

import de.cayu.cms.core.publish.control.MailMessages;

/** The names of the parts and the problems in the mail of a warning, in the language of the website. */
final class WarningTexts {

    private WarningTexts() {
    }

    static String part(final MailMessages texts, final HealthPart part) {
        return switch (part) {
            case DATABASE -> texts.warningPartDatabase();
            case WEBSITE -> texts.warningPartWebsite();
            case MEDIA -> texts.warningPartMedia();
            case BUILD -> texts.warningPartBuild();
            case DISK -> texts.warningPartDisk();
            case BACKUP -> texts.warningPartBackup();
            case OUTSIDE -> texts.warningPartOutside();
            case CERTIFICATE -> texts.warningPartCertificate();
        };
    }

    static String problem(final MailMessages texts, final HealthProblem problem) {
        return switch (problem) {
            case UNREACHABLE -> texts.warningProblemUnreachable();
            case NOT_WRITABLE -> texts.warningProblemNotWritable();
            case UNREADABLE -> texts.warningProblemUnreadable();
            case ALMOST_FULL -> texts.warningProblemAlmostFull();
            case BUILD_FAILED -> texts.warningProblemBuildFailed();
            case DISK_LOW -> texts.warningProblemDiskLow();
            case NO_BACKUP -> texts.warningProblemNoBackup();
            case BACKUP_OLD -> texts.warningProblemBackupOld();
            case NOT_REACHABLE -> texts.warningProblemNotReachable();
            case CERTIFICATE_INVALID -> texts.warningProblemCertificateInvalid();
            case CERTIFICATE_EXPIRING -> texts.warningProblemCertificateExpiring();
        };
    }
}
