package ru.delivery.user;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface SupportRepository extends JpaRepository<SupportMessage,Long> { List<SupportMessage> findByUserIdOrderById(Long id); }
