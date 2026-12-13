package com.incubyte.ticketing;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class EventApiTest extends TicketingApi {
    @Test
    void normalizesUniqueCodesAndPreservesInventoryAcrossEdits() {
        var path = create("  art-1 ", 0);
        var first = api(200, user, "GET", "/events", null).get(0);
        assertEquals("ART-1", first.get("eventCode").asString());
        assertEquals("WORKSHOP", first.get("category").asString());
        assertFalse(first.get("bookable").asBoolean());
        assertEquals("DUPLICATE_EVENT_CODE", api(409, admin, "POST", "/events", event("ART-1", 4)).get("code").asString());
        create("art-2", 1);
        api(409, admin, "PUT", path, event("ART-2", 0));
        api(400, admin, "PUT", path, event("ART-1", 1));
        var update = event("new-1", 0);
        update.remove("seatsAvailable");
        update.put("name", "Pottery");
        assertEquals("Pottery", api(200, admin, "PUT", path, update).get("name").asString());
        var added = api(200, admin, "POST", path + "/add-seats", Map.of("seats", 100000));
        assertEquals(100000, added.get("seatsAvailable").asInt());
        assertTrue(added.get("bookable").asBoolean());
        api(400, admin, "POST", path + "/add-seats", Map.of("seats", Integer.MAX_VALUE));
        api(204, admin, "DELETE", path, null);
        api(404, admin, "DELETE", path, null);
        api(404, admin, "PUT", path, update);
        api(404, admin, "POST", path + "/add-seats", Map.of("seats", 2));
        create("NEW-1", 0);
    }

    @Test
    void combinesFiltersWithInclusiveLocalCalendarDaysAndLiteralWildcards() {
        create("art", 10);
        var other = event("music", 10);
        other.put("startsAt", "2099-01-01T18:30:00Z");
        other.put("name", "Studio 1000 live");
        other.put("category", "Music");
        other.put("venue", "Mumbai");
        other.put("ticketPrice", 121);
        api(201, admin, "POST", "/events", other);
        assertEquals(2, search("").size());
        for (var filter : new String[]{"name=100%25_", "venue=GAL", "category=shop", "maxPrice=120.50",
                "minPrice=121", "dateTo=2099-01-01", "dateFrom=2099-01-02",
                "dateTo=2099-01-01&dateFrom=2099-01-01&minPrice=120.50&maxPrice=120.50&venue=ben"}) {
            assertEquals(1, search(filter).size(), filter);
        }
        assertEquals(0, search("name=100%25&category=music").size());
        assertEquals(0, search("venue=%27%20OR%20true%20--").size());
    }

    private tools.jackson.databind.JsonNode search(String query) {
        return api(200, user, "GET", "/events/search?" + query, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"dateFrom=bad", "minPrice=11&maxPrice=10", "dateTo=2098-01-01&dateFrom=2099-01-01",
            "maxPrice=-1", "minPrice=abc"})
    void rejectsInvalidRanges(String query) {
        api(400, user, "GET", "/events/search?" + query, null);
    }

    @Test
    void excludesStartedEventsAndProhibitsReopening() {
        var path = create("expired", 1);
        jdbc.sql("UPDATE events SET starts_at = now()").update();
        assertTrue(search("").isEmpty());
        assertTrue(api(200, user, "GET", "/events", null).isEmpty());
        api(409, admin, "PUT", path, event("new", 1));
        api(409, admin, "POST", path + "/add-seats", Map.of("seats", 1));
    }

    @Test
    void rejectsInvalidFieldsAndCoercedNumbers() {
        var path = create("art", 5);
        var invalid = event("a!", -1);
        invalid.put("category", " ");
        invalid.put("name", " ");
        invalid.put("venue", "x".repeat(151));
        invalid.put("ticketPrice", 1.001);
        invalid.put("startsAt", "2000-01-01T00:00:00Z");
        assertEquals(7, api(400, admin, "POST", "/events", invalid).get("errors").size());
        for (Object bad : new Object[]{1.0, "2", false, -1, 100001, 99999999999L, null}) {
            var data = event("bad", 1);
            data.put("seatsAvailable", bad);
            api(400, admin, "POST", "/events", data);
            api(400, admin, "POST", path + "/add-seats", java.util.Collections.singletonMap("seats", bad));
        }
        for (Object bad : new Object[]{-1, 1000001, "1", 0.123}) {
            var data = event("bad", 1);
            data.put("ticketPrice", bad);
            api(400, admin, "POST", "/events", data);
        }
        api(400, admin, "DELETE", "/events/bad", null);
        api(400, admin, "POST", path + "/add-seats", Map.of("seats", 0));
    }

    @Test
    void authenticatesReadsAndAuthorizesEveryAdminWrite() {
        var path = create("art", 5);
        api(401, null, "GET", "/events", null);
        api(401, null, "GET", "/events/search", null);
        for (var token : new String[]{null, user}) {
            int status = token == null ? 401 : 403;
            api(status, token, "POST", "/events", event("new", 2));
            api(status, token, "PUT", path, event("new", 5));
            api(status, token, "DELETE", path, null);
            api(status, token, "POST", path + "/add-seats", Map.of("seats", 2));
        }
    }
}
