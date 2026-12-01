package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LobbyStoreTests {

    @Test
    void usesRandomIdsAndExpiresAtExactlyTwentyFourHours() {
        var clock = mock(Clock.class);
        Instant start = Instant.parse("2026-03-10T09:00:00Z");
        when(clock.instant()).thenReturn(start);
        var store = new LobbyStore(clock);
        var lobby = store.create("owner", "Alex", "Grillen", null, null);
        assertNotEquals(lobby.id(), store.create("owner", "Alex", "Grillen", null, null).id());
        assertEquals(4, lobby.id().version());

        when(clock.instant()).thenReturn(start.plus(LobbyStore.LIFETIME).minusSeconds(1));
        assertEquals(lobby, store.get(lobby.id()));

        when(clock.instant()).thenReturn(start.plus(LobbyStore.LIFETIME));
        store.expire();
        assertNull(store.get(lobby.id()));
    }

    @Test
    void retriesDoNotDuplicateParticipantsAndMembershipChangesInvalidateEvaluation() {
        var store = new LobbyStore();
        var lobby = store.create("owner", "Alex", "Grillen", null, null);
        var start = new GeocodingResponse.Location(1, "Ort", 52, 13, "Europe/Berlin", "DE", null);
        var alice = new MeetingPlaces.Participant("Alex", start);
        var bob = new MeetingPlaces.Participant("Kim", start);
        var afterAlice = store.join(lobby.id(), alice);
        assertEquals(afterAlice, store.join(lobby.id(), alice));
        var evaluation = new LobbyStore.Evaluation(null, null, null);
        assertEquals(evaluation, store.publish(afterAlice, evaluation).evaluation());
        assertNull(store.join(lobby.id(), bob).evaluation());
        assertThrows(PlanningInputException.class, () -> store.publish(afterAlice, evaluation));
    }
}
