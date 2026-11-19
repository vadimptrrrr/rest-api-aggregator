package ru.coursework.aggregator.core.http;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;

public class JavaNetHttpDataClient implements HttpDataClient {
    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public JavaNetHttpDataClient(HttpClient httpClient, Duration requestTimeout) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
    }

    @Override
    public String get(URI uri) {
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
                throw new HttpClientException("HTTP error " + statusCode + " when calling " + uri);
            }
            return response.body();
        } catch (IOException e) {
            throw new HttpClientException("I/O error during HTTP request to " + uri, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HttpClientException("HTTP request interrupted for " + uri, e);
        }
    }
}
