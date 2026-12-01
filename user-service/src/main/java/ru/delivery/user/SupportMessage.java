package ru.delivery.user;
import jakarta.persistence.*;
import java.time.Instant;
@Entity public class SupportMessage {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    public Long userId; public String author; public String role;
    @Column(length=2000) public String text;
    public Instant createdAt=Instant.now();
}
