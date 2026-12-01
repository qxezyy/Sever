package ru.delivery.order;
import jakarta.persistence.*;
import java.time.Instant;
@Entity
public class DeliveryReview {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    @Column(unique=true,nullable=false) public Long orderId;
    public Long userId;
    public int rating;
    @Column(length=500) public String comment;
    public String author;
    public Instant createdAt=Instant.now();
}
