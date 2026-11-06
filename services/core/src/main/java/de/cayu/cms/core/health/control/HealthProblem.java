package de.cayu.cms.core.health.control;

/** Why a check is down — the admin explains each in its language (contracts/lists.json healthProblems). */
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
    BUILD_FAILED("buildFailed");

    private final String key;

    HealthProblem(final String key) {
        this.key = key;
    }

    /** Its name in the data of a check. */
    public String key() {
        return this.key;
    }
}
