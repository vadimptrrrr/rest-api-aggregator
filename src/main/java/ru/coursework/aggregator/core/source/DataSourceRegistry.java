package ru.coursework.aggregator.core.source;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class DataSourceRegistry {
    private final Map<String, ApiDataSource> sourcesByName;

    public DataSourceRegistry(List<ApiDataSource> dataSources) {
        Objects.requireNonNull(dataSources, "dataSources list must not be null");
        Map<String, ApiDataSource> map = new LinkedHashMap<>();
        for (ApiDataSource source : dataSources) {
            String key = source.getSourceName().trim().toLowerCase();
            map.put(key, source);
        }
        this.sourcesByName = Collections.unmodifiableMap(map);
    }

    public ApiDataSource getSource(String sourceName) {
        if (sourceName == null || sourceName.isBlank()) {
            throw new IllegalArgumentException("API source name must not be empty");
        }
        String key = sourceName.trim().toLowerCase();
        ApiDataSource source = sourcesByName.get(key);
        if (source == null) {
            throw new IllegalArgumentException(
                    "Unknown API source: '" + sourceName + "'. Available sources: " + sourcesByName.keySet()
            );
        }
        return source;
    }

    public Set<String> getAvailableSourceNames() {
        return sourcesByName.keySet();
    }
}
