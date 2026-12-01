package ru.delivery.order;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import ru.delivery.shared.Auth;

@RestController
@RequestMapping("/api")
public class PublicController {
    private final OrderRepository orders;
    private final ReviewRepository reviews;
    private final RoutingService routing;
    private final TrafficService traffic;
    public PublicController(OrderRepository orders,ReviewRepository reviews,RoutingService routing,TrafficService traffic){
        this.orders=orders;this.reviews=reviews;this.routing=routing;this.traffic=traffic;
    }
    record ReviewRequest(@Min(1) @Max(5) int rating,@Size(max=500) String comment){}
    @GetMapping("/public/overview")
    public Map<String,Object> overview(){
        List<DeliveryReview> all=reviews.findAll();
        List<Map<String,Object>> latest=all.stream().sorted(Comparator.comparing((DeliveryReview r)->r.createdAt).reversed())
            .limit(6).map(r->Map.<String,Object>of("rating",r.rating,"comment",Objects.toString(r.comment,""),"author",r.author,"createdAt",r.createdAt)).toList();
        return Map.of("delivered",orders.findAll().stream().filter(o->o.status==DeliveryOrder.Status.DELIVERED).count(),
            "reviewCount",all.size(),"rating",all.stream().mapToInt(r->r.rating).average().orElse(0),"reviews",latest,
            "trafficConfigured",traffic.configured());
    }
    @GetMapping("/public/city-route")
    public Road cityRoute(){return routing.route(new Road.Point(55.7611,37.6130),new Road.Point(55.7770,37.5882));}
    @GetMapping("/deliveries/{id}/review")
    public Map<String,Object> review(@PathVariable Long id,HttpServletRequest request){
        var user=Auth.require(request);var order=orders.findById(id).orElseThrow();Auth.owner(user,order.userId);
        return reviews.findByOrderId(id).map(r->Map.<String,Object>of("rating",r.rating,"comment",Objects.toString(r.comment,"")))
            .orElse(Map.of("rating",0,"comment",""));
    }
    @PostMapping("/deliveries/{id}/review")
    public synchronized DeliveryReview review(@PathVariable Long id,@Valid @RequestBody ReviewRequest body,HttpServletRequest request){
        var user=Auth.require(request);var order=orders.findById(id).orElseThrow();
        if(!Objects.equals(user.id(),order.userId))Auth.forbidden();
        if(order.status!=DeliveryOrder.Status.DELIVERED)throw new IllegalStateException("Оценить можно только доставленное отправление");
        DeliveryReview review=reviews.findByOrderId(id).orElseGet(DeliveryReview::new);
        review.orderId=id;review.userId=user.id();review.rating=body.rating();review.comment=Objects.toString(body.comment(),"").trim();
        review.author="Клиент";return reviews.save(review);
    }
}
