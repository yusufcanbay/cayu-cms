package de.cayu.cms.core.map.control;

/**
 * A place on earth (WGS 84, degrees).
 */
public record Coordinates(double lat, double lon) {

    /** From the equator to a pole, and from Greenwich half around the earth (degrees). */
    private static final double MAX_LAT = 90;
    private static final double MAX_LON = 180;

    /** Whether there is such a place — false for "not a number" too. */
    boolean onEarth() {
        return Math.abs(this.lat) <= MAX_LAT && Math.abs(this.lon) <= MAX_LON;
    }
}
