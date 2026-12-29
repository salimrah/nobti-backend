package ma.nobti.activity.domain;

import java.util.Locale;

/** The corner of a square of about 5 km. The app makes the same ones. */
public record Area(double latitude, double longitude) {

    public static Area of(double latitude, double longitude) {
        return new Area(corner(latitude), corner(longitude));
    }

    private static double corner(double degrees) {
        // Plus zero, so there is no "-0.00".
        return Math.round(degrees * 20) / 20.0 + 0.0;
    }

    public String code() {
        return String.format(Locale.ROOT, "%.2f,%.2f", latitude, longitude);
    }
}
