package ru.delivery.order;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import ru.delivery.shared.Auth;
@RestController @RequestMapping("/api/trips")
public class TripController {
    private final TripEngine engine;
    public TripController(TripEngine engine){this.engine=engine;}
    record Plan(@NotEmpty List<@Positive Long> orderIds,@NotNull @Positive Long courierId,double speed){}
    record Incident(@NotBlank String type){}
    record Rescue(@NotNull @Positive Long courierId){}
    @GetMapping public List<TripState> all(HttpServletRequest r){return engine.list(Auth.require(r));}
    @GetMapping("/{id}") public TripState one(@PathVariable Long id,HttpServletRequest r){return engine.view(id,Auth.require(r));}
    @PostMapping("/preview") public TripState preview(@Valid @RequestBody Plan b,HttpServletRequest r){return engine.preview(b.orderIds(),b.courierId(),b.speed(),Auth.staff(r));}
    @PostMapping public TripState create(@Valid @RequestBody Plan b,HttpServletRequest r){return engine.create(b.orderIds(),b.courierId(),b.speed(),Auth.staff(r));}
    @PostMapping("/{id}/start") public TripState start(@PathVariable Long id,HttpServletRequest r){return engine.start(id,Auth.staff(r));}
    @PatchMapping("/{id}/speed") public TripState speed(@PathVariable Long id,@RequestParam double value,HttpServletRequest r){return engine.speed(id,value,Auth.staff(r));}
    @PostMapping("/{id}/incident") public TripState incident(@PathVariable Long id,@Valid @RequestBody Incident b,HttpServletRequest r){return engine.incident(id,b.type(),Auth.admin(r));}
    @PostMapping("/{id}/resolve") public TripState resolve(@PathVariable Long id,HttpServletRequest r){return engine.resolve(id,Auth.admin(r));}
    @PostMapping("/{id}/rescue") public TripState rescue(@PathVariable Long id,@Valid @RequestBody Rescue b,HttpServletRequest r){return engine.rescue(id,b.courierId(),Auth.admin(r));}
}
