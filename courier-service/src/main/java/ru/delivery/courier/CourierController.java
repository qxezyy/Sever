package ru.delivery.courier;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import ru.delivery.shared.Auth;
@RestController @RequestMapping("/api/couriers")
public class CourierController {
    private final CourierRepository couriers;
    public CourierController(CourierRepository couriers){this.couriers=couriers;}
    record Create(@NotBlank String name,@NotBlank String phone,@NotBlank String city,@NotNull Courier.Transport transport) {}
    record Location(@DecimalMin("-90") @DecimalMax("90") double latitude,@DecimalMin("-180") @DecimalMax("180") double longitude) {}
    record Reserve(@NotNull Long tripId) {}
    @GetMapping public List<Courier> all(HttpServletRequest r){Auth.staff(r);return couriers.findAll();}
    @GetMapping("/me") public Courier me(HttpServletRequest r){return couriers.findByUserId(Auth.staff(r).id()).orElseThrow(()->new NoSuchElementException("Профиль курьера ещё не одобрен"));}
    @GetMapping("/available/{transport}") public List<Courier> available(@PathVariable Courier.Transport transport,HttpServletRequest r){Auth.staff(r);return couriers.findByAvailableTrueAndTransport(transport);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Courier create(@Valid @RequestBody Create b,HttpServletRequest r){Auth.admin(r);if(couriers.findByPhone(b.phone()).isPresent())throw new IllegalArgumentException("Телефон уже занят");Courier c=new Courier();c.name=b.name();c.phone=b.phone();c.city=b.city();c.transport=b.transport();c.latitude=55.7558;c.longitude=37.6176;capacity(c);return couriers.save(c);}
    @PatchMapping("/{id}/location") public Courier location(@PathVariable Long id,@Valid @RequestBody Location b,HttpServletRequest r){Courier c=get(id);Auth.owner(Auth.require(r),c.userId);if(c.activeTripId!=null)throw new IllegalStateException("Во время демо-рейса координаты обновляет сервер");c.latitude=b.latitude();c.longitude=b.longitude();return couriers.save(c);}
    @PatchMapping("/{id}/availability") public Courier availability(@PathVariable Long id,@RequestParam boolean value,HttpServletRequest r){Courier c=get(id);Auth.owner(Auth.staff(r),c.userId);if(c.activeTripId!=null)throw new IllegalStateException("Сначала завершите рейс");c.available=value;c.disabled=!value;return couriers.save(c);}
    @GetMapping("/internal/all") public List<Courier> internalAll(HttpServletRequest r){Auth.internal(r);return couriers.findAll();}
    @GetMapping("/internal/{id}") public Courier internalGet(@PathVariable Long id,HttpServletRequest r){Auth.internal(r);return get(id);}
    @PostMapping("/internal/{id}/reserve") public synchronized Courier reserve(@PathVariable Long id,@RequestBody Reserve b,HttpServletRequest r){Auth.internal(r);Courier c=get(id);if(c.activeTripId!=null&&c.activeTripId.equals(b.tripId()))return c;if(!c.available||c.disabled||c.activeTripId!=null)throw new IllegalStateException("Курьер уже занят или не на смене");c.activeTripId=b.tripId();c.available=false;return couriers.save(c);}
    @PatchMapping("/internal/{id}/position") public Courier internalPosition(@PathVariable Long id,@Valid @RequestBody Location b,HttpServletRequest r){Auth.internal(r);Courier c=get(id);c.latitude=b.latitude();c.longitude=b.longitude();return couriers.save(c);}
    @PostMapping("/internal/{id}/release") public synchronized Courier release(@PathVariable Long id,@RequestBody Reserve b,HttpServletRequest r){Auth.internal(r);Courier c=get(id);if(Objects.equals(c.activeTripId,b.tripId())){c.activeTripId=null;c.available=!c.disabled;couriers.save(c);}return c;}
    @PatchMapping("/internal/{id}/disabled") public Courier disabled(@PathVariable Long id,@RequestParam boolean value,HttpServletRequest r){Auth.internal(r);Courier c=get(id);c.disabled=value;c.available=!value&&c.activeTripId==null;return couriers.save(c);}
    public static void capacity(Courier c){switch(c.transport){case WALKING_COURIER->{c.capacityKg=5;c.volumeM3=.04;c.maxDimensionCm=60;}case BICYCLE->{c.capacityKg=15;c.volumeM3=.1;c.maxDimensionCm=80;}case CAR->{c.capacityKg=100;c.volumeM3=1;c.maxDimensionCm=180;}case TRUCK->{c.capacityKg=1500;c.volumeM3=12;c.maxDimensionCm=400;}}}
    private Courier get(Long id){return couriers.findById(id).orElseThrow(()->new NoSuchElementException("Курьер не найден"));}
    record ProfileInput(@jakarta.validation.constraints.Size(max=500) String bio, String avatarDataUrl) {}

    @GetMapping("/me/profile")
    public Map<String,Object> myProfile(HttpServletRequest r){
        Auth.Identity user = Auth.staff(r);
        Courier c = couriers.findByUserId(user.id()).orElseThrow(() -> new NoSuchElementException("Профиль курьера не найден"));
        return profileView(c);
    }

    @PatchMapping("/me/profile")
    public Map<String,Object> updateMyProfile(@Valid @RequestBody ProfileInput b,HttpServletRequest r){
        Auth.Identity user = Auth.require(r);
        if (!user.courier()) Auth.forbidden();
        Courier c = couriers.findByUserId(user.id()).orElseThrow(() -> new NoSuchElementException("Профиль курьера не найден"));
        if (b.bio() != null) c.bio = b.bio().trim().isEmpty() ? null : b.bio().trim();
        if (b.avatarDataUrl() != null) {
            String v = b.avatarDataUrl().trim();
            if (v.isEmpty()) c.avatarDataUrl = null;
            else {
                if (!v.startsWith("data:image/jpeg;base64,") && !v.startsWith("data:image/png;base64,"))
                    throw new IllegalArgumentException("Поддерживаются JPEG или PNG");
                if (v.length() > 400_000) throw new IllegalArgumentException("Файл больше 300 КБ");
                c.avatarDataUrl = v;
            }
        }
        return profileView(couriers.save(c));
    }

    private Map<String,Object> profileView(Courier c) {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("id", c.id);
        result.put("name", c.name);
        result.put("lastName", c.lastName);
        result.put("phone", c.phone);
        result.put("city", c.city);
        result.put("transport", c.transport);
        result.put("vehicleModel", c.vehicleModel);
        result.put("vehiclePlate", c.vehiclePlate);
        result.put("capacityKg", c.capacityKg);
        result.put("volumeM3", c.volumeM3);
        result.put("available", c.available);
        result.put("disabled", c.disabled);
        result.put("joinedAt", c.joinedAt);
        result.put("bio", c.bio);
        result.put("avatarDataUrl", c.avatarDataUrl);
        return result;
    }
}
