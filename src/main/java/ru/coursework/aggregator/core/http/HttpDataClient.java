package ru.coursework.aggregator.core.http;

import java.net.URI;

public interface HttpDataClient {
    String get(URI uri);
}
