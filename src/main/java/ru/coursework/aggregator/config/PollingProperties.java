package ru.coursework.aggregator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ConfigurationProperties(prefix = "aggregator.polling")
public class PollingProperties {
    public static final int MAX_TASK_COUNT = 1000;

    private int n = 2;
    private long t = 10;
    private String format = "json";
    private String writeMode = "append";
    private String filePath = "data/aggregated_data.json";
    private Map<String, List<Map<String, String>>> sources = new LinkedHashMap<>();

    public int getN() {
        return n;
    }

    public void setN(int n) {
        if (n <= 0) {
            throw new IllegalArgumentException("Polling concurrency 'n' must be positive");
        }
        this.n = n;
    }

    public long getT() {
        return t;
    }

    public void setT(long t) {
        if (t <= 0) {
            throw new IllegalArgumentException("Polling interval 't' must be positive");
        }
        this.t = t;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public String getWriteMode() {
        return writeMode;
    }

    public void setWriteMode(String writeMode) {
        this.writeMode = writeMode;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public Map<String, List<Map<String, String>>> getSources() {
        return sources;
    }

    public void setSources(Map<String, List<Map<String, String>>> sources) {
        this.sources = sources == null ? new LinkedHashMap<>() : sources;
    }
}
