package ru.delivery.courier;
import java.util.*;import org.springframework.data.jpa.repository.JpaRepository;
public interface CourierRepository extends JpaRepository<Courier,Long> {
 Optional<Courier> findByPhone(String phone); Optional<Courier> findByUserId(Long userId);
 List<Courier> findByAvailableTrueAndTransport(Courier.Transport transport);
}
