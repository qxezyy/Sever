package ru.delivery.courier;
import jakarta.persistence.*;
import java.time.*;
@Entity public class DriverApplication {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public Long userId;public String fullName,phone,city,vehicleModel,plate;
 @Enumerated(EnumType.STRING) public Courier.Transport transport;
 public LocalDate birthDate;public String status="PENDING";
 @jakarta.persistence.Column(length=500) public String reviewComment;
 public Instant createdAt=Instant.now();public Long courierId;
}
