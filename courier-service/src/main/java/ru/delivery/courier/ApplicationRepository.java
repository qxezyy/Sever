package ru.delivery.courier;
import java.util.*;import org.springframework.data.jpa.repository.JpaRepository;
public interface ApplicationRepository extends JpaRepository<DriverApplication,Long>{List<DriverApplication> findByUserId(Long id);}
