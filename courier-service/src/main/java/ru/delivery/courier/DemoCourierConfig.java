package ru.delivery.courier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
import org.springframework.web.client.RestClient;
import ru.delivery.shared.Auth;
@Configuration public class DemoCourierConfig {
    @Bean CommandLineRunner demoCouriers(CourierRepository couriers){return args->{
        String[] names={"Алексей","Михаил","Мария","Иван","Антон"};
        double[][] positions={{55.7552,37.6170},{55.7660,37.6050},{55.7520,37.6400},{55.7600,37.6200},{55.7490,37.6270}};
        for(int i=0;i<names.length;i++){
            String phone="+7999000000"+(i+1);if(couriers.findByPhone(phone).isPresent()){
                Courier existing=couriers.findByPhone(phone).orElseThrow();if(existing.userId==null){existing.userId=account(i);couriers.save(existing);}continue;
            }
            Courier c=new Courier();c.name=names[i];c.lastName=i==0?"Смирнов":"Северный";c.age=28+i;c.phone=phone;c.city="Москва";
            c.transport=i==2?Courier.Transport.BICYCLE:i==3?Courier.Transport.TRUCK:Courier.Transport.CAR;
            c.vehicleModel=c.transport==Courier.Transport.CAR?"Lada Largus":c.transport==Courier.Transport.TRUCK?"ГАЗель NEXT":"Городской велосипед";
            c.vehiclePlate=c.transport==Courier.Transport.BICYCLE?"—":"А "+(742+i)+" МС 77";c.latitude=positions[i][0];c.longitude=positions[i][1];CourierController.capacity(c);
            c.userId=account(i);
            couriers.save(c);
        }
    };}
    private Long account(int i){try{String email=i==0?"courier@delivery.local":"courier"+(i+1)+"@delivery.local";var result=RestClient.create(System.getenv().getOrDefault("USER_URL","http://localhost:8081")).get().uri("/api/users/internal/by-email?email="+email).header("X-Internal-Key",Auth.internalKey()).retrieve().body(java.util.Map.class);return result==null?null:((Number)result.get("id")).longValue();}catch(Exception ignored){return null;}}
}
