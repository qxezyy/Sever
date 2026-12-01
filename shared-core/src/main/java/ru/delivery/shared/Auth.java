package ru.delivery.shared;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class Auth {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String SECRET = System.getenv().getOrDefault("DELIVERY_SESSION_SECRET", "delivery-local-development-key-change-for-public-hosting");
    public record Identity(long id, String role) {
        public boolean admin() { return role.equals("ADMIN"); }
        public boolean courier() { return role.equals("COURIER"); }
    }
    private Auth() {}
    public static String internalKey() { return sign("internal-service-call"); }
    public static void internal(HttpServletRequest request) {
        if (!MessageDigest.isEqual(internalKey().getBytes(StandardCharsets.UTF_8),
                Objects.toString(request.getHeader("X-Internal-Key"), "").getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Недоступная операция");
        }
    }
    public static String token(long id, String role) {
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (id + ":" + role + ":" + (Instant.now().getEpochSecond() + 43200) + ":" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));
        return body + "." + sign(body);
    }
    public static Identity require(HttpServletRequest request) {
        try {
            String value = Objects.toString(request.getHeader("Authorization"), "");
            if (!value.startsWith("Bearer ")) throw new IllegalArgumentException();
            String[] parts = value.substring(7).split("\\.");
            if (parts.length != 2 || !MessageDigest.isEqual(sign(parts[0]).getBytes(StandardCharsets.UTF_8), parts[1].getBytes(StandardCharsets.UTF_8))) throw new IllegalArgumentException();
            String[] data = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8).split(":");
            if (data.length != 4 || Long.parseLong(data[2]) <= Instant.now().getEpochSecond()) throw new IllegalArgumentException();
            return new Identity(Long.parseLong(data[0]), data[1]);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Войдите в аккаунт заново");
        }
    }
    public static Identity staff(HttpServletRequest request) {
        Identity user = require(request);
        if (!user.admin() && !user.courier()) forbidden();
        return user;
    }
    public static Identity admin(HttpServletRequest request) {
        Identity user = require(request);
        if (!user.admin()) forbidden();
        return user;
    }
    public static void owner(Identity user, Long ownerId) {
        if (!user.admin() && !Objects.equals(user.id(), ownerId)) forbidden();
    }
    public static void forbidden() { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Недостаточно прав"); }
    private static String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    public static String hash(String password) {
        byte[] salt = new byte[16]; RANDOM.nextBytes(salt);
        return "pbkdf2$120000$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(derive(password, salt, 120000));
    }
    private static byte[] derive(String password, byte[] salt, int iterations) {
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(password.toCharArray(), salt, iterations, 256)).getEncoded(); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    public static boolean matches(String password, String stored) {
        try {
            if (stored.startsWith("pbkdf2$")) {
                String[] parts = stored.split("\\$");
                return MessageDigest.isEqual(derive(password, Base64.getDecoder().decode(parts[2]), Integer.parseInt(parts[1])), Base64.getDecoder().decode(parts[3]));
            }
            String legacy = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(legacy.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) { return false; }
    }
}
