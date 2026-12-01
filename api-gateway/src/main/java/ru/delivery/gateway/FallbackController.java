package ru.delivery.gateway;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/fallback")
public class FallbackController {

    @RequestMapping("/{service}")
    public ResponseEntity<Map<String, String>> unavailable(@PathVariable String service, org.springframework.web.server.ServerWebExchange exchange) {
        Throwable cause=exchange.getAttribute(org.springframework.cloud.gateway.support.ServerWebExchangeUtils.CIRCUITBREAKER_EXECUTION_EXCEPTION_ATTR);
        org.slf4j.LoggerFactory.getLogger(getClass()).warn("Fallback for {}: {}",service,cause==null?"unknown":cause.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "service", service,
                        "error", "Сервис временно недоступен. Повторите действие после восстановления соединения."
                ));
    }
}
