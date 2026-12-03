package ru.coursework.aggregator.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.service.PollingManagementService;
import ru.coursework.aggregator.scheduler.PollingAlreadyRunningException;
import ru.coursework.aggregator.web.dto.PollingStatusResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PollingControllerTest {
    private PollingManagementService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(PollingManagementService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PollingController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void handlesSuccessfulStartStopStatusAndDataRequests() throws Exception {
        when(service.startPolling(any())).thenReturn(new PollingStatusResponse(true, Set.of("weather"), 2, 10));
        when(service.stopPolling()).thenReturn(new PollingStatusResponse(false, Set.of(), 2, 10));
        when(service.getStatus()).thenReturn(new PollingStatusResponse(true, Set.of("weather"), 2, 10));
        when(service.readData("weather")).thenReturn(List.of(new AggregatedRecord(
                "id", "weather", "x=1", Instant.EPOCH, "summary", Map.of("temperature", 18.0))));

        mockMvc.perform(post("/polling/start").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"format\":\"json\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.running").value(true));
        mockMvc.perform(post("/polling/stop"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.running").value(false));
        mockMvc.perform(get("/polling/status"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activeSources[0]").value("weather"));
        mockMvc.perform(get("/data").param("source", "weather"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].sourceName").value("weather"));
    }

    @Test
    void mapsBadParametersDuplicateStartAndMalformedBody() throws Exception {
        doThrow(new IllegalArgumentException("invalid format")).when(service).startPolling(any());
        mockMvc.perform(post("/polling/start").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));

        doThrow(new PollingAlreadyRunningException("already running")).when(service).startPolling(any());
        mockMvc.perform(post("/polling/start").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(post("/polling/start").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownSourceIsBadRequest() throws Exception {
        when(service.readData("unknown")).thenThrow(new IllegalArgumentException("Unknown API source"));
        mockMvc.perform(get("/data").param("source", "unknown"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
    }
}
