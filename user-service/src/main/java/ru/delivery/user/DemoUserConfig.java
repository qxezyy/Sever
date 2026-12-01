package ru.delivery.user;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
import ru.delivery.shared.Auth;
@Configuration
public class DemoUserConfig {
    @Bean CommandLineRunner demoUsers(UserRepository users) { return args -> {
        seed(users,"user@delivery.local","Кирилл", "user123",AppUser.Role.USER);
        seed(users,"admin@delivery.local","Диспетчер", "admin123",AppUser.Role.ADMIN);
        seed(users,"courier@delivery.local","Алексей Смирнов", "courier123",AppUser.Role.COURIER);
        for(int i=2;i<=5;i++)seed(users,"courier"+i+"@delivery.local","Курьер "+i,"courier123",AppUser.Role.COURIER);
    }; }
    private void seed(UserRepository users,String email,String name,String password,AppUser.Role role) {
        if(users.findByEmail(email).isPresent())return;
        AppUser user=new AppUser();user.email=email;user.name=name;user.passwordHash=Auth.hash(password);user.role=role;users.save(user);
    }
}
