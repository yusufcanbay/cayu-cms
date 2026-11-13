package de.cayu.cms.core.health.control;

/** Why a check is down — the admin explains each in its language (contracts/lists.json healthProblems), and so does the mail of a warning. */
public enum HealthProblem {
    /** The database does not answer. */
    UNREACHABLE("unreachable"),
    /** The folder is missing or CaYu may not write to it. */
    NOT_WRITABLE("notWritable"),
    /** The free space of the folder could not be read. */
    UNREADABLE("unreadable"),
    /** Less than 100 MB free (FolderHealth.MIN_FREE_BYTES). */
    ALMOST_FULL("almostFull"),
    /** The website could not be built the last time — the one built before stays online. */
    BUILD_FAILED("buildFailed"),
    /** Less than 2 GB or 10 % of the disk free (ServerWatch). */
    DISK_LOW("diskLow"),
    /** No backup has been made yet. */
    NO_BACKUP("noBackup"),
    /** The last backup is older than a day and a bit — the nightly one did not work. */
    BACKUP_OLD("backupOld"),
    /** The website does not answer at its address. */
    NOT_REACHABLE("notReachable"),
    /** The certificate is not valid (expired, or for another name) — browsers warn the visitors. */
    CERTIFICATE_INVALID("certificateInvalid"),
    /** The certificate runs out within 14 days — renewing it did not work. */
    CERTIFICATE_EXPIRING("certificateExpiring");

    private final String key;

    HealthProblem(final String key) {
        this.key = key;
    }

    /** Its name in the data of a check. */
    public String key() {
        return this.key;
    }

    /** The problem with this name ("diskLow" → DISK_LOW). */
    public static HealthProblem of(final String key) {
        for (final HealthProblem problem : values()) {
            if (problem.key.equals(key)) {
                return problem;
            }
        }
        throw new IllegalArgumentException("unknown problem " + key);
    }
}
