package ru.delivery.order;
import java.math.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
@Configuration public class DemoOrderConfig {
    @Bean CommandLineRunner demoOrders(OrderRepository orders,HistoryRepository history,RoutingService routing){return args->{
        if(orders.count()!=0)return;
        for(int i=0;i<2;i++){
            var a=GeoController.addresses().get(i);var b=GeoController.addresses().get(i+2);
            DeliveryOrder o=new DeliveryOrder();o.userId=1L;o.fromCountry="russia";o.toCountry="russia";o.fromAddress=a.get("display_name").toString();o.toAddress=b.get("display_name").toString();o.fromLatitude=(Double)a.get("latitude");o.fromLongitude=(Double)a.get("longitude");o.toLatitude=(Double)b.get("latitude");o.toLongitude=(Double)b.get("longitude");
            o.cargoType=i==0?"Бытовая техника":"Книги";o.weightKg=i==0?25:22;o.lengthCm=45;o.widthCm=35;o.heightCm=30;o.transport="CAR";Road road=routing.route(o.pickup(),o.dropoff());o.distanceMeters=road.distanceMeters;o.durationSeconds=road.durationSeconds;o.price=BigDecimal.valueOf(350+o.weightKg*35+road.distanceMeters/1000*2.4).setScale(2,RoundingMode.HALF_UP);o.basePrice=o.price;orders.save(o);
            StatusHistory h=new StatusHistory();h.orderId=o.id;h.status=o.status.name();h.comment="Демонстрационный груз: можно объединить со вторым заказом";history.save(h);
        }
    };}
}
