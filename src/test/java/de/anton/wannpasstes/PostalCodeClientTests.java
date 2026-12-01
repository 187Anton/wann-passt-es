package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Postal codes are resolved to place-level start locations. */
class PostalCodeClientTests {

    private static final String BERLIN = """
            {
              "country": "Germany",
              "post code": "10115",
              "places": [{"place name": "Berlin", "longitude": "13.3922",
                          "latitude": "52.532", "state": "Berlin"}]
            }
            """;

    private PostalCodeClient client(MockRestServiceServer[] server) {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.zippopotam.us");
        server[0] = MockRestServiceServer.bindTo(builder).build();
        return new PostalCodeClient(builder.build());
    }

    @Test
    void resolvesAGermanPostalCode() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        PostalCodeClient client = client(server);

        server[0].expect(requestTo("https://api.zippopotam.us/de/10115"))
                .andRespond(withSuccess(BERLIN, MediaType.APPLICATION_JSON));

        Optional<PostalCodeClient.StartPlace> place = client.lookup("10115");

        assertTrue(place.isPresent());
        assertEquals("Berlin", place.get().name());
        assertEquals(52.532, place.get().latitude());
        assertEquals("Europe/Berlin", place.get().timezone());
        server[0].verify();
    }

    @Test
    void triesAustriaThenSwitzerlandForFourDigits() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        PostalCodeClient client = client(server);

        server[0].expect(requestTo("https://api.zippopotam.us/at/8001"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server[0].expect(requestTo("https://api.zippopotam.us/ch/8001"))
                .andRespond(withSuccess("""
                        {"country": "Switzerland", "places": [
                          {"place name": "Zürich", "longitude": "8.5411",
                           "latitude": "47.3667", "state": "Zürich"}]}
                        """, MediaType.APPLICATION_JSON));

        Optional<PostalCodeClient.StartPlace> place = client.lookup("8001");

        assertTrue(place.isPresent());
        assertEquals("Zürich", place.get().name());
        assertEquals("Europe/Zurich", place.get().timezone());
        server[0].verify();
    }

    @Test
    void returnsEmptyForUnknownPostalCode() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        PostalCodeClient client = client(server);

        server[0].expect(requestTo("https://api.zippopotam.us/de/99999"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertTrue(client.lookup("99999").isEmpty());
        server[0].verify();
    }

    @Test
    void ignoresTextThatIsNotAPostalCode() {
        MockRestServiceServer[] server = new MockRestServiceServer[1];
        PostalCodeClient client = client(server);

        assertTrue(client.lookup("Potsdam").isEmpty());
        assertTrue(client.lookup("123456").isEmpty());
        server[0].verify();
    }
}
