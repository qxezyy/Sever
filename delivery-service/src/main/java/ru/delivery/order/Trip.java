package ru.delivery.order;
import jakarta.persistence.*;
@Entity public class Trip {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    public Long courierId;public String status;
    @Lob public String stateJson;
}
