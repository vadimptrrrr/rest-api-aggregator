package ru.coursework.aggregator.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import ru.coursework.aggregator.cli.CliArgsParser;
import ru.coursework.aggregator.cli.CliRunner;
import ru.coursework.aggregator.cli.ConsolePrinter;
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

public final class AppAssembler {

    private AppAssembler() {
    }

    public static CliRunner assembleCliRunner() {
        AggregationService aggregationService = createAggregationService();
        return new CliRunner(
                new CliArgsParser(),
                aggregationService,
                new ConsolePrinter(System.out)
        );
    }

    private static AggregationService createAggregationService() {
        ObjectMapper objectMapper = createObjectMapper();
        HttpDataClient httpDataClient = createHttpDataClient();
        DataSourceRegistry dataSourceRegistry = createDataSourceRegistry(objectMapper, httpDataClient);
        DataStorageFactory storageFactory = createStorageFactory(objectMapper);
        return new AggregationService(dataSourceRegistry, storageFactory);
    }

    private static ObjectMapper createObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private static HttpDataClient createHttpDataClient() {
        HttpClient rawHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        return new JavaNetHttpDataClient(rawHttpClient, Duration.ofSeconds(15));
    }

    private static DataSourceRegistry createDataSourceRegistry(
            ObjectMapper objectMapper,
            HttpDataClient httpDataClient
    ) {
        List<ApiDataSource> sources = List.of(
                new OpenMeteoDataSource(httpDataClient, new WeatherResponseMapper(objectMapper)),
                new FrankfurterDataSource(httpDataClient, new CurrencyResponseMapper(objectMapper)),
                new UsgsEarthquakeDataSource(httpDataClient, new EarthquakeResponseMapper(objectMapper))
        );
        return new DataSourceRegistry(sources);
    }

    private static DataStorageFactory createStorageFactory(ObjectMapper objectMapper) {
        Map<FileFormat, DataStorage> storages = Map.of(
                FileFormat.JSON, new JsonDataStorage(objectMapper),
                FileFormat.CSV, new CsvDataStorage()
        );
        return new DataStorageFactory(storages);
    }
}
