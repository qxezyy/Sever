package ru.delivery.order;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ru.delivery.shared.Auth;

@RestController @RequestMapping("/api/deliveries")
public class DeliveryController {
    private final OrderRepository orders;private final HistoryRepository history;private final PhotoRepository photos;private final RoutingService routing;private final TripEngine engine;private final FleetApi fleet;
    public DeliveryController(OrderRepository orders,HistoryRepository history,PhotoRepository photos,RoutingService routing,TripEngine engine,FleetApi fleet){this.orders=orders;this.history=history;this.photos=photos;this.routing=routing;this.engine=engine;this.fleet=fleet;}
    public record Input(Long userId,@NotBlank String fromCountry,@NotBlank @Size(max=800) String fromAddress,@NotBlank String toCountry,@NotBlank @Size(max=800) String toAddress,
        @NotNull @DecimalMin("35") @DecimalMax("72") Double fromLatitude,@NotNull @DecimalMin("-15") @DecimalMax("90") Double fromLongitude,
        @NotNull @DecimalMin("35") @DecimalMax("72") Double toLatitude,@NotNull @DecimalMin("-15") @DecimalMax("90") Double toLongitude,
        @NotBlank @Size(max=100) String cargoType,@Positive @Max(1500) double weightKg,@Positive @Max(400) double lengthCm,@Positive @Max(300) double widthCm,@Positive @Max(300) double heightCm,
        boolean urgent,boolean careful,String promoCode) {}
    private String transport(Input r){double v=r.lengthCm()*r.widthCm()*r.heightCm()/1000000;double max=Math.max(r.lengthCm(),Math.max(r.widthCm(),r.heightCm()));if(r.weightKg()<=5&&v<=.04&&max<=60)return "WALKING_COURIER";if(r.weightKg()<=15&&v<=.1&&max<=80)return "BICYCLE";if(r.weightKg()<=100&&v<=1&&max<=180)return "CAR";if(v>12||max>400)throw new IllegalArgumentException("Груз не помещается в доступный транспорт");return "TRUCK";}
    private Map<String,Object> calculate(Input r){
        if(!DeliveryPolicy.isSupportedRoute(r.fromCountry(),r.toCountry()))throw new IllegalArgumentException("Выберите поддерживаемые страны Европы и СНГ");
        Road.Point a=new Road.Point(r.fromLatitude(),r.fromLongitude()),b=new Road.Point(r.toLatitude(),r.toLongitude());if(Road.distance(a,b)<50)throw new IllegalArgumentException("Точки отправления и получения должны находиться хотя бы в 50 м друг от друга");
        Road road=routing.route(a,b).forTransport(transport(r));double total=350+r.weightKg()*35+road.distanceMeters/1000*2.4+(r.fromCountry().equalsIgnoreCase(r.toCountry())?0:1100);
        if(r.urgent())total*=1.5;if(r.careful())total+=200;
        String promo=Objects.toString(r.promoCode(),"").trim().toUpperCase(Locale.ROOT);if(!promo.isEmpty()&&!List.of("SEVER10","FIRST300","CARGO15").contains(promo))throw new IllegalArgumentException("Промокод не найден");
        if(promo.equals("CARGO15")&&r.weightKg()<20)throw new IllegalArgumentException("CARGO15 действует для грузов от 20 кг");
        BigDecimal price=DeliveryPolicy.applyPromo(BigDecimal.valueOf(total),promo,r.weightKg());return Map.of("price",price,"distanceMeters",road.distanceMeters,"durationSeconds",road.durationSeconds,"transport",transport(r),"road",road);
    }
    @PostMapping("/quote") public Map<String,Object> quote(@Valid @RequestBody Input r,HttpServletRequest request){Auth.require(request);return calculate(r);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    public synchronized DeliveryOrder create(@Valid @RequestBody Input r,HttpServletRequest request){
        Auth.Identity user=Auth.require(request);long userId=user.id();if(r.userId()!=null&&r.userId()!=userId&&!user.admin())Auth.forbidden();if(user.admin()&&r.userId()!=null)userId=r.userId();
        if(orders.countByUserIdAndStatusIn(userId,List.of(DeliveryOrder.Status.CREATED,DeliveryOrder.Status.ACCEPTED,DeliveryOrder.Status.IN_TRANSIT))>=3)throw new IllegalStateException("Допускается не более 3 активных отправлений. Завершите или отмените предыдущее.");
        Map<String,Object> quote=calculate(r);DeliveryOrder o=new DeliveryOrder();o.userId=userId;o.fromCountry=r.fromCountry().toLowerCase(Locale.ROOT);o.fromAddress=r.fromAddress().trim();o.toCountry=r.toCountry().toLowerCase(Locale.ROOT);o.toAddress=r.toAddress().trim();o.fromLatitude=r.fromLatitude();o.fromLongitude=r.fromLongitude();o.toLatitude=r.toLatitude();o.toLongitude=r.toLongitude();
        o.cargoType=r.cargoType();o.weightKg=r.weightKg();o.lengthCm=r.lengthCm();o.widthCm=r.widthCm();o.heightCm=r.heightCm();o.urgent=r.urgent();o.careful=r.careful();o.transport=(String)quote.get("transport");o.price=(BigDecimal)quote.get("price");o.basePrice=o.price;o.distanceMeters=(Double)quote.get("distanceMeters");o.durationSeconds=(Double)quote.get("durationSeconds");orders.save(o);engine.event(o,"Отправление оформлено. Адреса и дорожный маршрут сохранены.");return o;
    }
    @GetMapping public List<DeliveryOrder> all(HttpServletRequest r){Auth.staff(r);return orders.findAll();}
    @GetMapping("/user/{id}") public List<DeliveryOrder> byUser(@PathVariable Long id,HttpServletRequest r){Auth.owner(Auth.require(r),id);return orders.findByUserId(id);}
    @GetMapping("/courier/{id}") public List<DeliveryOrder> byCourier(@PathVariable Long id,HttpServletRequest r){Auth.Identity user=Auth.staff(r);Auth.owner(user,fleet.get(id).userId);return orders.findByCourierId(id);}
    @GetMapping("/{id}") public DeliveryOrder one(@PathVariable Long id,HttpServletRequest r){DeliveryOrder o=get(id);access(o,Auth.require(r));return o;}
    @GetMapping("/{id}/history") public List<StatusHistory> history(@PathVariable Long id,HttpServletRequest r){access(get(id),Auth.require(r));return history.findByOrderIdOrderByChangedAt(id);}
    @PatchMapping("/{id}/cancel") public DeliveryOrder cancel(@PathVariable Long id,HttpServletRequest r){return engine.cancel(id,Auth.require(r));}
    @PatchMapping("/{id}/status") public void manualStatus(@PathVariable Long id,HttpServletRequest r){access(get(id),Auth.staff(r));throw new IllegalStateException("Статусы меняются рейсом: после забора груза и подтверждения получателем");}
    @PatchMapping("/{id}/assign/{courierId}") public TripState assign(@PathVariable Long id,@PathVariable Long courierId,HttpServletRequest r){return engine.create(List.of(id),courierId,60,Auth.staff(r));}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional public void delete(@PathVariable Long id,HttpServletRequest r){Auth.admin(r);DeliveryOrder o=get(id);if(o.tripId!=null||o.status==DeliveryOrder.Status.IN_TRANSIT||o.status==DeliveryOrder.Status.ACCEPTED)throw new IllegalStateException("Заказ связан с рейсом. Сохраните его историю вместо удаления.");photos.deleteByOrderId(id);history.deleteByOrderId(id);orders.delete(o);}
    record Confirmation(@NotBlank @Pattern(regexp="[0-9]{6}") String code) {}
    @PostMapping("/{id}/confirm") public DeliveryOrder confirm(@PathVariable Long id,@Valid @RequestBody Confirmation b,HttpServletRequest r){if(!engine.confirm(id,b.code(),Auth.staff(r)))throw new IllegalArgumentException("Неверный код. После 5 ошибок повторить можно через минуту.");return get(id);}
    @GetMapping("/{id}/passport") public Map<String,Object> passport(@PathVariable Long id,HttpServletRequest r){Auth.Identity user=Auth.require(r);DeliveryOrder o=get(id);access(o,user);return passportData(o,user.admin()||Objects.equals(user.id(),o.userId));}
    public Map<String,Object> passportData(DeliveryOrder o,boolean showCode){Map<String,Object> data=new LinkedHashMap<>();data.put("order",o);data.put("history",history.findByOrderIdOrderByChangedAt(o.id));data.put("photos",photos.findByOrderIdOrderById(o.id));if(showCode)data.put("confirmationCode",o.confirmationCode);return data;}
    record Photo(@NotBlank String data,@NotBlank @Size(max=50) String stage) {}
    @PostMapping("/{id}/photos") @ResponseStatus(HttpStatus.CREATED) public ParcelPhoto photo(@PathVariable Long id,@Valid @RequestBody Photo b,HttpServletRequest r) throws Exception {
        Auth.Identity user=Auth.require(r);DeliveryOrder o=get(id);access(o,user);if(!user.admin()&&!Objects.equals(o.userId,user.id())&&(o.courierId==null||!Objects.equals(fleet.get(o.courierId).userId,user.id())))Auth.forbidden();if(!List.of("Приёмка","Доставка","Упаковка").contains(b.stage()))throw new IllegalArgumentException("Некорректный этап фотографии");
        if(!b.data().startsWith("data:image/jpeg;base64,")&&!b.data().startsWith("data:image/png;base64,"))throw new IllegalArgumentException("Используйте фотографию JPEG или PNG");
        if(b.data().length()>2800000)throw new IllegalArgumentException("Максимальный размер фотографии — 2 МБ");
        byte[] bytes=Base64.getDecoder().decode(b.data().substring(b.data().indexOf(',')+1));if(bytes.length>2000000)throw new IllegalArgumentException("Максимальный размер фотографии — 2 МБ");
        try(var stream=javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))){var readers=javax.imageio.ImageIO.getImageReaders(stream);if(!readers.hasNext())throw new IllegalArgumentException("Повреждённое изображение");var reader=readers.next();try{reader.setInput(stream);if(reader.getWidth(0)>8000||reader.getHeight(0)>8000)throw new IllegalArgumentException("Слишком большое разрешение изображения");}finally{reader.dispose();}}
        if(photos.findByOrderIdOrderById(id).size()>=10)throw new IllegalArgumentException("В паспорте уже 10 фотографий");ParcelPhoto item=new ParcelPhoto();item.orderId=id;item.authorId=user.id();item.stage=b.stage();item.data=b.data();photos.save(item);engine.event(o,"Добавлено фото: "+b.stage());return item;
    }
    private DeliveryOrder get(Long id){return orders.findById(id).orElseThrow(()->new NoSuchElementException("Заказ не найден"));}
    private void access(DeliveryOrder o,Auth.Identity user){if(user.admin()||Objects.equals(user.id(),o.userId))return;if(user.courier()&&o.courierId!=null&&Objects.equals(fleet.get(o.courierId).userId,user.id()))return;if(user.courier()&&engine.carried(o.id,user))return;Auth.forbidden();}
}
