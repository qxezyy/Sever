package ru.delivery.shared;

import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> status(ResponseStatusException ex) { return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error", Objects.toString(ex.getReason(), "Ошибка запроса"))); }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> validation(MethodArgumentNotValidException ex) {
        Map<String,String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(e -> fields.put(e.getField(), e.getDefaultMessage()));
        return ResponseEntity.badRequest().body(Map.of("error", "Проверьте поля: " + String.join(", ", fields.keySet()), "fields", fields));
    }
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,org.springframework.http.converter.HttpMessageNotReadableException.class})
    public ResponseEntity<?> malformed(Exception ex) { return ResponseEntity.badRequest().body(Map.of("error","Некорректный формат запроса. Проверьте числа и обязательные поля.")); }
    @ExceptionHandler(RestClientResponseException.class)
    public ResponseEntity<?> remoteStatus(RestClientResponseException ex) {
        int code=ex.getStatusCode().value();
        if(code==400||code==404||code==409){String message="Связанный объект не найден или недоступен";try{message=new com.fasterxml.jackson.databind.ObjectMapper().readTree(ex.getResponseBodyAsString()).path("error").asText(message);}catch(Exception ignored){}return ResponseEntity.status(code).body(Map.of("error",message));}
        return ResponseEntity.status(503).body(Map.of("error","Связанный сервис недоступен. Повторите действие позже."));
    }
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<?> missing(NoSuchElementException ex) { return ResponseEntity.status(404).body(Map.of("error", Objects.toString(ex.getMessage(), "Запись не найдена"))); }
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<?> invalid(RuntimeException ex) { return ResponseEntity.badRequest().body(Map.of("error", Objects.toString(ex.getMessage(), "Некорректный запрос"))); }
    @ExceptionHandler(RestClientException.class)
    public ResponseEntity<?> remote(RestClientException ex) { LoggerFactory.getLogger(ApiErrors.class).warn("Remote request failed: {}",ex.toString());return ResponseEntity.status(503).body(Map.of("error", "Связанный сервис недоступен. Повторите действие после восстановления соединения.")); }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> unexpected(Exception ex) {
        LoggerFactory.getLogger(ApiErrors.class).error("Request failed", ex);
        return ResponseEntity.status(500).body(Map.of("error", "Не удалось выполнить действие. Подробности сохранены в журнале сервиса."));
    }
}
