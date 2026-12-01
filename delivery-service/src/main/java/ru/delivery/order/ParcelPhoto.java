package ru.delivery.order;
import jakarta.persistence.*;
import java.time.Instant;
@Entity public class ParcelPhoto {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public Long orderId,authorId;public String stage;public Instant createdAt=Instant.now();
 @Lob public String data;
}
