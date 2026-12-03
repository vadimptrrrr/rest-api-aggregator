# REST API агрегатор данных

Сервис на Java 17 и Spring Boot, который параллельно опрашивает три открытых API, приводит ответы к общей модели записей и сохраняет результаты в JSON или CSV. Планировщик опроса отделён от сервисов агрегации и хранения. REST-слой предоставляет управление опросом и чтение сохранённых записей.

## Открытые API

| Имя источника | API | Endpoint и параметры |
| --- | --- | --- |
| `weather` | [Open-Meteo Forecast API](https://open-meteo.com/en/docs) | `https://api.open-meteo.com/v1/forecast`; широта, долгота и поля текущей погоды |
| `currency` | [Frankfurter API](https://frankfurter.dev/) | `https://api.frankfurter.dev/v1/latest`; базовая валюта, список валют и сумма |
| `earthquake` | [USGS Earthquake Catalog API](https://earthquake.usgs.gov/fdsnws/event/1/) | `https://earthquake.usgs.gov/fdsnws/event/1/query`; формат GeoJSON, минимальная магнитуда, лимит и сортировка |

Каждый источник проверяет параметры, формирует URL с кодированными значениями и передаёт HTTP-запрос общему `HttpDataClient`. Специализированный mapper преобразует ответ API в объекты `AggregatedRecord` с полями `id`, `sourceName`, `queryParams`, `fetchedAt`, `summary` и `metrics`.

```text
Open-Meteo ─┐                     ┌─ WeatherResponseMapper ─┐
Frankfurter ├─> HttpDataClient ───┼─ CurrencyResponseMapper ├─> AggregatedRecord
USGS ───────┘                     └─ EarthquakeResponseMapper┘         │
                                                                        v
REST controller -> PollingManagementService -> PollingScheduler -> DataStorage
                       │                            │                    │
                       └─ status / read ------------┴--------------------┴─ JSON or CSV
```

## Сборка, запуск и тестирование

Gradle wrapper использует Java 17. По умолчанию приложение запускается на порту `8080`.

```bash
./gradlew check
./gradlew bootRun
```

Чтобы собрать исполняемый JAR-файл приложения:

```bash
./gradlew bootJar
java -jar build/libs/rest-api-aggregator-2.0.0.jar
```

Команда `./gradlew check` запускает модульные тесты и тесты MockMvc, а также проверяет порог покрытия строк JaCoCo в 70%. HTTP-клиент в тестах заменяется mock-объектом, поэтому тесты не обращаются к открытым API. HTML- и XML-отчёты покрытия создаются в `build/reports/jacoco/test/`.

## Конфигурация

Приложение читает секцию `aggregator.polling` из `src/main/resources/application.yml`:

| Ключ | Назначение | Значение по умолчанию |
| --- | --- | --- |
| `n` | Максимальное количество одновременно выполняемых запросов | `2` |
| `t` | Задержка в секундах между опросами каждого набора параметров | `10` |
| `format` | Формат сохранения: `json` или `csv` | `json` |
| `write-mode` | `append` или `overwrite` при запуске сессии опроса | `append` |
| `file-path` | Относительный или абсолютный путь для опроса и `/data` | `data/aggregated_data.json` |
| `sources` | Имена API, сопоставленные со списками наборов параметров; каждый набор становится отдельной периодической задачей | См. YAML |

В версии конфигурации, которая хранится в репозитории, задано по два набора параметров для каждого API. Тело запроса может заменить наборы параметров только указанных источников, а остальные источники продолжат использовать настройки из YAML. Поля `format` и `writeMode` в запросе запуска имеют приоритет над значениями по умолчанию из YAML. Путь к файлу по-прежнему берётся из YAML. Пути с сегментом `..` и конфигурации более чем из 1 000 задач отклоняются.

Пример конфигурации:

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

Поддерживаемые параметры источников:

- `weather`: `latitude`, `longitude`, `current` (если значения не указаны, используются координаты и поля текущей погоды по умолчанию).
- `currency`: `base`, `symbols`, `amount` (по умолчанию используются EUR, USD/GBP/JPY/CHF и 100).
- `earthquake`: `format` (`geojson`), `minmagnitude`, `limit`, `orderby` (`time`, `time-asc`, `magnitude` или `magnitude-asc`).

## REST API

Все ответы имеют формат JSON. Опрос запускается асинхронно: успешный ответ на запуск сообщает состояние сессии и не ждёт ответа внешнего API.

### Запуск опроса

`POST /polling/start`. Тело запроса необязательно; пропущенные поля берутся из YAML. Переданный источник заменяет только настроенные для него наборы параметров.

```bash
curl -X POST http://localhost:8080/polling/start \
  -H 'Content-Type: application/json' \
  -d '{"sources":{"weather":[{"latitude":"40.71","longitude":"-74.01"}]},"format":"json","writeMode":"append"}'
```

Пример ответа `200 OK` (остальные источники из YAML также остаются активными):

```json
{"running":true,"activeSources":["weather","currency","earthquake"],"n":2,"t":10}
```

Неверный формат, режим записи, имя источника, параметры или пустой список задач дают `400 Bad Request`. Если опрос уже выполняется или останавливается, возвращается `409 Conflict`:

```json
{"status":409,"error":"Polling is already running or stopping","timestamp":"2026-12-03T15:04:05Z"}
```

Некорректный JSON также даёт `400 Bad Request`.

### Остановка опроса

`POST /polling/stop` отменяет будущие запланированные запуски и ждёт завершения текущих запросов. Повторный вызов после остановки безопасен.

```bash
curl -X POST http://localhost:8080/polling/stop
```

Пример ответа `200 OK`:

```json
{"running":false,"activeSources":[],"n":2,"t":10}
```

### Состояние опроса

`GET /polling/status` возвращает признак работы планировщика, имена активных источников, ограничение параллелизма и интервал.

```bash
curl http://localhost:8080/polling/status
```

Пример ответа `200 OK`:

```json
{"running":true,"activeSources":["weather","currency","earthquake"],"n":2,"t":10}
```

### Чтение сохранённых данных

`GET /data` возвращает все сохранённые записи. Для фильтрации по известному источнику добавьте `?source=<name>`.

```bash
curl 'http://localhost:8080/data?source=weather'
```

Пример ответа `200 OK`:

```json
[{"id":"a1b2c3","sourceName":"weather","queryParams":"latitude=52.52,longitude=13.41","fetchedAt":"2026-12-03T15:04:05Z","summary":"Weather at (52.52, 13.41) [Europe/Berlin]: 8.1 °C, humidity 70%, wind 5.2 km/h","metrics":{"latitude":52.52,"longitude":13.41,"temperature":8.1,"relative_humidity_pct":70,"wind_speed":5.2}}]
```

Неизвестное значение `source` даёт `400 Bad Request`; если файла ещё нет, возвращается пустой набор данных. Для чтения используется формат, выбранный при последнем успешно запущенном сеансе (или формат из YAML, если запуск ещё не выполнялся).

## Журнал аудита опроса

Файл `logs/polling.log` записывает событие `[START]` перед каждым запросом и событие `[END]` после него. В записи присутствуют миллисекундная временная метка, имя источника, параметры и результат. Возможные результаты: `OK`, `TIMEOUT` или `ERROR: ...`. Остановка отменяет отложенные запуски, позволяет завершить текущие запросы и не даёт им планировать новую работу.

## Отчёт

Отчёт по курсовой работе и снимок покрытия находятся в [`COURSEWORK_REPORT.pdf`](COURSEWORK_REPORT.pdf). В файле `COURSEWORK_BREAKDOWN.md`, который добавлен в `.gitignore`, хранится учебный разбор проекта; он не входит в состав итоговых материалов.
