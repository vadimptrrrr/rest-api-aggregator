package ru.coursework.aggregator.core.source;

import org.junit.jupiter.api.Test;
import ru.coursework.aggregator.core.http.HttpDataClient;
import ru.coursework.aggregator.core.mapper.ApiResponseMapper;

import java.net.URI;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiDataSourceTest {
    @Test
    void buildsEncodedWeatherUriAndMapsResponse() {
        HttpDataClient client = mock(HttpDataClient.class);
        ApiResponseMapper mapper = mock(ApiResponseMapper.class);
        when(client.get(org.mockito.ArgumentMatchers.any(URI.class))).thenReturn("response");
        var source = new OpenMeteoDataSource(client, mapper);

        source.fetchRecords(Map.of("latitude", "35.68", "longitude", "139.76"));

        verify(client).get(URI.create("https://api.open-meteo.com/v1/forecast?latitude=35.68&longitude=139.76&current=temperature_2m%2Crelative_humidity_2m%2Cwind_speed_10m"));
        verify(mapper).mapToRecords(org.mockito.ArgumentMatchers.eq("response"), org.mockito.ArgumentMatchers.contains("latitude=35.68"));
    }

    @Test
    void validatesInputsBeforeMakingRequest() {
        HttpDataClient client = mock(HttpDataClient.class);
        var source = new OpenMeteoDataSource(client, mock(ApiResponseMapper.class));
        assertThrows(IllegalArgumentException.class, () -> source.fetchRecords(Map.of("latitude", "999")));
        org.mockito.Mockito.verifyNoInteractions(client);
    }

    @Test
    void validatesCurrencyAndEarthquakeParameters() {
        var currency = new FrankfurterDataSource(mock(HttpDataClient.class), mock(ApiResponseMapper.class));
        var earthquake = new UsgsEarthquakeDataSource(mock(HttpDataClient.class), mock(ApiResponseMapper.class));
        assertThrows(IllegalArgumentException.class, () -> currency.validateParams(Map.of("base", "US")));
        assertThrows(IllegalArgumentException.class, () -> currency.validateParams(Map.of("amount", "NaN")));
        assertThrows(IllegalArgumentException.class, () -> earthquake.validateParams(Map.of("limit", "0")));
        assertThrows(IllegalArgumentException.class, () -> earthquake.validateParams(Map.of("orderby", "unknown")));
        assertEquals("currency", currency.getSourceName());
        assertEquals("earthquake", earthquake.getSourceName());
    }

    @Test
    void encodesCurrencyAndEarthquakeQueryParametersWithoutNetworkAccess() {
        HttpDataClient client = mock(HttpDataClient.class);
        ApiResponseMapper mapper = mock(ApiResponseMapper.class);
        when(client.get(org.mockito.ArgumentMatchers.any(URI.class))).thenReturn("response");
        FrankfurterDataSource currency = new FrankfurterDataSource(client, mapper);
        UsgsEarthquakeDataSource earthquake = new UsgsEarthquakeDataSource(client, mapper);

        currency.fetchRecords(Map.of("base", "USD", "symbols", "CAD,JPY", "amount", "25"));
        verify(client).get(URI.create("https://api.frankfurter.dev/v1/latest?base=USD&symbols=CAD%2CJPY&amount=25"));

        earthquake.fetchRecords(Map.of("minmagnitude", "5.5", "limit", "2", "orderby", "magnitude"));
        verify(client).get(URI.create("https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&minmagnitude=5.5&limit=2&orderby=magnitude"));
    }
}
