package ru.delivery.order;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TrafficRoutingTest {
    private final ObjectMapper mapper=new ObjectMapper();
    private final List<Road.Point> points=List.of(new Road.Point(55,37),new Road.Point(55,37.01));
    private String response(String category){return """
      {"routes":[{"summary":{"travelTimeInSeconds":180,"trafficDelayInSeconds":80},
        "legs":[{"points":[{"latitude":55,"longitude":37},{"latitude":55,"longitude":37.01}]}],
        "sections":[{"sectionType":"TRAFFIC","startPointIndex":0,"endPointIndex":1,"simpleCategory":"%s","delayInSeconds":80}]}]}
      """.formatted(category);}
    @Test void missingKeyNeverProducesLiveTraffic(){var client=new TrafficService(mapper,"");var result=client.assess(new Road(points,100,"test"),0,"CAR");assertFalse(client.configured());assertEquals("NOT_CONFIGURED",result.status());assertEquals(0,result.updatedAt());}
    @Test void walkingDoesNotUseCarTraffic(){var client=new TrafficService(mapper,"not-a-real-key");assertEquals("NOT_APPLICABLE",client.assess(new Road(points,100,"test"),0,"WALKING_COURIER").status());}
    @Test void validTrafficContainsActualDelayAndGeometry()throws Exception{var result=TrafficService.parse(mapper.readTree(response("JAM")),points,1234);assertEquals("LIVE",result.status());assertEquals(180,result.seconds());assertEquals(80,result.delaySeconds());assertEquals(points,result.sections().get(0).points());assertEquals(1234,result.updatedAt());}
    @Test void anotherRoadsTimeIsNotAppliedToThisRoute()throws Exception{var result=TrafficService.parse(mapper.readTree(response("JAM").replace("\"latitude\":55","\"latitude\":56")),points,1234);assertEquals("ROUTE_CHANGED",result.status());}
    @Test void errorResponseDoesNotMasqueradeAsEmptyRoads()throws Exception{assertEquals("UNAVAILABLE",TrafficService.parse(mapper.readTree("{\"error\":\"quota\"}"),points,1234).status());}
    @Test void roadClosureIsNotPresentedAsFreeFlow()throws Exception{assertEquals("ROAD_CLOSURE",TrafficService.parse(mapper.readTree(response("ROAD_CLOSURE")),points,1234).status());}
}
