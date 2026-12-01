package ru.delivery.order;
import java.util.*;
public class TripState {
    public Long id,courierId,courierUserId;public String courierName,vehicleModel,vehiclePlate;
    public String transport;public String status="PLANNED";
    public List<Long> orderIds=new ArrayList<>();
    public List<Stop> stops=new ArrayList<>();public List<Road> legs=new ArrayList<>();
    public int shipmentCount;public int stopIndex;public double elapsedSeconds,speed=1;
    public long lastTick=System.currentTimeMillis();public long serverTime;
    public double separateMeters,sharedMeters,savedMeters,remainingSeconds;public int discountPercent;
    public Road.Point position;public long estimatedArrival;
    public List<TripTiming.Arrival> arrivals=new ArrayList<>();
    public Incident incident;public List<Incident> incidents=new ArrayList<>();
    public Long rescueFromTripId,rescueTripId;public boolean needsRelease;public long lastPositionSync;
    public static class Stop {
        public String kind,title;public Long orderId;public Road.Point point;public boolean done;
        public Stop(){}
        public Stop(String kind,Long orderId,String title,Road.Point point){this.kind=kind;this.orderId=orderId;this.title=title;this.point=point;}
    }
    public static class Incident {
        public String type,description;public String source="MANUAL";public long createdAt=System.currentTimeMillis();public Long resolvedAt;public Road.Point point;
        public Incident(){}
        public Incident(String type,String description,Road.Point point){this.type=type;this.description=description;this.point=point;}
    }
}
