package ru.delivery.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import ru.delivery.shared.Auth;

@RestController @RequestMapping("/api/users")
public class UserController {
    private final UserRepository users;
    public UserController(UserRepository users) { this.users = users; }
    record Register(@NotBlank @Email String email, @NotBlank @Size(min=3,max=50) String name, @NotBlank @Size(min=6,max=128) String password) {}
    record Login(@NotBlank @Email String email, @NotBlank String password) {}
    @PostMapping("/register")
    public synchronized ResponseEntity<?> register(@Valid @RequestBody Register r) {
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (users.findByEmail(email).isPresent()) throw new IllegalArgumentException("Этот email уже зарегистрирован");
        AppUser user = new AppUser(); user.email=email; user.name=r.name().trim(); user.passwordHash=Auth.hash(r.password()); users.save(user);
        return ResponseEntity.status(201).body(profile(user));
    }
    @PostMapping("/login")
    public Map<String,Object> login(@Valid @RequestBody Login r) {
        AppUser user = users.findByEmail(r.email().trim().toLowerCase(Locale.ROOT)).orElse(null);
        if (user==null || !user.active || !Auth.matches(r.password(),user.passwordHash)) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNAUTHORIZED,"Неверный email или пароль");
        if (!user.passwordHash.startsWith("pbkdf2$")) { user.passwordHash=Auth.hash(r.password());users.save(user); }
        Map<String,Object> result=new LinkedHashMap<>(profile(user));result.put("token",Auth.token(user.id,user.role.name()));return result;
    }
    @GetMapping("/me") public Map<String,Object> me(HttpServletRequest r) {
        AppUser user=get(Auth.require(r).id()); if(!user.active) Auth.forbidden();return profile(user);
    }
    @GetMapping public List<AppUser> all(HttpServletRequest r) { Auth.admin(r);return users.findAll(); }
    @GetMapping("/{id}") public Map<String,Object> one(@PathVariable Long id,HttpServletRequest r) { Auth.owner(Auth.require(r),id);return profile(get(id)); }
    @GetMapping("/internal/by-email") public AppUser internalEmail(@RequestParam String email,HttpServletRequest r) { Auth.internal(r);return users.findByEmail(email).orElseThrow(()->new NoSuchElementException("Пользователь не найден")); }
    @GetMapping("/internal/{id}") public AppUser internal(@PathVariable Long id,HttpServletRequest r) { Auth.internal(r);return get(id); }
    @PatchMapping("/internal/{id}/courier") public Map<String,Object> courier(@PathVariable Long id,HttpServletRequest r) {
        Auth.internal(r);AppUser user=get(id); if(user.role!=AppUser.Role.ADMIN)user.role=AppUser.Role.COURIER; users.save(user);return profile(user);
    }
    private AppUser get(Long id) { return users.findById(id).orElseThrow(()->new NoSuchElementException("Пользователь не найден")); }
    private Map<String,Object> profile(AppUser user) { return Map.of("id",user.id,"email",user.email,"name",user.name,"role",user.role,"active",user.active); }
}
