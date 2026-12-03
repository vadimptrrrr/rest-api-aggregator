package ru.coursework.aggregator.core.http;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;

public class JavaNetHttpDataClient implements HttpDataClient {
    private static final Logger log = LoggerFactory.getLogger(JavaNetHttpDataClient.class);

    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public JavaNetHttpDataClient(HttpClient httpClient, Duration requestTimeout) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
    }

    @Override
    public String get(URI uri) {
        Objects.requireNonNull(uri, "uri must not be null");
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Unsupported URI scheme: " + scheme + ". Only http and https are allowed");
        }
        log.debug("Sending GET request to {}", uri);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(requestTimeout)
                .header("Accept", "application/json")
                .header("User-Agent", "CourseworkRestAggregator/1.0")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                log.error("HTTP error {} from {}", statusCode, uri);
                throw new HttpClientException("HTTP error " + statusCode + " when calling " + uri);
            }
            log.debug("Received HTTP {} from {}", statusCode, uri);
            return response.body();
        } catch (IOException e) {
            log.error("I/O error calling {}: {}", uri, e.getMessage());
            throw new HttpClientException("I/O error during HTTP request to " + uri, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("HTTP request interrupted for {}", uri);
            throw new HttpClientException("HTTP request interrupted for " + uri, e);
        }
    }
}
