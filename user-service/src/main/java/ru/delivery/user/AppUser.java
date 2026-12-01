package ru.delivery.user;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="users") public class AppUser {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(unique=true,nullable=false) public String email; @JsonIgnore @Column(nullable=false) public String passwordHash; public String name;
 @Enumerated(EnumType.STRING) public Role role=Role.USER; public boolean active=true; public Instant createdAt=Instant.now();
 public enum Role { USER, COURIER, ADMIN }
}
