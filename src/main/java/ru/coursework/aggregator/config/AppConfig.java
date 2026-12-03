package ru.coursework.aggregator.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.coursework.aggregator.core.http.HttpDataClient;
import ru.coursework.aggregator.core.http.JavaNetHttpDataClient;
import ru.coursework.aggregator.core.mapper.CurrencyResponseMapper;
import ru.coursework.aggregator.core.mapper.EarthquakeResponseMapper;
import ru.coursework.aggregator.core.mapper.WeatherResponseMapper;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.service.AggregationService;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.core.source.FrankfurterDataSource;
import ru.coursework.aggregator.core.source.OpenMeteoDataSource;
import ru.coursework.aggregator.core.source.UsgsEarthquakeDataSource;
import ru.coursework.aggregator.core.storage.CsvDataStorage;
import ru.coursework.aggregator.core.storage.DataStorage;
import ru.coursework.aggregator.core.storage.DataStorageFactory;
import ru.coursework.aggregator.core.storage.JsonDataStorage;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

@Configuration
public class AppConfig {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Bean
    public HttpDataClient httpDataClient() {
        HttpClient rawHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        return new JavaNetHttpDataClient(rawHttpClient, Duration.ofSeconds(15));
    }

    @Bean
    public DataSourceRegistry dataSourceRegistry(HttpDataClient httpDataClient, ObjectMapper objectMapper) {
        List<ApiDataSource> sources = List.of(
                new OpenMeteoDataSource(httpDataClient, new WeatherResponseMapper(objectMapper)),
                new FrankfurterDataSource(httpDataClient, new CurrencyResponseMapper(objectMapper)),
                new UsgsEarthquakeDataSource(httpDataClient, new EarthquakeResponseMapper(objectMapper))
        );
        return new DataSourceRegistry(sources);
    }

    @Bean
    public DataStorageFactory dataStorageFactory(ObjectMapper objectMapper) {
        Map<FileFormat, DataStorage> storages = Map.of(
                FileFormat.JSON, new JsonDataStorage(objectMapper),
                FileFormat.CSV, new CsvDataStorage(objectMapper)
        );
        return new DataStorageFactory(storages);
    }

    @Bean
    public AggregationService aggregationService(
            DataSourceRegistry dataSourceRegistry,
            DataStorageFactory dataStorageFactory
    ) {
        return new AggregationService(dataSourceRegistry, dataStorageFactory);
    }

    @Bean(destroyMethod = "shutdown")
    public ExecutorService pollingExecutorService(PollingProperties properties) {
        return Executors.newFixedThreadPool(properties.getN());
    }

    @Bean(destroyMethod = "shutdown")
    public ScheduledExecutorService pollingDelayScheduler() {
        return Executors.newSingleThreadScheduledExecutor();
    }
}
