package ru.coursework.aggregator.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.service.PollingManagementService;
import ru.coursework.aggregator.web.dto.PollingStatusResponse;
import ru.coursework.aggregator.web.dto.StartPollingRequest;

import java.util.List;
import java.util.Objects;

@RestController
public class PollingController {
    private final PollingManagementService pollingManagementService;

    public PollingController(PollingManagementService pollingManagementService) {
        this.pollingManagementService = Objects.requireNonNull(
                pollingManagementService,
                "pollingManagementService must not be null"
        );
    }

    @PostMapping("/polling/start")
    public ResponseEntity<PollingStatusResponse> startPolling(
            @RequestBody(required = false) StartPollingRequest request
    ) {
        return ResponseEntity.ok(pollingManagementService.startPolling(request));
    }

    @PostMapping("/polling/stop")
    public ResponseEntity<PollingStatusResponse> stopPolling() {
        return ResponseEntity.ok(pollingManagementService.stopPolling());
    }

    @GetMapping("/polling/status")
    public ResponseEntity<PollingStatusResponse> getStatus() {
        return ResponseEntity.ok(pollingManagementService.getStatus());
    }

    @GetMapping("/data")
    public ResponseEntity<List<AggregatedRecord>> getData(
            @RequestParam(name = "source", required = false) String source
    ) {
        return ResponseEntity.ok(pollingManagementService.readData(source));
    }
}
