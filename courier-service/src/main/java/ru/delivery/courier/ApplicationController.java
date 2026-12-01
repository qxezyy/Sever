package ru.delivery.courier;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import ru.delivery.shared.Auth;
@RestController @RequestMapping("/api/applications")
public class ApplicationController {
 private final ApplicationRepository applications;private final CourierRepository couriers;
 public ApplicationController(ApplicationRepository applications,CourierRepository couriers){this.applications=applications;this.couriers=couriers;}
 record Input(@NotBlank @Size(min=3,max=100) String fullName,@NotBlank @Pattern(regexp="[+0-9 ()-]{7,25}") String phone,@NotNull @Past LocalDate birthDate,@NotBlank @Size(max=100) String city,@NotNull Courier.Transport transport,@Size(max=100) String vehicleModel,@Size(max=30) String plate,boolean safetyConfirmed){}
 record Review(boolean approved,@Size(max=500) String comment){}
 @GetMapping public List<DriverApplication> all(HttpServletRequest r){Auth.admin(r);return applications.findAll();}
 @GetMapping("/mine") public List<DriverApplication> mine(HttpServletRequest r){return applications.findByUserId(Auth.require(r).id());}
 @PostMapping @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
 public synchronized DriverApplication submit(@Valid @RequestBody Input b,HttpServletRequest r){
  Auth.Identity user=Auth.require(r);if(user.admin()||user.courier()||couriers.findByUserId(user.id()).isPresent())throw new IllegalStateException("У аккаунта уже есть доступ сотрудника");
  if(Period.between(b.birthDate(),LocalDate.now()).getYears()<18)throw new IllegalArgumentException("Подать заявку можно с 18 лет");if(!b.safetyConfirmed())throw new IllegalArgumentException("Подтвердите правила безопасной перевозки");
  if(applications.findByUserId(user.id()).stream().anyMatch(a->!a.status.equals("REJECTED")))throw new IllegalStateException("Ваша заявка уже находится на рассмотрении или одобрена");
  if((b.transport()==Courier.Transport.CAR||b.transport()==Courier.Transport.TRUCK)&&(b.vehicleModel()==null||b.vehicleModel().isBlank()||b.plate()==null||b.plate().isBlank()))throw new IllegalArgumentException("Укажите модель автомобиля и госномер");
  DriverApplication a=new DriverApplication();a.userId=user.id();a.fullName=b.fullName();a.phone=b.phone();a.city=b.city();a.birthDate=b.birthDate();a.transport=b.transport();a.vehicleModel=b.vehicleModel();a.plate=b.plate();return applications.save(a);
 }
 @PostMapping("/{id}/review")
 public synchronized DriverApplication review(@PathVariable Long id,@Valid @RequestBody Review b,HttpServletRequest r){
  Auth.admin(r);DriverApplication a=applications.findById(id).orElseThrow(()->new NoSuchElementException("Заявка не найдена"));if(!a.status.equals("PENDING"))throw new IllegalStateException("Заявка уже рассмотрена");
  if(b.approved()){
   if(couriers.findByPhone(a.phone).isPresent())throw new IllegalArgumentException("Курьер с таким телефоном уже существует");
   RestClient.create(System.getenv().getOrDefault("USER_URL","http://localhost:8081")).patch().uri("/api/users/internal/"+a.userId+"/courier").header("X-Internal-Key",Auth.internalKey()).retrieve().toBodilessEntity();
   Courier c=new Courier();c.userId=a.userId;c.name=a.fullName;c.phone=a.phone;c.city=a.city;c.age=Period.between(a.birthDate,LocalDate.now()).getYears();c.transport=a.transport;c.vehicleModel=Objects.toString(a.vehicleModel,"");c.vehiclePlate=Objects.toString(a.plate,"");c.latitude=55.7552;c.longitude=37.6170;CourierController.capacity(c);couriers.save(c);a.courierId=c.id;a.status="APPROVED";
  }else a.status="REJECTED";
  a.reviewComment=Objects.toString(b.comment(),"");return applications.save(a);
 }
}
