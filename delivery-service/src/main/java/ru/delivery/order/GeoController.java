package ru.delivery.order;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import ru.delivery.shared.Auth;
@RestController @RequestMapping("/api/geo")
public class GeoController {
    private final RoadNetwork roads;private final ObjectMapper mapper;private long lastRequest;
    private final Map<String,List<Map<String,Object>>> cache=new java.util.concurrent.ConcurrentHashMap<>();
    public GeoController(RoadNetwork roads,ObjectMapper mapper){this.roads=roads;this.mapper=mapper;}
    public static List<Map<String,Object>> addresses(){return List.of(
        Map.of("display_name","Москва, Тверская улица, 7","latitude",55.7611,"longitude",37.6130,"country","russia"),
        Map.of("display_name","Москва, Тверская улица, 9","latitude",55.7620,"longitude",37.6115,"country","russia"),
        Map.of("display_name","Москва, Лесная улица, 5","latitude",55.7770,"longitude",37.5882,"country","russia"),
        Map.of("display_name","Москва, Лесная улица, 7","latitude",55.7780,"longitude",37.5868,"country","russia")
    );}
    @GetMapping("/demo-addresses") public List<Map<String,Object>> demo(){return addresses();}
    @GetMapping("/roads") public Map<String,Object> roads(){return roads.geoJson();}
    @GetMapping("/search") public synchronized List<Map<String,Object>> search(@RequestParam String q,@RequestParam String country,HttpServletRequest r) throws Exception {
        Auth.require(r);if(q.trim().length()<3||q.length()>250)throw new IllegalArgumentException("Введите адрес длиной от 3 до 250 символов");
        String key=country+":"+q.trim().toLowerCase(Locale.ROOT);if(cache.containsKey(key))return cache.get(key);
        List<Map<String,Object>> local=addresses().stream().filter(a->a.get("country").equals(country)&&a.get("display_name").toString().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))).toList();if(!local.isEmpty())return local;
        Map<String,String> codes=Map.ofEntries(Map.entry("russia","ru"),Map.entry("belarus","by"),Map.entry("kazakhstan","kz"),Map.entry("armenia","am"),Map.entry("kyrgyzstan","kg"),Map.entry("germany","de"),Map.entry("france","fr"),Map.entry("italy","it"),Map.entry("spain","es"),Map.entry("poland","pl"),Map.entry("netherlands","nl"),Map.entry("belgium","be"),Map.entry("czechia","cz"),Map.entry("serbia","rs"),Map.entry("turkey","tr"));
        if(!codes.containsKey(country))throw new IllegalArgumentException("Страна не поддерживается");
        if(System.currentTimeMillis()-lastRequest<1100)throw new IllegalArgumentException("Подождите секунду перед следующим поиском");lastRequest=System.currentTimeMillis();
        try{JsonNode results=mapper.readTree(RoutingService.download("https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=5&countrycodes="+codes.get(country)+"&q="+URLEncoder.encode(q,StandardCharsets.UTF_8),6000));List<Map<String,Object>> found=new ArrayList<>();for(JsonNode p:results)found.add(Map.of("display_name",p.path("display_name").asText(),"latitude",p.path("lat").asDouble(),"longitude",p.path("lon").asDouble(),"country",country));cache.put(key,found);return found;}
        catch(Exception ex){throw new IllegalStateException("Поиск адресов недоступен. Выберите демонстрационный адрес или точку на карте.");}
    }
}
