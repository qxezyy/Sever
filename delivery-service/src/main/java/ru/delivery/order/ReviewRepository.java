package ru.delivery.order;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface ReviewRepository extends JpaRepository<DeliveryReview,Long> {
    Optional<DeliveryReview> findByOrderId(Long orderId);
}
