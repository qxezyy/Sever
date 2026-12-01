package ru.delivery.order;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
@Entity @Table(name="delivery_orders")
public class DeliveryOrder {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    public Long userId,courierId,tripId;
    public String fromCountry,toCountry;
    @Column(length=800) public String fromAddress;
    @Column(length=800) public String toAddress;
    public String cargoType,transport;
    public double fromLatitude,fromLongitude,toLatitude,toLongitude;
    public double weightKg,lengthCm,widthCm,heightCm;
    public boolean urgent,careful;
    @Enumerated(EnumType.STRING) public Status status=Status.CREATED;
    public BigDecimal price,basePrice; public int poolDiscount;
    public double distanceMeters,durationSeconds;
    public Instant createdAt=Instant.now();
    @Column(unique=true) public String passportToken=UUID.randomUUID().toString();
    @JsonIgnore public String confirmationCode=String.format("%06d",new java.security.SecureRandom().nextInt(1000000));
    @JsonIgnore public int codeAttempts;
    @JsonIgnore public long codeBlockedUntil;
    public enum Status { CREATED,ACCEPTED,IN_TRANSIT,DELIVERED,CANCELLED }
    public Road.Point pickup(){return new Road.Point(fromLatitude,fromLongitude);}
    public Road.Point dropoff(){return new Road.Point(toLatitude,toLongitude);}
    public double volume(){return lengthCm*widthCm*heightCm/1000000;}
}
