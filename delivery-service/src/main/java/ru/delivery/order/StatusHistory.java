package ru.delivery.order;
import jakarta.persistence.*; import java.time.Instant;
@Entity public class StatusHistory { @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id; public Long orderId; public String status; public Instant changedAt=Instant.now(); public String comment; }
