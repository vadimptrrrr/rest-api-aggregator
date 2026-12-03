# Агрегатор данных из открытых REST API (Этап 1)

Консольное однопоточное Java-приложение на базе **Gradle**, которое опрашивает открытые REST API, приводит ответы к единой модели `AggregatedRecord`, сохраняет данные в форматах **JSON** или **CSV** (с поддержкой перезаписи и дозаписи) и читает сохранённые записи (целиком или с фильтрацией по конкретному источнику).

## 1. Выбранные открытые REST API

1. **`weather` — [Open-Meteo Weather Forecast API](https://open-meteo.com/en/docs)**
   - Базовый URL: `https://api.open-meteo.com/v1/forecast`
   - Query-параметры: `latitude`, `longitude`, `current=temperature_2m,relative_humidity_2m,wind_speed_10m`
   - Структура ответа: более 6 корневых полей (`latitude`, `longitude`, `generationtime_ms`, `utc_offset_seconds`, `timezone`, `elevation`) и вложенные объекты `current`, `current_units`.
2. **`currency` — [Frankfurter Exchange Rate API](https://frankfurter.dev/)**
   - Базовый URL: `https://api.frankfurter.dev/v1/latest`
   - Query-параметры: `base`, `symbols`, `amount`
   - Структура ответа: поля `amount`, `base`, `date` и вложенный объект `rates` с котировками валют.
3. **`earthquake` — [USGS Earthquake Catalog API](https://earthquake.usgs.gov/fdsnws/event/1/)**
   - Базовый URL: `https://earthquake.usgs.gov/fdsnws/event/1/query`
   - Query-параметры: `format=geojson`, `minmagnitude`, `limit`, `orderby`
   - Структура ответа: корневой объект GeoJSON `FeatureCollection` с вложенным объектом `metadata` и массивом `features` (внутри каждого элемента вложенные объекты `properties` и `geometry`).

## 2. Сборка проекта (Gradle)

Требуется **Java 17+**. Gradle Wrapper уже включён в проект, поэтому отдельно устанавливать Gradle не нужно:

```bash
./gradlew clean build
```

В Windows запусти `gradlew.bat clean build`.

После сборки создаётся исполняемый архив `build/libs/rest-api-aggregator-1.0.0.jar`.

## 3. Примеры запуска из командной строки

### Опрос всех трёх API и сохранение в новый JSON-файл
```bash
java -jar build/libs/rest-api-aggregator-1.0.0.jar \
  --command=poll \
  --sources=weather,currency,earthquake \
  --format=json \
  --mode=overwrite \
  --file=data.json
```

### Дозапись данных в существующий CSV-файл с пользовательскими query-параметрами
```bash
java -jar build/libs/rest-api-aggregator-1.0.0.jar \
  --command=poll \
  --sources=weather,currency \
  --param="weather:latitude=35.68;longitude=139.76" \
  --param="currency:base=USD;symbols=EUR,GBP,JPY;amount=50" \
  --format=csv \
  --mode=append \
  --file=data.csv
```

### Чтение всех записей из файла
```bash
java -jar build/libs/rest-api-aggregator-1.0.0.jar \
  --command=read \
  --format=json \
  --file=data.json
```

### Чтение записей только по конкретному API (`weather`)
```bash
java -jar build/libs/rest-api-aggregator-1.0.0.jar \
  --command=read \
  --format=json \
  --file=data.json \
  --source=weather
```
