package ru.delivery.order;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import ru.delivery.shared.Auth;
import static org.junit.jupiter.api.Assertions.*;
class AuthChecksTest {
 @Test void verifiesSignedIdentityAndRejectsForgedRole(){
  String token=Auth.token(12,"USER");var request=new MockHttpServletRequest();request.addHeader("Authorization","Bearer "+token);assertEquals(12,Auth.require(request).id());
  String body=new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[0]),java.nio.charset.StandardCharsets.UTF_8).replace(":USER:",":ADMIN:");
  String forged=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))+"."+token.split("\\.")[1];
  var wrong=new MockHttpServletRequest();wrong.addHeader("Authorization","Bearer "+forged);assertThrows(ResponseStatusException.class,()->Auth.require(wrong));
 }
 @Test void usesIndependentSaltAndChecksPasswords(){String first=Auth.hash("secret123"),second=Auth.hash("secret123");assertNotEquals(first,second);assertTrue(Auth.matches("secret123",first));assertFalse(Auth.matches("wrong",first));}
}
