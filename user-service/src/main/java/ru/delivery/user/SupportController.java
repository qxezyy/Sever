package ru.delivery.user;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import ru.delivery.shared.Auth;
@RestController @RequestMapping("/api/support")
public class SupportController {
    private final SupportRepository messages; private final UserRepository users;
    public SupportController(SupportRepository messages,UserRepository users){this.messages=messages;this.users=users;}
    record Send(@NotNull Long userId,@NotBlank @Size(max=2000) String text) {}
    @GetMapping public List<SupportMessage> all(HttpServletRequest r){Auth.admin(r);return messages.findAll();}
    @GetMapping("/{id}") public List<SupportMessage> thread(@PathVariable Long id,HttpServletRequest r){Auth.owner(Auth.require(r),id);return messages.findByUserIdOrderById(id);}
    @PostMapping public SupportMessage send(@Valid @RequestBody Send body,HttpServletRequest r){
        Auth.Identity user=Auth.require(r);Auth.owner(user,body.userId());
        AppUser author=users.findById(user.id()).orElseThrow();
        if(!users.existsById(body.userId()))throw new NoSuchElementException("Клиент не найден");
        SupportMessage item=new SupportMessage();item.userId=body.userId();item.author=author.name;item.role=user.role();item.text=body.text().trim();return messages.save(item);
    }
}
