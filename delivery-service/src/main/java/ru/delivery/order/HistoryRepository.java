package ru.delivery.order;
import java.util.*;import org.springframework.data.jpa.repository.JpaRepository;
public interface HistoryRepository extends JpaRepository<StatusHistory,Long>{List<StatusHistory> findByOrderIdOrderByChangedAt(Long id);void deleteByOrderId(Long id);}
