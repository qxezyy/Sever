package ru.delivery.order;
import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class RoutingService {
    private final ObjectMapper mapper;private final RoadNetwork demo;
    private final Path cache=Path.of("local-data","route-cache");
    public RoutingService(ObjectMapper mapper,RoadNetwork demo){this.mapper=mapper;this.demo=demo;}
    public static byte[] download(String address,int timeout) throws Exception {
        URI uri=URI.create(address);String proxyValue=System.getenv("HTTPS_PROXY");Proxy proxy=Proxy.NO_PROXY;
        if(proxyValue!=null&&!proxyValue.isBlank()){URI p=URI.create(proxyValue);proxy=new Proxy(Proxy.Type.HTTP,new InetSocketAddress(p.getHost(),p.getPort()));}
        HttpURLConnection connection=(HttpURLConnection)uri.toURL().openConnection(proxy);connection.setConnectTimeout(timeout);connection.setReadTimeout(timeout);
        connection.setRequestProperty("User-Agent","SeverDeliveryCourseProject/2.0 (educational routing client)");
        try{if(connection.getResponseCode()!=200)throw new java.io.IOException("HTTP "+connection.getResponseCode());try(var in=connection.getInputStream()){return in.readNBytes(10000000);}}finally{connection.disconnect();}
    }
    private String key(Road.Point a,Road.Point b){try{String value=String.format(Locale.ROOT,"%.5f,%.5f;%.5f,%.5f",a.longitude(),a.latitude(),b.longitude(),b.latitude());return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
    public Road route(Road.Point from,Road.Point to){return route(from,to,null);}
    public Road route(Road.Point from,Road.Point to,Road.Point blocked){
        if(Road.distance(from,to)<15)return new Road(List.of(from,to),1,"Точка прибытия");
        Path saved=cache.resolve(key(from,to)+".json");
        if(blocked==null&&Files.exists(saved)){try{return mapper.readValue(saved.toFile(),Road.class);}catch(Exception ignored){}}
        // Seeded Moscow deliveries remain usable when public routers are unavailable.
        Road local=demo.route(from,to,blocked);
        if(local!=null){return local;}
        String locations=String.format(Locale.ROOT,"%.6f,%.6f;%.6f,%.6f",from.longitude(),from.latitude(),to.longitude(),to.latitude());
        for(String host:List.of("https://router.project-osrm.org","https://routing.openstreetmap.de/routed-car")){
            try{
                JsonNode data=mapper.readTree(download(host+"/route/v1/driving/"+locations+"?overview=full&geometries=geojson&alternatives=true",5000));
                if(!"Ok".equals(data.path("code").asText()))continue;
                for(JsonNode item:data.path("routes")){
                    List<Road.Point> points=new ArrayList<>();boolean valid=true;
                    for(JsonNode c:item.path("geometry").path("coordinates")){Road.Point p=new Road.Point(c.get(1).asDouble(),c.get(0).asDouble());points.add(p);if(blocked!=null&&Road.distance(p,blocked)<70)valid=false;}
                    for(int i=1;blocked!=null&&i<points.size();i++)if(Road.segmentDistance(points.get(i-1),points.get(i),blocked)<70)valid=false;
                    if(!valid||points.size()<2)continue;
                    Road road=new Road(points,item.path("duration").asDouble(),"OSRM / OpenStreetMap");
                    if(blocked==null){try{Files.createDirectories(cache);mapper.writeValue(saved.toFile(),road);}catch(Exception ignored){}}
                    return road;
                }
            }catch(Exception ignored){ }
        }
        throw new IllegalStateException(blocked==null?"Дорожный маршрут недоступен. Проверьте интернет или используйте демонстрационные адреса Москвы.":"Безопасный объезд не найден. Рейс приостановлен до снятия перекрытия.");
    }
}
