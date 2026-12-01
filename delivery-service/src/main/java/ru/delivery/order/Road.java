package ru.delivery.order;
import java.util.*;
public class Road {
    public String trafficStatus="NOT_CONFIGURED";
    public long trafficUpdatedAt,trafficCheckedAt;
    public double trafficDelaySeconds;
    public List<TrafficService.Section> trafficSections=new ArrayList<>();

    public List<Point> remainingPoints(double elapsed) {
        if(points.size()<2)return new ArrayList<>(points);
        double target=Math.max(0,Math.min(1,elapsed/durationSeconds))*distanceMeters;
        List<Point> result=new ArrayList<>();result.add(at(elapsed));
        for(int i=1;i<points.size();i++)if(meters.get(i)>target)result.add(points.get(i));
        return result;
    }

    /** Keep the same fraction of distance when the travel-time estimate changes. */
    public double retime(double newDuration,double elapsed) {
        double fraction=Math.max(0,Math.min(1,elapsed/durationSeconds));
        durationSeconds=Math.max(1,newDuration);
        return fraction*durationSeconds;
    }
    public record Point(double latitude,double longitude) {}
    public List<Point> points=new ArrayList<>();
    public List<Double> meters=new ArrayList<>();
    public double distanceMeters; public double durationSeconds; public String source;
    public Road() {}
    public Road(List<Point> points,double duration,String source) {
        this.points=points;this.durationSeconds=Math.max(1,duration);this.source=source;
        double sum=0;meters.add(0.0);
        for(int i=1;i<points.size();i++){sum+=distance(points.get(i-1),points.get(i));meters.add(sum);}distanceMeters=sum;
    }
    public Road forTransport(String transport) {
        if("WALKING_COURIER".equals(transport))return new Road(points,distanceMeters/1.4,source+" · пешком, расчётная оценка");
        if("BICYCLE".equals(transport))return new Road(points,distanceMeters/4.2,source+" · велосипед, расчётная оценка");
        return this;
    }
    public Point at(double elapsed) {
        if(points.isEmpty())return new Point(55.7558,37.6176);
        if(points.size()==1||distanceMeters<=0)return points.get(0);
        double value=Math.max(0,Math.min(1,elapsed/durationSeconds))*distanceMeters;
        int index=Collections.binarySearch(meters,value);if(index<0)index=-index-1;
        if(index<=0)return points.get(0);if(index>=points.size())return points.get(points.size()-1);
        Point a=points.get(index-1),b=points.get(index);double delta=meters.get(index)-meters.get(index-1);
        double t=delta==0?0:(value-meters.get(index-1))/delta;
        return new Point(a.latitude()+(b.latitude()-a.latitude())*t,a.longitude()+(b.longitude()-a.longitude())*t);
    }
    public static double segmentDistance(Point a,Point b,Point point){
        double scale=Math.PI/180*6371000,cos=Math.cos(Math.toRadians(point.latitude()));
        double ax=(a.longitude()-point.longitude())*scale*cos,ay=(a.latitude()-point.latitude())*scale;
        double bx=(b.longitude()-point.longitude())*scale*cos,by=(b.latitude()-point.latitude())*scale;
        double dx=bx-ax,dy=by-ay;double divisor=dx*dx+dy*dy;
        double t=divisor==0?0:Math.max(0,Math.min(1,-(ax*dx+ay*dy)/divisor));
        return Math.hypot(ax+t*dx,ay+t*dy);
    }
    public static double distance(Point a,Point b) {
        double lat=Math.toRadians(b.latitude()-a.latitude()),lng=Math.toRadians(b.longitude()-a.longitude());
        double q=Math.pow(Math.sin(lat/2),2)+Math.cos(Math.toRadians(a.latitude()))*Math.cos(Math.toRadians(b.latitude()))*Math.pow(Math.sin(lng/2),2);
        return 6371000*2*Math.atan2(Math.sqrt(q),Math.sqrt(Math.max(0,1-q)));
    }
}
