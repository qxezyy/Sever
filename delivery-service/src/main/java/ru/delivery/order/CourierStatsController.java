package ru.delivery.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ru.delivery.shared.Auth;

@RestController @RequestMapping("/api/couriers/me")
public class CourierStatsController {
    private final OrderRepository orders;
    private final TripRepository trips;
    private final ReviewRepository reviews;
    private final FleetApi fleet;
    private final ObjectMapper mapper;

    public CourierStatsController(OrderRepository orders,TripRepository trips,
                                  ReviewRepository reviews,FleetApi fleet,ObjectMapper mapper){
        this.orders=orders;this.trips=trips;this.reviews=reviews;this.fleet=fleet;this.mapper=mapper;
    }

    private FleetApi.Driver ownCourier(Auth.Identity user){
        if (!user.courier()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Только для курьеров");
        return fleet.all().stream()
                .filter(d -> Objects.equals(d.userId, user.id()))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Профиль курьера не найден"));
    }

    @GetMapping("/stats")
    public Map<String,Object> stats(HttpServletRequest request){
        FleetApi.Driver driver = ownCourier(Auth.require(request));
        List<DeliveryOrder> delivered = orders.findAll().stream()
                .filter(o -> Objects.equals(o.courierId, driver.id) && o.status == DeliveryOrder.Status.DELIVERED)
                .toList();
        long completedTrips = 0;
        double totalKm = 0;
        for (Trip row : trips.findAll()) {
            try {
                TripState s = mapper.readValue(row.stateJson, TripState.class);
                if (Objects.equals(s.courierId, driver.id) && "COMPLETED".equals(s.status)) {
                    completedTrips++;
                    totalKm += s.sharedMeters;
                }
            } catch (Exception ignored) {}
        }
        List<Long> deliveredIds = delivered.stream().map(o -> o.id).toList();
        List<DeliveryReview> own = reviews.findAll().stream()
                .filter(r -> deliveredIds.contains(r.orderId)).toList();
        double avgRating = own.stream().mapToInt(r -> r.rating).average().orElse(0);
        return Map.of(
                "courierId", driver.id,
                "completedTrips", completedTrips,
                "deliveredOrders", delivered.size(),
                "totalKm", Math.round(totalKm / 100.0) / 10.0,
                "avgRating", Math.round(avgRating * 10.0) / 10.0,
                "reviewCount", own.size()
        );
    }

    @GetMapping("/reviews")
    public List<Map<String,Object>> reviews(HttpServletRequest request){
        FleetApi.Driver driver = ownCourier(Auth.require(request));
        List<Long> ids = orders.findAll().stream()
                .filter(o -> Objects.equals(o.courierId, driver.id) && o.status == DeliveryOrder.Status.DELIVERED)
                .map(o -> o.id).toList();
        return reviews.findAll().stream()
                .filter(r -> ids.contains(r.orderId))
                .sorted((a,b) -> b.createdAt.compareTo(a.createdAt))
                .limit(5)
                .map(r -> Map.<String,Object>of(
                        "rating", r.rating,
                        "comment", Objects.toString(r.comment, ""),
                        "createdAt", r.createdAt
                ))
                .toList();
    }
}