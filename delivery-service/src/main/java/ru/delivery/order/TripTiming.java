package ru.delivery.order;

import java.util.ArrayList;
import java.util.List;

public final class TripTiming {
    private TripTiming() {}
    public record Arrival(Long orderId, int stopIndex, double seconds, long estimatedArrival,
                          boolean waitingAhead, boolean arrived) {}

    public static void fill(TripState state, long now) {
        state.serverTime = now;
        state.remainingSeconds = 0;
        state.estimatedArrival = 0;
        state.arrivals = new ArrayList<>();
        if (state.stopIndex >= state.legs.size() || !List.of("PLANNED","RUNNING","PAUSED","WAITING_CODE").contains(state.status)) return;
        Road current = state.legs.get(state.stopIndex);
        state.position = current.at(state.elapsedSeconds);
        state.remainingSeconds = Math.max(0, current.durationSeconds - state.elapsedSeconds) / state.speed;
        boolean moving = state.status.equals("RUNNING");
        if (moving) state.estimatedArrival = now + Math.round(state.remainingSeconds * 1000);
        double seconds = state.remainingSeconds;
        boolean waiting = state.status.equals("WAITING_CODE");
        for (int i = state.stopIndex; i < state.stops.size(); i++) {
            if (i > state.stopIndex) seconds += state.legs.get(i).durationSeconds / state.speed;
            TripState.Stop stop = state.stops.get(i);
            if (!stop.kind.equals("DROP")) continue;
            boolean arrived = i == state.stopIndex && state.status.equals("WAITING_CODE");
            state.arrivals.add(new Arrival(stop.orderId, i, arrived ? 0 : seconds,
                    moving ? now + Math.round(seconds * 1000) : 0, waiting, arrived));
            waiting = true;
        }
    }
}
