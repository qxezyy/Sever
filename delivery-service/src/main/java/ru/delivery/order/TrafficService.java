package ru.delivery.order;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Reassesses the remaining road, without changing the vehicle's coordinates. */
@Service
public class TrafficService {
    public record Section(List<Road.Point> points, double delaySeconds, String category) {}
    public record Assessment(String status, double seconds, double delaySeconds,
                             long updatedAt, List<Section> sections) {}
    private final String key;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public TrafficService(ObjectMapper mapper,
            @Value("${delivery.traffic.tomtom-key:${TOMTOM_API_KEY:}}") String key) {
        this.mapper = mapper;
        this.key = key.trim();
    }

    public boolean configured() { return !key.isBlank(); }

    public Assessment assess(Road road, double elapsed, String transport) {
        if (!List.of("CAR", "TRUCK").contains(transport)) return unavailable("NOT_APPLICABLE");
        if (!configured()) return unavailable("NOT_CONFIGURED");
        List<Road.Point> points = road.remainingPoints(elapsed);
        if (points.size() < 2 || Road.distance(points.get(0), points.get(points.size() - 1)) < 20) {
            return unavailable("NOT_APPLICABLE");
        }
        try {
            Road.Point from = points.get(0), to = points.get(points.size() - 1);
            String locations = String.format(Locale.ROOT, "%.6f,%.6f:%.6f,%.6f",
                    from.latitude(), from.longitude(), to.latitude(), to.longitude());
            String url = "https://api.tomtom.com/routing/1/calculateRoute/" + locations
                    + "/json?traffic=true&departAt=now&computeTravelTimeFor=all&sectionType=traffic"
                    + "&reconstructionMode=track&routeType=fastest&travelMode="
                    + (transport.equals("TRUCK") ? "truck" : "car")
                    + "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of("supportingPoints", points))))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return unavailable("UNAVAILABLE");
            return parse(mapper.readTree(response.body()), points, System.currentTimeMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return unavailable("UNAVAILABLE");
        } catch (Exception unavailable) {
            // Never log a request URI containing the API key.
            return unavailable("UNAVAILABLE");
        }
    }

    static Assessment parse(JsonNode body, List<Road.Point> expected, long now) {
        JsonNode route = body.path("routes").path(0);
        double seconds = route.path("summary").path("travelTimeInSeconds").asDouble(-1);
        if (!Double.isFinite(seconds) || seconds <= 0) return unavailable("UNAVAILABLE");
        List<Road.Point> actual = new ArrayList<>();
        for (JsonNode leg : route.path("legs")) {
            for (JsonNode point : leg.path("points")) {
                double lat = point.path("latitude").asDouble(Double.NaN);
                double lng = point.path("longitude").asDouble(Double.NaN);
                if (!Double.isFinite(lat) || !Double.isFinite(lng)) return unavailable("UNAVAILABLE");
                actual.add(new Road.Point(lat, lng));
            }
        }
        if (actual.size() < 2) return unavailable("UNAVAILABLE");
        // Another route's travel time must not be applied to the displayed road.
        int outside = 0;
        for (Road.Point point : actual) {
            double nearest = Double.MAX_VALUE;
            for (int i = 1; i < expected.size(); i++) {
                nearest = Math.min(nearest, Road.segmentDistance(expected.get(i - 1), expected.get(i), point));
            }
            if (nearest > 80) outside++;
        }
        if (outside > actual.size() * .15) return unavailable("ROUTE_CHANGED");
        List<Section> sections = new ArrayList<>();
        for (JsonNode section : route.path("sections")) {
            if (!section.path("sectionType").asText().equals("TRAFFIC")) continue;
            int start = Math.max(0, section.path("startPointIndex").asInt());
            int end = Math.min(actual.size() - 1, section.path("endPointIndex").asInt());
            if (section.path("simpleCategory").asText().equals("ROAD_CLOSURE")) {
                return new Assessment("ROAD_CLOSURE", 0, 0, now,
                        List.of(new Section(new ArrayList<>(actual.subList(Math.min(start,end), end + 1)), 0, "ROAD_CLOSURE")));
            }
            if (end > start) sections.add(new Section(new ArrayList<>(actual.subList(start, end + 1)),
                    Math.max(0, section.path("delayInSeconds").asDouble()), section.path("simpleCategory").asText("JAM")));
        }
        return new Assessment("LIVE", seconds,
                Math.max(0, route.path("summary").path("trafficDelayInSeconds").asDouble()), now, sections);
    }

    static Assessment unavailable(String status) { return new Assessment(status, 0, 0, 0, List.of()); }
}
