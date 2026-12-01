package ru.delivery.order;
import java.util.*;import org.springframework.data.jpa.repository.JpaRepository;
public interface OrderRepository extends JpaRepository<DeliveryOrder,Long>{
 List<DeliveryOrder> findByUserId(Long id);List<DeliveryOrder> findByCourierId(Long id);
 long countByUserIdAndStatusIn(Long id,List<DeliveryOrder.Status> states);
 Optional<DeliveryOrder> findByPassportToken(String token);
}
