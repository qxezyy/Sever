package ru.delivery.order;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import ru.delivery.shared.Auth;
@Component public class FleetApi {
    @JsonIgnoreProperties(ignoreUnknown=true) public static class Driver {
        public Long id,userId,activeTripId; public String name,lastName,vehicleModel,vehiclePlate,transport;public boolean available,disabled;public double latitude,longitude,capacityKg,volumeM3,maxDimensionCm;
        public Road.Point point(){return new Road.Point(latitude,longitude);}
    }
    private final RestClient api;
    public FleetApi(){JdkClientHttpRequestFactory factory=new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(2)).build());factory.setReadTimeout(java.time.Duration.ofSeconds(3));api=RestClient.builder().baseUrl(System.getenv().getOrDefault("COURIER_URL","http://localhost:8083")).requestFactory(factory).defaultHeader("X-Internal-Key",Auth.internalKey()).build();}
    public Driver get(Long id){return api.get().uri("/api/couriers/internal/"+id).retrieve().body(Driver.class);}
    public List<Driver> all(){return Arrays.asList(Objects.requireNonNull(api.get().uri("/api/couriers/internal/all").retrieve().body(Driver[].class)));}
    public void reserve(Long id,Long trip){api.post().uri("/api/couriers/internal/"+id+"/reserve").body(Map.of("tripId",trip)).retrieve().toBodilessEntity();}
    public void release(Long id,Long trip){api.post().uri("/api/couriers/internal/"+id+"/release").body(Map.of("tripId",trip)).retrieve().toBodilessEntity();}
    public void position(Long id,Road.Point p){api.patch().uri("/api/couriers/internal/"+id+"/position").body(p).retrieve().toBodilessEntity();}
    public void disabled(Long id,boolean value){api.patch().uri("/api/couriers/internal/"+id+"/disabled?value="+value).retrieve().toBodilessEntity();}
}
