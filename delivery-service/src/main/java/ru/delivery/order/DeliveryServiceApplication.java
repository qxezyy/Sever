package ru.delivery.order;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;
import ru.delivery.shared.ApiErrors;
@SpringBootApplication @Import(ApiErrors.class) @EnableScheduling
public class DeliveryServiceApplication { public static void main(String[] args) { SpringApplication.run(DeliveryServiceApplication.class, args); } }
