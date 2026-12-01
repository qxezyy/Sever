package ru.delivery.order;
import org.springframework.data.jpa.repository.JpaRepository;import java.util.List;
public interface PhotoRepository extends JpaRepository<ParcelPhoto,Long>{List<ParcelPhoto> findByOrderIdOrderById(Long id);void deleteByOrderId(Long id);}
