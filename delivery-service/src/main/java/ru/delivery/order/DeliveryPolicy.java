package ru.delivery.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Set;
import java.util.Map;

public final class DeliveryPolicy {
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of(
            "russia", "belarus", "kazakhstan", "armenia", "kyrgyzstan",
            "germany", "france", "italy", "spain", "poland", "netherlands",
            "belgium", "czechia", "serbia", "turkey"
    );
    private static final Map<String, double[]> COUNTRY_POINTS = Map.ofEntries(
            Map.entry("russia", new double[]{55.7512, 37.6184}), Map.entry("belarus", new double[]{53.9006, 27.5590}),
            Map.entry("kazakhstan", new double[]{51.1694, 71.4491}), Map.entry("armenia", new double[]{40.1792, 44.4991}),
            Map.entry("kyrgyzstan", new double[]{42.8746, 74.5698}), Map.entry("germany", new double[]{52.5200, 13.4050}),
            Map.entry("france", new double[]{48.8566, 2.3522}), Map.entry("italy", new double[]{41.9028, 12.4964}),
            Map.entry("spain", new double[]{40.4168, -3.7038}), Map.entry("poland", new double[]{52.2297, 21.0122}),
            Map.entry("netherlands", new double[]{52.3676, 4.9041}), Map.entry("belgium", new double[]{50.8503, 4.3517}),
            Map.entry("czechia", new double[]{50.0755, 14.4378}), Map.entry("serbia", new double[]{44.7866, 20.4489}),
            Map.entry("turkey", new double[]{41.0082, 28.9784})
    );

    private DeliveryPolicy() {
    }

    public static boolean canChangeStatus(String current, String next) {
        return switch (current) {
            case "CREATED" -> "ACCEPTED".equals(next) || "CANCELLED".equals(next);
            case "ACCEPTED" -> "IN_TRANSIT".equals(next) || "CANCELLED".equals(next);
            case "IN_TRANSIT" -> "DELIVERED".equals(next);
            default -> false;
        };
    }

    public static boolean isSupportedRoute(String fromCountry, String toCountry) {
        return isSupportedCountry(fromCountry) && isSupportedCountry(toCountry);
    }

    public static String selectTransport(double weightKg) {
        if (weightKg <= 5) {
            return "WALKING_COURIER";
        }
        if (weightKg <= 15) {
            return "BICYCLE";
        }
        if (weightKg <= 100) {
            return "CAR";
        }
        return "TRUCK";
    }

    public static BigDecimal calculatePrice(double weightKg, boolean urgent, boolean careful) {
        return calculatePrice(weightKg, urgent, careful, "russia", "russia");
    }

    public static BigDecimal calculatePrice(double weightKg, boolean urgent, boolean careful, String fromCountry, String toCountry) {
        double kilometers = estimatedKilometers(fromCountry, toCountry);
        // Weight alone must not make a short shipment more expensive than a
        // multi-country trip. The route is the primary part of the tariff.
        BigDecimal price = BigDecimal.valueOf(350 + weightKg * 35 + kilometers * 2.4);
        if (!normalise(fromCountry).equals(normalise(toCountry))) {
            price = price.add(BigDecimal.valueOf(1100));
        }
        if (urgent) {
            price = price.multiply(BigDecimal.valueOf(1.5));
        }
        if (careful) {
            price = price.add(BigDecimal.valueOf(200));
        }
        return price.setScale(2, RoundingMode.HALF_UP);
    }

    public static double estimatedKilometers(String fromCountry, String toCountry) {
        double[] a = COUNTRY_POINTS.getOrDefault(normalise(fromCountry), COUNTRY_POINTS.get("russia"));
        double[] b = COUNTRY_POINTS.getOrDefault(normalise(toCountry), COUNTRY_POINTS.get("russia"));
        double lat = Math.toRadians(b[0] - a[0]), lng = Math.toRadians(b[1] - a[1]);
        double q = Math.sin(lat / 2) * Math.sin(lat / 2) + Math.cos(Math.toRadians(a[0])) * Math.cos(Math.toRadians(b[0])) * Math.sin(lng / 2) * Math.sin(lng / 2);
        return Math.max(8, 6371 * 2 * Math.atan2(Math.sqrt(q), Math.sqrt(1 - q)) * 1.18);
    }
    private static String normalise(String country) { return country == null ? "russia" : country.trim().toLowerCase(Locale.ROOT); }

    public static BigDecimal applyPromo(BigDecimal price, String promoCode, double weightKg) {
        if (promoCode == null) return price;
        return switch (promoCode.trim().toUpperCase(Locale.ROOT)) {
            case "SEVER10" -> price.multiply(BigDecimal.valueOf(0.90)).setScale(2, RoundingMode.HALF_UP);
            case "FIRST300" -> price.subtract(BigDecimal.valueOf(300)).max(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
            case "CARGO15" -> weightKg >= 20 ? price.multiply(BigDecimal.valueOf(0.85)).setScale(2, RoundingMode.HALF_UP) : price;
            default -> price;
        };
    }
    private static boolean isSupportedCountry(String country) {
        if (country == null) {
            return false;
        }
        return SUPPORTED_COUNTRIES.contains(country.trim().toLowerCase(Locale.ROOT));
    }
}

