package ru.coursework.aggregator.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.stream.Collectors;

@Component
public class PollingAuditLogger {
    private static final Logger auditLog = LoggerFactory.getLogger("POLL_AUDIT");

    public void logStart(String sourceName, Map<String, String> params) {
        auditLog.info("[START] {} {}", sourceName, formatParams(params));
    }

    public void logEnd(String sourceName, Map<String, String> params, String result) {
        auditLog.info("[END] {} {} {}", sourceName, formatParams(params), result);
    }

    public String formatParams(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return "default";
        }
        return params.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(","));
    }
}
