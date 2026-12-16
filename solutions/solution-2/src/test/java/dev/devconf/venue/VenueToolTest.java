package dev.devconf.venue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class VenueToolTest {

    private VenueTool venue;

    @BeforeEach
    void setUp() {
        venue = new VenueTool();
        venue.loadVenueData();
    }

    @Test
    void resolvesSessionRoomCodesToCapacityReadings() {
        String keynote = venue.checkRoomCapacity("TBA 7");
        assertTrue(keynote.contains("Main Hall A"));
        assertTrue(keynote.contains("Available Seats: 300"));

        String hallB = venue.checkRoomCapacity("tba 2");
        assertTrue(hallB.contains("Hall B"));
        assertTrue(hallB.contains("Available Seats: 200"));
    }
}
