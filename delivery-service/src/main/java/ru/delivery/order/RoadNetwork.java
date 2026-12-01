package ru.delivery.order;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public class RoadNetwork {
    private final Map<String,Road.Point> points=new HashMap<>();
    private final Map<String,List<Edge>> edges=new HashMap<>();
    private record Edge(String to,double meters,double seconds) {}
    private record Item(String id,double seconds) {}
    public RoadNetwork(ObjectMapper mapper) {
        try(var stream=getClass().getResourceAsStream("/demo-road-network.json")){
            if(stream==null)return;
            for(JsonNode road:mapper.readTree(stream).path("roads")) {
                List<Road.Point> path=new ArrayList<>();
                for(JsonNode c:road.path("coordinates"))path.add(new Road.Point(c.get(1).asDouble(),c.get(0).asDouble()));
                double sum=0;for(int i=1;i<path.size();i++)sum+=Road.distance(path.get(i-1),path.get(i));
                for(int i=1;i<path.size();i++){
                    Road.Point a=path.get(i-1),b=path.get(i);String from=key(a),to=key(b);points.put(from,a);points.put(to,b);
                    double meters=Road.distance(a,b);edges.computeIfAbsent(from,k->new ArrayList<>()).add(new Edge(to,meters,Math.max(.1,road.path("duration").asDouble()*meters/Math.max(1,sum))));
                }
            }
        }catch(Exception ex){throw new IllegalStateException("Не удалось прочитать дорожную сеть демо",ex);}
    }
    private static String key(Road.Point p){return String.format(Locale.ROOT,"%.5f,%.5f",p.latitude(),p.longitude());}
    private String nearest(Road.Point point){String id=null;double best=300;for(var e:points.entrySet()){double d=Road.distance(point,e.getValue());if(d<best){best=d;id=e.getKey();}}return id;}
    public Road route(Road.Point from,Road.Point to,Road.Point blocked) {
        String start=nearest(from),end=nearest(to);if(start==null||end==null)return null;
        if(start.equals(end))return new Road(List.of(points.get(start),points.get(end)),1,"Сохранённая дорожная сеть Москвы (демо)");
        Map<String,Double> times=new HashMap<>();Map<String,String> previous=new HashMap<>();PriorityQueue<Item> q=new PriorityQueue<>(Comparator.comparingDouble(Item::seconds));times.put(start,0.0);q.add(new Item(start,0));
        while(!q.isEmpty()){
            Item current=q.poll();if(current.seconds()>times.getOrDefault(current.id(),Double.MAX_VALUE))continue;if(current.id().equals(end))break;
            for(Edge edge:edges.getOrDefault(current.id(),List.of())){
                if(blocked!=null&&(Road.segmentDistance(points.get(current.id()),points.get(edge.to()),blocked)<70))continue;
                double next=current.seconds()+edge.seconds();if(next<times.getOrDefault(edge.to(),Double.MAX_VALUE)){times.put(edge.to(),next);previous.put(edge.to(),current.id());q.add(new Item(edge.to(),next));}
            }
        }
        if(!times.containsKey(end))return null;
        LinkedList<Road.Point> route=new LinkedList<>();String at=end;while(at!=null){route.addFirst(points.get(at));at=previous.get(at);}
        return new Road(route,times.get(end),"Сохранённая дорожная сеть Москвы (демо)");
    }
    public Map<String,Object> geoJson(){List<Object> features=new ArrayList<>();for(var entry:edges.entrySet())for(Edge edge:entry.getValue()){
        var a=points.get(entry.getKey());var b=points.get(edge.to());features.add(Map.of("type","Feature","properties",Map.of(),"geometry",Map.of("type","LineString","coordinates",List.of(List.of(a.longitude(),a.latitude()),List.of(b.longitude(),b.latitude())))));
    }return Map.of("type","FeatureCollection","features",features);}
}
