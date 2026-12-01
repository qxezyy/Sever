package ru.delivery.order;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
class RoadMovementTest {
 @Test void advancesByDistanceInsteadOfVertexCount(){
  Road road=new Road(List.of(new Road.Point(55,37),new Road.Point(55,37.0001),new Road.Point(55,37.01)),100,"test");
  assertEquals(37.005,road.at(50).longitude(),0.00001);
 }
 @Test void arrivesAtFinalPointAndClampsElapsedTime(){
  Road road=new Road(List.of(new Road.Point(55,37),new Road.Point(55,37.01)),100,"test");
  assertEquals(37.01,road.at(100).longitude(),0.000001);assertEquals(37.01,road.at(1000).longitude(),0.000001);assertEquals(37,road.at(-5).longitude(),0.000001);
 }
 @Test void detectsClosureBetweenSparseRouteVertices(){var a=new Road.Point(55,37);var b=new Road.Point(55,37.01);var closed=new Road.Point(55,37.005);assertTrue(Road.distance(a,closed)>70);assertTrue(Road.distance(b,closed)>70);assertEquals(0,Road.segmentDistance(a,b,closed),.01);}
 @Test void walkingAndCyclingUseTheirOwnSpeedEstimate(){Road road=new Road(List.of(new Road.Point(55,37),new Road.Point(55,37.01)),100,"test");assertTrue(road.forTransport("WALKING_COURIER").durationSeconds>road.forTransport("BICYCLE").durationSeconds);assertSame(road,road.forTransport("CAR"));}
 @Test void loadsGenuineOfflineRoadsAndConnectsDemoAddresses(){
  var graph=new RoadNetwork(new com.fasterxml.jackson.databind.ObjectMapper());
  Road road=graph.route(new Road.Point(55.7611,37.6130),new Road.Point(55.7770,37.5882),null);
  assertNotNull(road);assertTrue(road.points.size()>5);assertTrue(road.distanceMeters>1000);assertTrue(road.durationSeconds>0);
 }
}
