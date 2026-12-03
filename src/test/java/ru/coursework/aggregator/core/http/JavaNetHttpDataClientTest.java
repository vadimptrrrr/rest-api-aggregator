package ru.coursework.aggregator.core.http;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JavaNetHttpDataClientTest {
    @Test
    void returnsSuccessfulBodyAndRejectsErrorStatus() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> response = response(200, "ok");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        var dataClient = new JavaNetHttpDataClient(client, Duration.ofSeconds(1));
        assertEquals("ok", dataClient.get(URI.create("https://example.test/data")));

        HttpResponse<String> errorResponse = response(503, "down");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(errorResponse);
        assertThrows(HttpClientException.class,
                () -> dataClient.get(URI.create("https://example.test/data")));
    }

    @Test
    void wrapsIoAndInterruptionsAndRejectsUnsupportedSchemes() throws Exception {
        HttpClient client = mock(HttpClient.class);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new IOException("offline"));
        var dataClient = new JavaNetHttpDataClient(client, Duration.ofSeconds(1));
        assertThrows(HttpClientException.class,
                () -> dataClient.get(URI.create("https://example.test/data")));
        assertThrows(IllegalArgumentException.class,
                () -> dataClient.get(URI.create("file:///etc/passwd")));

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new InterruptedException());
        assertThrows(HttpClientException.class,
                () -> dataClient.get(URI.create("https://example.test/data")));
        Thread.interrupted();
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }
}
