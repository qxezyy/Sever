package ru.delivery.order;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/passports")
public class PassportController {
    private final OrderRepository orders;private final DeliveryController delivery;
    public PassportController(OrderRepository orders,DeliveryController delivery){this.orders=orders;this.delivery=delivery;}
    @GetMapping("/{token}") public Map<String,Object> passport(@PathVariable String token){DeliveryOrder order=orders.findByPassportToken(token).orElseThrow(()->new NoSuchElementException("Паспорт не найден"));return delivery.passportData(order,false);}
}
