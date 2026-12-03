package ru.coursework.aggregator.core.mapper;

import org.junit.jupiter.api.Test;
import ru.coursework.aggregator.TestSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ResponseMapperTest {
    @Test
    void mapsWeatherResponse() {
        var records = new WeatherResponseMapper(TestSupport.objectMapper()).mapToRecords("""
                {"latitude":52.5,"longitude":13.4,"timezone":"Europe/Berlin","current_units":{"temperature_2m":"°C","wind_speed_10m":"km/h"},"current":{"temperature_2m":18.2,"relative_humidity_2m":60,"wind_speed_10m":4.5,"time":"2025-01-01T12:00"}}
                """, "latitude=52.5");

        assertEquals(1, records.size());
        assertEquals("weather", records.get(0).sourceName());
        assertEquals(18.2, records.get(0).metrics().get("temperature"));
        assertEquals("latitude=52.5", records.get(0).queryParams());
    }

    @Test
    void rejectsWeatherResponseWithoutCurrentObject() {
        assertThrows(IllegalArgumentException.class,
                () -> new WeatherResponseMapper(TestSupport.objectMapper()).mapToRecords("{}", ""));
    }

    @Test
    void mapsCurrencyRatesAndRejectsEmptyRates() {
        var mapper = new CurrencyResponseMapper(TestSupport.objectMapper());
        var records = mapper.mapToRecords("""
                {"amount":2,"base":"USD","date":"2025-01-01","rates":{"EUR":0.95,"JPY":150.1}}
                """, "base=USD");

        assertEquals(2.0, records.get(0).metrics().get("amount"));
        assertEquals(0.95, records.get(0).metrics().get("rate_EUR"));
        assertThrows(IllegalArgumentException.class, () -> mapper.mapToRecords("{\"rates\":{}}", ""));
    }

    @Test
    void mapsEarthquakeFeaturesAndEmptyFeed() {
        var mapper = new EarthquakeResponseMapper(TestSupport.objectMapper());
        var records = mapper.mapToRecords("""
                {"metadata":{"title":"Recent earthquakes","count":1},"features":[{"id":"event-1","properties":{"mag":5.1,"place":"Alaska","time":1735689600000,"status":"reviewed","tsunami":0},"geometry":{"coordinates":[-150.0,60.0,12.0]}}]}
                """, "limit=1");
        assertEquals("event-1", records.get(0).metrics().get("event_id"));
        assertEquals(-150.0, records.get(0).metrics().get("longitude"));

        var empty = mapper.mapToRecords("{\"metadata\":{},\"features\":[]}", "");
        assertEquals(1, empty.size());
        assertEquals(0, empty.get(0).metrics().get("count"));
        assertThrows(IllegalArgumentException.class, () -> mapper.mapToRecords("{}", ""));
    }
}
