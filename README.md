# REST API data aggregator

A Java 17 / Spring Boot service that polls three public APIs in parallel, converts their responses to a shared record model, and stores the results as JSON or CSV. The polling scheduler is separate from the aggregation and storage services. The REST layer exposes polling controls and saved records.

## Public APIs

| Source name | API | Endpoint and parameters |
| --- | --- | --- |
| `weather` | [Open-Meteo Forecast API](https://open-meteo.com/en/docs) | `https://api.open-meteo.com/v1/forecast`; latitude, longitude, and current weather fields |
| `currency` | [Frankfurter API](https://frankfurter.dev/) | `https://api.frankfurter.dev/v1/latest`; base currency, symbols, and amount |
| `earthquake` | [USGS Earthquake Catalog](https://earthquake.usgs.gov/fdsnws/event/1/) | `https://earthquake.usgs.gov/fdsnws/event/1/query`; GeoJSON format, minimum magnitude, limit, and order |

Each source validates its parameters, builds an encoded URL, and delegates HTTP to the common `HttpDataClient`. A source-specific mapper translates the response into `AggregatedRecord` objects containing `id`, `sourceName`, `queryParams`, `fetchedAt`, `summary`, and `metrics`.

```text
Open-Meteo ─┐                     ┌─ WeatherResponseMapper ─┐
Frankfurter ├─> HttpDataClient ───┼─ CurrencyResponseMapper ├─> AggregatedRecord
USGS ───────┘                     └─ EarthquakeResponseMapper┘         │
                                                                        v
REST controller -> PollingManagementService -> PollingScheduler -> DataStorage
                       │                            │                    │
                       └─ status / read ------------┴--------------------┴─ JSON or CSV
```

## Build, run, and test

The Gradle wrapper uses Java 17. The application listens on port `8080` by default.

```bash
./gradlew check
./gradlew bootRun
```

To build the executable application JAR:

```bash
./gradlew bootJar
java -jar build/libs/rest-api-aggregator-2.0.0.jar
```

`./gradlew check` runs the unit and MockMvc tests and verifies the JaCoCo line coverage threshold of 70%. Tests mock the HTTP client; they do not contact the public APIs. HTML and XML coverage reports are written to `build/reports/jacoco/test/`.

## Configuration

The application reads `aggregator.polling` from `src/main/resources/application.yml`:

| Key | Meaning | Default |
| --- | --- | --- |
| `n` | Maximum number of concurrent polling requests | `2` |
| `t` | Delay in seconds between polls for each parameter set | `10` |
| `format` | Saved record format: `json` or `csv` | `json` |
| `write-mode` | `append` or `overwrite` when a polling session starts | `append` |
| `file-path` | Relative or absolute destination used by polling and `/data` | `data/aggregated_data.json` |
| `sources` | API names mapped to lists of parameter maps; each map is one recurring polling task | See YAML |

The checked-in YAML configures two parameter sets per API. A request body can override the parameter sets for selected source names while keeping other sources from YAML. `format` and `writeMode` in the start request override their YAML defaults. The file path remains YAML-configured. Paths containing a `..` segment and more than 1,000 total polling tasks are rejected.

Example configuration:

```yaml
aggregator:
  polling:
    n: 2
    t: 10
    format: json
    write-mode: append
    file-path: data/aggregated_data.json
    sources:
      weather:
        - latitude: "52.52"
          longitude: "13.41"
          current: "temperature_2m,relative_humidity_2m,wind_speed_10m"
      currency:
        - base: "EUR"
          symbols: "USD,GBP,JPY"
          amount: "100"
      earthquake:
        - format: "geojson"
          minmagnitude: "4.5"
          limit: "3"
          orderby: "time"
```

Supported source parameters:

- `weather`: `latitude`, `longitude`, `current` (default coordinates and current fields are used when omitted).
- `currency`: `base`, `symbols`, `amount` (defaults to EUR, USD/GBP/JPY/CHF, and 100).
- `earthquake`: `format` (`geojson`), `minmagnitude`, `limit`, `orderby` (`time`, `time-asc`, `magnitude`, or `magnitude-asc`).

## REST API

All responses use JSON. Polling begins asynchronously; the successful start response reports the session state and does not wait for an external API response.

### Start polling

`POST /polling/start`. The body is optional; omitted fields use YAML values. A provided source replaces only that source's configured parameter sets.

```bash
curl -X POST http://localhost:8080/polling/start \
  -H 'Content-Type: application/json' \
  -d '{"sources":{"weather":[{"latitude":"40.71","longitude":"-74.01"}]},"format":"json","writeMode":"append"}'
```

Example `200 OK` response (the other YAML-configured sources remain active):

```json
{"running":true,"activeSources":["weather","currency","earthquake"],"n":2,"t":10}
```

Invalid formats, modes, source names, parameters, or empty task lists return `400 Bad Request`. Starting while polling is running or stopping returns `409 Conflict`:

```json
{"status":409,"error":"Polling is already running or stopping","timestamp":"2026-12-03T15:04:05Z"}
```

Malformed JSON also returns `400 Bad Request`.

### Stop polling

`POST /polling/stop` stops future scheduled runs and waits for in-flight requests to finish. Calling it when already stopped is safe.

```bash
curl -X POST http://localhost:8080/polling/stop
```

Example `200 OK` response:

```json
{"running":false,"activeSources":[],"n":2,"t":10}
```

### Polling status

`GET /polling/status` returns whether the scheduler is running, its active source names, concurrency limit, and interval.

```bash
curl http://localhost:8080/polling/status
```

Example `200 OK` response:

```json
{"running":true,"activeSources":["weather","currency","earthquake"],"n":2,"t":10}
```

### Read saved data

`GET /data` returns all stored records. Add `?source=<name>` to filter by a known source.

```bash
curl 'http://localhost:8080/data?source=weather'
```

Example `200 OK` response:

```json
[{"id":"a1b2c3","sourceName":"weather","queryParams":"latitude=52.52,longitude=13.41","fetchedAt":"2026-12-03T15:04:05Z","summary":"Weather at (52.52, 13.41) [Europe/Berlin]: 8.1 °C, humidity 70%, wind 5.2 km/h","metrics":{"latitude":52.52,"longitude":13.41,"temperature":8.1,"relative_humidity_pct":70,"wind_speed":5.2}}]
```

An unknown `source` returns `400 Bad Request`; an absent file is treated as an empty data set. Stored records are read using the format selected by the last successfully started session (or the YAML default before any session starts).

## Polling audit log

`logs/polling.log` records an `[START]` event before each fetch and an `[END]` event afterward, with millisecond timestamps, source name, parameters, and outcome. Outcomes include `OK`, `TIMEOUT`, or `ERROR: ...`. Stopping cancels delayed polls, lets current requests finish, and prevents them from scheduling further work.

## Report

The coursework report and coverage snapshot are in [`COURSEWORK_REPORT.pdf`](COURSEWORK_REPORT.pdf). A private study breakdown is kept in the ignored `COURSEWORK_BREAKDOWN.md` file and is not part of the deliverables.
