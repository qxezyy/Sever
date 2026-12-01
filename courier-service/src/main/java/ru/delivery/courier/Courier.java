package ru.delivery.courier;
import jakarta.persistence.*;
@Entity public class Courier {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    @Column(unique=true) public Long userId;
    public String name,phone,city,lastName,vehicleModel,vehiclePlate;
    public Integer age; @Enumerated(EnumType.STRING) public Transport transport;
    public boolean available=true; public boolean disabled=false;
    public Long activeTripId; public double latitude,longitude;
    public double capacityKg=100; public double volumeM3=1; public double maxDimensionCm=180;
    @jakarta.persistence.Column(columnDefinition = "text") public String avatarDataUrl;
    @jakarta.persistence.Column(length=500) public String bio;
    public java.time.Instant joinedAt = java.time.Instant.now();
    public enum Transport { WALKING_COURIER,BICYCLE,CAR,TRUCK }
}
