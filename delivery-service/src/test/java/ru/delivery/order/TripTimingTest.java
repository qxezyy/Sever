package ru.delivery.order;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
class TripTimingTest {
    private TripState trip(){
        TripState t=new TripState();t.status="RUNNING";t.speed=1;
        for(int i=0;i<3;i++){
            var a=new Road.Point(55,37+i*.01);var b=new Road.Point(55,37+(i+1)*.01);
            t.legs.add(new Road(List.of(a,b),100,"test"));
            t.stops.add(new TripState.Stop(i==0?"PICKUP":"DROP",(long)i,"stop",b));
        }
        t.elapsedSeconds=40;return t;
    }
    @Test void deliveryEtaIncludesPickupsAndIntermediateRecipients(){var t=trip();TripTiming.fill(t,1000);assertEquals(60,t.remainingSeconds);assertEquals(61000,t.estimatedArrival);assertEquals(160,t.arrivals.get(0).seconds());assertEquals(260,t.arrivals.get(1).seconds());assertFalse(t.arrivals.get(0).waitingAhead());assertTrue(t.arrivals.get(1).waitingAhead());}
    @Test void acceleratedModeUsesOneTimeScaleForEveryEta(){var t=trip();t.speed=10;TripTiming.fill(t,1000);assertEquals(6,t.remainingSeconds);assertEquals(16,t.arrivals.get(0).seconds());assertEquals(17000,t.arrivals.get(0).estimatedArrival());}
    @Test void pausedTripHasNoPromisedClockArrival(){var t=trip();t.status="PAUSED";TripTiming.fill(t,1000);assertEquals(0,t.estimatedArrival);assertTrue(t.arrivals.stream().allMatch(a->a.estimatedArrival()==0));}
    @Test void waitingCodeIsAnArrivalWithoutProceedingToTheNextRecipient(){var t=trip();t.stopIndex=1;t.elapsedSeconds=100;t.status="WAITING_CODE";TripTiming.fill(t,1000);assertTrue(t.arrivals.get(0).arrived());assertEquals(0,t.arrivals.get(0).seconds());assertTrue(t.arrivals.get(1).waitingAhead());assertEquals(0,t.arrivals.get(1).estimatedArrival());}
    @Test void cancelledTripDoesNotAdvertiseFutureDeliveries(){var t=trip();t.status="CANCELLED";TripTiming.fill(t,1000);assertTrue(t.arrivals.isEmpty());assertEquals(0,t.estimatedArrival);}
    @Test void finishedTripDoesNotKeepAnOldEta(){var t=trip();t.stopIndex=3;t.estimatedArrival=123;TripTiming.fill(t,1000);assertEquals(0,t.estimatedArrival);assertTrue(t.arrivals.isEmpty());}
    @Test void trafficRetimePreservesExactPosition(){var t=trip();Road r=t.legs.get(0);Road.Point before=r.at(t.elapsedSeconds);t.elapsedSeconds=r.retime(250,t.elapsedSeconds);assertEquals(before.latitude(),r.at(t.elapsedSeconds).latitude(),1e-12);assertEquals(before.longitude(),r.at(t.elapsedSeconds).longitude(),1e-12);TripTiming.fill(t,1000);assertEquals(150,t.remainingSeconds);}
    @Test void remainingPolylineStartsAtCurrentPosition(){var t=trip();Road r=t.legs.get(0);var points=r.remainingPoints(40);assertEquals(r.at(40),points.get(0));assertEquals(r.points.get(r.points.size()-1),points.get(points.size()-1));}
}
