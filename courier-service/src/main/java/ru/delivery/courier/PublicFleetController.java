package ru.delivery.courier;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/public")
public class PublicFleetController {
    private final CourierRepository couriers;
    public PublicFleetController(CourierRepository couriers){this.couriers=couriers;}
    @GetMapping("/fleet") public List<Map<String,Object>> fleet(){
        return couriers.findAll().stream().filter(c->!c.disabled).map(c->Map.<String,Object>of(
            "id",c.id,"transport",c.transport,"model",Objects.toString(c.vehicleModel,"Курьер"),
            "capacityKg",c.capacityKg,"volumeM3",c.volumeM3,"available",c.available&&c.activeTripId==null)).toList();
    }
}
