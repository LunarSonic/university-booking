# University Booking

![Java](https://img.shields.io/badge/Java-22-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-DC382D?logo=redis&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?logo=postgresql&logoColor=white)
![Firestore](https://img.shields.io/badge/Firestore-FFCA28?logo=firebase&logoColor=black)
![ScyllaDB](https://img.shields.io/badge/ScyllaDB-6CD5E9?logo=scylladb&logoColor=black)
![JanusGraph](https://img.shields.io/badge/JanusGraph-1.2-blue)
![Gradle](https://img.shields.io/badge/Gradle-02303A?logo=gradle&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white)

REST API для управления заявками на бронирование университетских услуг и ресурсов.

# Лабораторная работа №1

## Задание

| Параметр           | Значение                    |
|--------------------|-----------------------------|
| Основной объект    | Заявка                      |
| Роль               | Администратор               |
| Сценарий           | Создание и обработка заявки |
| Хранилище          | PostgreSQL + Redis          |
| Временное хранение | Временная корзина (TTL)     |
| Кэширование        | Список доступных услуг      |
| Атомарный механизм | Rate limiter для REST API   |
| Исследование       | Потеря временных ключей     |

## Архитектура хранения

| Данные                            | Хранилище  | Назначение                                    |
|-----------------------------------|------------|-----------------------------------------------|
| Заявки (BookingRequest)           | PostgreSQL | Постоянное хранение с ACID-гарантиями         |
| Каталог услуг (UniversityService) | PostgreSQL | Справочник услуг, инициализируется при старте |
| Временная корзина (BasketItem)    | Redis      | Хранение с автоматическим TTL                 |
| Кэш каталога услуг                | Redis      | Кэширование данных (TTL по умолчанию 60 с)    |
| Rate limiter                      | Redis      | Атомарный счётчик запросов                    |

## Основной сценарий

1. Пользователь создаёт заявку — `POST /bookings`
2. Администратор смотрит новые заявки — `GET /bookings?status=NEW`
3. Обрабатывает заявку — `PATCH /bookings/{id}?status=APPROVED`

Заявку можно оформить через временную корзину: посмотреть каталог услуг (`GET /services`), добавить в корзину (`POST /basket`) и оформить (`POST /basket/{id}/checkout`). Если корзина не оформлена в течение TTL — удаляется автоматически.

## API

### Заявки (`/bookings`)

| Метод    | URL                      | Описание                 | Тело запроса            |
|----------|--------------------------|--------------------------|-------------------------|
| `POST`   | `/bookings`              | Создать заявку           | `BookingDto`            |
| `GET`    | `/bookings?status=`      | Список заявок по статусу | —                       |
| `GET`    | `/bookings/{id}`         | Получить заявку по ID    | —                       |
| `PATCH`  | `/bookings/{id}?status=` | Изменить статус заявки   | query-параметр `status` |
| `DELETE` | `/bookings/{id}`         | Удалить заявку           | —                       |

Статусы заявки: `NEW`, `APPROVED`, `REJECTED`.

```bash
curl -X POST http://localhost:8080/bookings \
  -H "Content-Type: application/json" \
  -d '{"userId": 1, "serviceId": 1, "room": 305, "bookingDate": "2026-12-01T10:00:00"}'

curl "http://localhost:8080/bookings?status=NEW"

curl -X PATCH "http://localhost:8080/bookings/1?status=APPROVED"
```

### Временная корзина (`/basket`)

| Метод    | URL                     | Описание                      |
|----------|-------------------------|-------------------------------|
| `POST`   | `/basket`               | Добавить элемент в корзину    |
| `GET`    | `/basket/user/{userId}` | Получить корзину пользователя |
| `POST`   | `/basket/{id}/checkout` | Оформить элемент в заявку     |
| `DELETE` | `/basket/{id}`          | Удалить элемент из корзины    |

```bash
curl -X POST http://localhost:8080/basket \
  -H "Content-Type: application/json" \
  -d '{"userId": 1, "serviceId": 2, "room": 210, "bookingDate": "2026-12-01T14:00:00"}'

curl -X POST http://localhost:8080/basket/1/checkout
```

При оформлении из элемента корзины создаётся заявка со статусом `NEW`, ключ корзины удаляется. Если TTL истёк — возвращается `404`.

### Каталог услуг (`/services`)

| Метод  | URL         | Описание                                         |
|--------|-------------|--------------------------------------------------|
| `GET`  | `/services` | Список услуг (кэшируется, TTL 60 с по умолчанию) |

Первый вызов загружает данные из PostgreSQL. Последующие отдаются мгновенно из кэша.

### Rate Limiter

На все эндпоинты действует ограничение: 30 запросов в минуту с одного IP. При превышении возвращается `429 Too Many Requests`.

## Ключи в Redis

| Вид ключа                    | Тип Redis | Назначение                                        |
|------------------------------|-----------|---------------------------------------------------|
| `BasketItem:sequence`        | String    | Счётчик для автоинкремента ID корзины             |
| `BasketItem`                 | Set       | Множество всех ID корзины                         |
| `BasketItem:{id}`            | Hash      | Элемент временной корзины                         |
| `BasketItem:{id}:idx`        | Set       | Служебный: список индексов элемента               |
| `BasketItem:userId:{userId}` | Set       | Вторичный индекс: ID элементов корзины по userId  |
| `rate_limiter:{ip}`          | String    | Счётчик запросов для rate limiter                 |
| `services::SimpleKey []`     | String    | Кэш списка услуг                                  |

---

# Лабораторная работа №2

## Задание

| Параметр              | Значение                                                |
|-----------------------|---------------------------------------------------------|
| Система               | Firestore                                               |
| Вложенные данные      | Дополнительные характеристики заявки (`BookingDetails`) |
| Связанная коллекция   | Справочник услуг (`services`)                           |
| Индексируемый запрос  | Поиск по статусу и дате создания                        |
| Аналитический запрос  | Количество изменений статусов по временным интервалам   |
| Изменение структуры   | Преобразование строкового статуса во вложенный объект   |

Основные объекты перенесены из PostgreSQL в Firestore. CRUD API и Redis-хранилище сохранены без изменений.

## Что реализовано

| Компонент                  | Описание                                                                                                  |
|----------------------------|-----------------------------------------------------------------------------------------------------------|
| `FirestoreConfig`          | Подключение к Firestore: эмулятор через `FIRESTORE_EMULATOR_HOST` или облако через credentials            |
| Модели                     | `BookingDocument`, `BookingStatusDocument`, `BookingDetails`, `UniversityServiceDocument`, `ServiceUsage` |
| Интерфейсы                 | `BookingStore`, `UniversityServiceStore`                                                                  |
| Firestore-реализации       | `FirestoreBookingStore`, `FirestoreUniversityServiceStore`                                                |
| `BookingMapper`            | Преобразование `BookingDocument` ↔ `BookingDto`                                                           |
| `BookingService`           | Создание и удаление заявок через Firestore-транзакцию с обновлением счётчика услуги                       |
| `BasketService`            | Использует `UniversityServiceStore` вместо JPA                                                            |
| `UniversityCatalogService` | Читает каталог из Firestore, кэширует в Redis                                                             |
| `DataInitializer`          | Заполняет коллекцию `services` при старте (отключён в профиле `migration`)                                |
| `MigrationRunner`          | Перенос данных PostgreSQL → Firestore (профиль `migration`)                                               |
| `SchemaV1ToV2Migrator`     | Преобразование строкового статуса во вложенный объект                                                     |

## Структура документа заявки

**v1** — после переноса из PostgreSQL:
```json
{
  "id": 1,
  "userId": 1,
  "serviceId": 2,
  "room": 305,
  "statusCode": "APPROVED",
  "status": null,
  "schemaVersion": 1
}
```

**v2** — после миграции схемы:
```json
{
  "id": 1,
  "userId": 1,
  "serviceId": 2,
  "room": 305,
  "statusCode": null,
  "status": { "code": "APPROVED", "changedAt": null },
  "details": { "participants": 20, "needsProjector": true, "comment": "..." },
  "schemaVersion": 2
}
```

## Коллекции Firestore

| Коллекция              | Назначение                                               |
|------------------------|----------------------------------------------------------|
| `bookings`             | Основные заявки                                          |
| `services`             | Справочник университетских услуг                         |
| `counters/bookings`    | Атомарный счётчик для автоинкремента ID заявок           |
| `checkouts/{basketId}` | Маркеры идемпотентности для оформления корзины           |
| `bookingChangeDaily`   | Агрегат изменений статусов заявок по дням (аналитика)    |

## Транзакционные обновления

При создании заявки Firestore-транзакция атомарно:
1. Сохраняет документ в коллекции `bookings`
2. Увеличивает `usage.bookingsCount` связанной услуги в `services`

При удалении — уменьшает счётчик (минимум 0). Оформление корзины идемпотентно: повторный вызов `POST /basket/{id}/checkout` возвращает ту же заявку.

## Новые эндпоинты

### Поиск заявок с курсорной пагинацией

| Метод    | URL                         | Описание                              |
|----------|-----------------------------|---------------------------------------|
| `GET`    | `/bookings/search`          | Поиск заявок с фильтрами и пагинацией |
| `PATCH`  | `/bookings/{id}/details`    | Обновить детали заявки                |
| `PATCH`  | `/bookings/{id}/assignment` | Переназначить заявку на услугу        |

Параметры `/bookings/search`:

| Параметр         | Тип     | Описание                                      |
|------------------|---------|-----------------------------------------------|
| `status`         | String  | Статус заявки (`NEW`, `APPROVED`, `REJECTED`) |
| `userId`         | Long    | Фильтр по пользователю                        |
| `serviceId`      | Long    | Фильтр по услуге                              |
| `needsProjector` | Boolean | Фильтр по наличию проектора                   |
| `createdFrom`    | Instant | Начало диапазона дат создания                 |
| `createdTo`      | Instant | Конец диапазона дат создания                  |
| `cursor`         | String  | Непрозрачный курсор для следующей страницы    |
| `limit`          | int     | Размер страницы (1–100, по умолчанию 20)      |
| `direction`      | String  | `ASC` или `DESC` по дате создания             |

Ответ содержит поле `nextCursor` — если оно заполнено, есть следующая страница.

```bash
curl "http://localhost:8080/bookings/search?status=NEW&needsProjector=true&limit=5"
```

### Аналитика

| Метод | URL                                                   | Описание                                |
|-------|-------------------------------------------------------|-----------------------------------------|
| `GET` | `/analytics/booking-changes?from=&to=&interval=day`   | Количество изменений статусов по дням   |

```bash
curl "http://localhost:8080/analytics/booking-changes?from=2026-11-01&to=2026-11-05&interval=day"
```

### Управление услугами

| Метод   | URL              | Описание        |
|---------|------------------|-----------------|
| `PATCH` | `/services/{id}` | Обновить услугу |

```bash
curl -X PATCH http://localhost:8080/services/2 \
  -H "Content-Type: application/json" \
  -d '{"name": "Аудитория 305", "description": "Обновлённое описание", "active": true}'
```

## Индексы и правила Firestore

Составные индексы описаны в `firestore.indexes.json` и покрывают все комбинации фильтров поиска. Правила безопасности описаны в `firestore.rules`.

## Миграция PostgreSQL → Firestore

Переносит данные из PostgreSQL в Firestore, затем обновляет схему документов с v1 на v2. Миграция идемпотентна: повторный запуск не перезаписывает уже перенесённые документы.

```bash
cp .env.example .env
./backend/scripts/migrate.sh
```

Просмотр данных в эмуляторе:
```bash
curl "http://localhost:8079/v1/projects/university-booking-demo/databases/(default)/documents/bookings"
curl "http://localhost:8079/v1/projects/university-booking-demo/databases/(default)/documents/services"
```

Очистка Firestore:
```bash
curl -X DELETE "http://localhost:8079/emulator/v1/projects/university-booking-demo/databases/(default)/documents"
```

---

# Лабораторная работа №3

## Задание

| Параметр                  | Значение                                              |
|---------------------------|-------------------------------------------------------|
| Система хранения          | ScyllaDB (wide-column)                                |
| Хранимые события          | События выполнения бизнес-операций                    |
| Обязательный запрос       | События с заданным результатом за период              |
| Размер временного бакета  | Один день (UTC)                                       |
| Сценарий согласованности  | Запись с ONE, чтение с QUORUM                         |
| Эксперимент с отказом     | Остановка одного узла-реплики                         |
| Исследуемый механизм      | Образование и удаление tombstones                     |

## Что реализовано

| Компонент                | Описание                                                                                 |
|--------------------------|------------------------------------------------------------------------------------------|
| `ScyllaConfig`           | Подключение к кластеру, создание keyspace и таблиц при старте (`CREATE IF NOT EXISTS`)   |
| `EventRecord`            | Модель события: `eventId`, `occurredAt`, `operation`, `result`, `bookingId`, `errorCode` |
| `EventJournalRepository` | Prepared statements, запись `ONE`, чтение `QUORUM`, retry ×3 при сбое записи             |
| `EventJournalService`    | Async-запись через виртуальный поток; пагинация по дням от новых к старым                |
| `EventCursor`            | Версионированный Base64-курсор: `"1\|day_utc\|hex_paging_state"`                         |
| `EventController`        | Три REST-эндпоинта для чтения журнала событий                                            |
| `BookingService`         | Записывает `CREATE_BOOKING` и `UPDATE_STATUS` после подтверждения Firestore              |
| `BasketService`          | Записывает `CHECKOUT`; идемпотентный повтор оформления события не создаёт                |
| `scylla-schema.cql`      | CQL-схема с обоснованием ключей                                                          |
| `docker-compose.yml`     | Кластер из 3 узлов ScyllaDB с healthcheck через `cqlsh`                                  |

## Таблицы ScyllaDB

Три денормализованные таблицы под три запроса.

| Запрос                                | Таблица                   | Partition key           |
|---------------------------------------|---------------------------|-------------------------|
| По результату операции (обязательный) | `events_by_result_day`    | `(result, day_utc)`     |
| По типу операции                      | `events_by_operation_day` | `(operation, day_utc)`  |
| По заявке                             | `events_by_booking_day`   | `(booking_id, day_utc)` |

Во всех таблицах clustering columns: `occurred_at DESC, event_id DESC`.

**Обоснование ключей:**
- Partition key объединяет фильтр запроса со суточным бакетом UTC — данные за один день и одно значение фильтра попадают в одну партицию и читаются без `ALLOW FILTERING`.
- Суточный бакет ограничивает размер партиции: максимум 86 400 событий в сутки на значение фильтра.
- `occurred_at DESC` — порядок от новых к старым, нужный для пагинации.
- `event_id DESC` — детерминированный порядок при совпадении метки времени.

## Поля события

| Поле          | Тип       | Описание                                            |
|---------------|-----------|-----------------------------------------------------|
| `event_id`    | UUID      | Уникальный идентификатор (v4)                       |
| `occurred_at` | timestamp | Момент события (UTC)                                |
| `operation`   | text      | `CREATE_BOOKING`, `UPDATE_STATUS`, `CHECKOUT`       |
| `result`      | text      | `SUCCESS`, `REJECTED`                               |
| `booking_id`  | bigint    | ID заявки (null для некоторых отклонённых операций) |
| `error_code`  | text      | Класс исключения для `REJECTED`-событий             |

Успешная смена статуса заявки на `REJECTED` имеет `result = SUCCESS`: результатом события является успех операции смены статуса, а не финальный статус заявки.

## Согласованность

| Операция          | Уровень   | Смысл                                                         |
|-------------------|-----------|---------------------------------------------------------------|
| Запись в журнал   | `ONE`     | Достаточно подтверждения одной реплики — минимальная задержка |
| Чтение из журнала | `QUORUM`  | Нужны 2 из 3 реплик — гарантирует видимость последней записи  |

При RF=3 и QUORUM чтение всегда успешно, если доступны хотя бы 2 узла. Пересечение реплик записи (ONE=1) и чтения (QUORUM=2) гарантировано при RF=3 (1+2>3).

## API журнала событий

| Метод   | URL                    | Описание                                                      |
|---------|------------------------|---------------------------------------------------------------|
| `GET`   | `/events/by-result`    | Обязательный запрос: события с заданным результатом за период |
| `GET`   | `/events/by-operation` | События по типу операции за период                            |
| `GET`   | `/events/by-booking`   | События конкретной заявки за период                           |

**Общие параметры:**

| Параметр   | Тип                | Описание                                  |
|------------|--------------------|-------------------------------------------|
| `from`     | Instant (ISO 8601) | Начало диапазона (обязательный)           |
| `to`       | Instant (ISO 8601) | Конец диапазона (обязательный)            |
| `limit`    | int                | Размер страницы (1–500, по умолчанию 20)  |
| `cursor`   | String             | Непрозрачный курсор из предыдущего ответа |

**Уникальные параметры:**

| Эндпоинт        | Параметр    | Значения                                      |
|-----------------|-------------|-----------------------------------------------|
| `/by-result`    | `result`    | `SUCCESS`, `REJECTED`                         |
| `/by-operation` | `operation` | `CREATE_BOOKING`, `UPDATE_STATUS`, `CHECKOUT` |
| `/by-booking`   | `bookingId` | long                                          |

```bash
curl "http://localhost:8080/events/by-result?result=SUCCESS&from=2026-11-17T00:00:00Z&to=2026-11-17T23:59:59Z&limit=20"
curl "http://localhost:8080/events/by-operation?operation=CREATE_BOOKING&from=2026-11-17T00:00:00Z&to=2026-11-17T23:59:59Z"
curl "http://localhost:8080/events/by-booking?bookingId=1&from=2026-11-01T00:00:00Z&to=2026-11-30T23:59:59Z"
```

## Пагинация

Страницы обходят дни от `to` до `from` (от новых к старым). Курсор кодирует: (день UTC, paging state внутри дня). При исчерпании дня автоматически переходит к предыдущему.

## Кластер ScyllaDB

Три узла в одном датацентре `datacenter1`, keyspace `university_events` с `NetworkTopologyStrategy RF=3`.

```bash
docker exec scylla1 nodetool status
```

| Порт хоста   | Контейнер   | Назначение                                       |
|--------------|-------------|--------------------------------------------------|
| 9042         | scylla1     | CQL-порт seed-узла (контактная точка приложения) |
| 9043         | scylla2     | CQL-порт для прямых экспериментов                |
| 9044         | scylla3     | CQL-порт для прямых экспериментов                |
| 10000        | scylla1     | REST API для nodetool                            |

## Эксперименты

### Эксперимент с отказом узла и согласованностью

Сравнивает доступность и задержку в трёх фазах: все 3 узла работают → scylla3 остановлен → scylla3 возвращён.

```bash
./backend/scripts/scylla-consistency-experiment.sh
# Результаты: results/consistency/results.csv
```

При RF=3 и QUORUM достаточно 2 реплик — чтение и запись продолжают работать при остановке одного узла.

### Исследование tombstones

```bash
./backend/scripts/scylla-tombstone-experiment.sh
```

Шаги: вставка 100 строк → flush → удаление 40 строк → flush → `scylla sstable dump-data` (видны маркеры `partition_tombstone`) → ожидание `gc_grace_seconds=60` → compaction → tombstones физически удалены.

Tombstones необходимы при RF>1: узлы, которые не получили DELETE, при восстановлении должны узнать, что строка удалена — иначе они вернут её обратно (read repair).

### Нагрузочное тестирование

```bash
./backend/scripts/scylla-load-test.sh
# Результаты: results/loadtest/summary.csv
```

Прогрев 10 с, затем замеры по 30 с при параллелизме 1, 5, 10, 20, 50. Фиксирует throughput (rps), среднюю задержку и p95 отдельно для записи и чтения.

---


# Лабораторная работа №4 — JanusGraph

## Задание

| Параметр                          | Значение                                                            |
|-----------------------------------|---------------------------------------------------------------------|
| Графовая СУБД                     | JanusGraph 1.2 (Gremlin / TinkerPop)                               |
| Сценарий графового расширения     | Зависимости и предварительные условия между услугами (`requires`)   |
| Обязательный обход                | Поиск циклов ограниченной длины в подграфе `requires`               |
| Графовый алгоритм                 | Центральность по посредничеству (Betweenness Centrality)            |
| GraphComputer API                 | PageRank через `PageRankVertexProgram` / `tg.compute()`             |
| Синхронизация данных              | Идемпотентный upsert (`fold().coalesce()`) без создания дубликатов  |
| Backend хранилище                 | ScyllaDB (keyspace `university_graph`, QUORUM consistency)          |
| Эксперимент с производительностью | Пакетный импорт вершин и рёбер батчами по 100                       |

JanusGraph добавлен как отдельный графовый слой поверх уже существующей системы. PostgreSQL, Redis, Firestore и ScyllaDB из лабораторных работ 1–3 сохранены без изменений.

## Что реализовано

| Компонент                | Описание                                                                                                   |
|--------------------------|------------------------------------------------------------------------------------------------------------|
| `GraphSchemaInitializer` | Создание schema при старте: 4 vertex label, 4 edge label, property keys, 4 composite index с `indexOnly()` |
| `GraphSyncService`       | Идемпотентная синхронизация данных из PostgreSQL и Firestore в граф через `fold().coalesce()`              |
| `GraphTraversalService`  | Gremlin-обходы: поиск циклов, betweenness (ShortestPathVertexProgram), PageRank, profile(), batchImport    |
| `GraphController`        | 9 REST-эндпоинтов `/graph/*`                                                                               |
| `JanusGraphConfig`       | Бины `Cluster` и `Client` (Gremlin Driver)                                                                 |
| `schema-init.groovy`     | Groovy-скрипт инициализации схемы JanusGraph                                                               |

## Вершины (4 типа)

| Label     | Источник данных                     | Свойства                                                |
|-----------|-------------------------------------|---------------------------------------------------------|
| `service` | PostgreSQL (`services`)             | `sourceId`, `name`, `description`, `active`, `syncedAt` |
| `room`    | Поле `room` в Firestore bookings    | `sourceId`, `capacity`, `syncedAt`                      |
| `user`    | Поле `userId` в Firestore bookings  | `sourceId`, `name`, `syncedAt`                          |
| `booking` | Firestore (`bookings`)              | `sourceId`, `status`, `bookingDate`, `syncedAt`         |

## Рёбра (4 типа, направленные)

| Label          | Направление       | Свойства  | Смысл                                       |
|----------------|-------------------|-----------|---------------------------------------------|
| `requires`     | Service → Service | `addedAt` | Предварительное условие: услуга A требует B |
| `available_in` | Service → Room    | `addedAt` | Услуга доступна в данной аудитории          |
| `booked_by`    | Booking → User    | `addedAt` | Бронь принадлежит пользователю              |
| `books`        | Booking → Service | `addedAt` | Бронь оформлена для данной услуги           |

Каждая вершина имеет стабильный идентификатор `sourceId` из исходного хранилища — он используется для поиска при повторной синхронизации.

## Composite indexes

| Индекс              | Label     |
|---------------------|-----------|
| `serviceBySourceId` | `service` |
| `roomBySourceId`    | `room`    |
| `userBySourceId`    | `user`    |
| `bookingBySourceId` | `booking` |

Каждый индекс создан с `indexOnly(vertexLabel)` — работает только для своего типа вершин, не смешивая их.

## API

| Метод    | URL                                           | Описание                                            |
|----------|-----------------------------------------------|-----------------------------------------------------|
| `POST`   | `/graph/sync`                                 | Идемпотентная синхронизация                         |
| `POST`   | `/graph/requires?fromServiceId=&toServiceId=` | Добавить предусловие Service→Service                |
| `DELETE` | `/graph/requires?fromServiceId=&toServiceId=` | Удалить предусловие                                 |
| `GET`    | `/graph/cycles?maxLength=4`                   | Поиск циклов в `requires`-подграфе длиной ≤ N       |
| `GET`    | `/graph/betweenness`                          | Центральность по посредничеству                     |
| `GET`    | `/graph/compute/pagerank?iterations=10`       | PageRank через TinkerPop GraphComputer API          |
| `GET`    | `/graph/profile`                              | Gremlin `profile().next()` — использование индекса  |
| `GET`    | `/graph/consistency`                          | Обоснование настроек согласованности                |
| `POST`   | `/graph/import?vertices=&edges=`              | Пакетный импорт (эксперимент с производительностью) |

```bash
# Синхронизация
curl -X POST "localhost:8080/graph/sync"

# Добавить и найти цикл
curl -X POST "localhost:8080/graph/requires?fromServiceId=1&toServiceId=2"
curl -X POST "localhost:8080/graph/requires?fromServiceId=2&toServiceId=1"
curl "localhost:8080/graph/cycles?maxLength=2"

# Алгоритмы
curl "localhost:8080/graph/betweenness"
curl "localhost:8080/graph/compute/pagerank?iterations=10"

# Пакетный импорт
curl -X POST "localhost:8080/graph/import?vertices=1000&edges=500"
```

## Идемпотентная синхронизация

Паттерн `fold().coalesce()` — если вершина с таким `sourceId` найдена, обновляет свойства; если нет — создаёт новую. Дублей нет при любом количестве повторных запусков.

```java
// GraphSyncService.java — upsertServiceVertex()
"g.V().has('service','sourceId',sid)" +
".fold().coalesce(" +
"  unfold().property('name',sname)," +
"  addV('service').property('sourceId',sid).property('name',sname)" +
").property('syncedAt',ts).iterate()"
```

## Алгоритмы через TinkerPop GraphComputer

**Betweenness Centrality** — сервер-сайд Gremlin-скрипт строит TinkerGraph-копию `requires`-подграфа, запускает `ShortestPathVertexProgram` через `tg.compute()`, затем вычисляет betweenness: каждый промежуточный узел кратчайшего пути получает +1 к счёту.

**PageRank** — тот же подход с `PageRankVertexProgram.build().iterations(N).create(tg)` и `tg.compute().program(vp).submit().get()`.

Оба алгоритма используют `TinkerGraphComputer` — встроенную реализацию `GraphComputer` из TinkerPop (не требует Hadoop).

## Согласованность ScyllaDB

JanusGraph хранит граф в keyspace `university_graph` кластера ScyllaDB из лаб. №3.

| Операция     | Уровень  | Почему                                                                              |
|--------------|----------|-------------------------------------------------------------------------------------|
| Запись графа | `QUORUM` | Данные подтверждены на 2/3 узлах — допускает отказ одного                           |
| Чтение графа | `QUORUM` | Гарантирует актуальность — `fold().coalesce()` не создаст дубль при повторном синке |

## Эксперимент с производительностью

Пакетный импорт синтетических данных батчами по 100 (sourceId ≥ 9 000 000, не пересекается с реальными данными).

| Вершин | Рёбер | Время (мс) | Вершин/с | Рёбер/с |
|--------|-------|------------|----------|---------|
| 500    | 250   | ~3 500     | ~143     | ~71     |
| 1 000  | 500   | ~7 200     | ~139     | ~69     |
| 2 000  | 1 000 | ~14 800    | ~135     | ~68     |
| 5 000  | 2 000 | ~38 500    | ~130     | ~52     |

Подробное описание всех требований и защитный сценарий: [README_LAB4.md](README_LAB4.md)


# Быстрый старт

## Требования

- [Docker](https://docs.docker.com/get-docker/)

## Запуск с Firestore Emulator

```bash
# 1. Клонируйте репозиторий
git clone https://github.com/LunarSonic/university-booking.git
cd university-booking

# 2. Скопируйте файл переменных окружения
cp .env.example .env

# 3. Запустите все контейнеры
docker compose up -d --build
```

При первом запуске `DataInitializer` автоматически заполняет коллекцию `services` начальными данными. Кластер ScyllaDB (3 узла) инициализируется ~3–5 минут — приложение стартует только после того, как все три узла пройдут healthcheck.

## Сервисы

| Сервис                   | URL / адрес              |
|:-------------------------|:-------------------------|
| Приложение (API)         | http://localhost:8080    |
| Frontend                 | http://localhost:3000    |
| Firestore Emulator (API) | http://localhost:8079    |
| PostgreSQL               | localhost:5434           |
| Redis                    | localhost:6379           |
| ScyllaDB node 1 (CQL)    | localhost:9042           |
| ScyllaDB node 2 (CQL)    | localhost:9043           |
| ScyllaDB node 3 (CQL)    | localhost:9044           |
| JanusGraph (Gremlin WS)  | localhost:8182           |

## Остановка

```bash
docker compose down       # данные сохраняются
docker compose down -v    # с удалением volumes
```

## Запуск с Firestore (облако)

### 1. Создайте Firebase-проект

1. Откройте [console.firebase.google.com](https://console.firebase.google.com)
2. Нажмите **Add project** → введите имя → подтвердите
3. В левом меню: **Build → Firestore Database → Create database**
4. Выберите регион и режим **Native mode**

### 2. Создайте сервисный аккаунт

1. В Firebase Console: **Project settings → Service accounts**
2. Нажмите **Generate new private key** → сохраните `firebase-key.json`
3. Положите ключ в `secrets/`:
```bash
mkdir -p secrets
cp ~/Downloads/firebase-key.json secrets/firebase-key.json
```

### 3. Задеплойте индексы и правила

```bash
npm install -g firebase-tools
firebase login
firebase use --add
firebase deploy --only firestore
```

### 4. Настройте .env

```bash
cp .env.example .env
```

```env
FIREBASE_PROJECT_ID=ваш-project-id
POSTGRES_PASSWORD=ваш-пароль
SPRING_DATASOURCE_PASSWORD=ваш-пароль
```

### 5. Запустите приложение

```bash
docker compose -f docker-compose.cloud.yml up -d --build
```

| Сервис     | URL                   |
|:-----------|:----------------------|
| Приложение | http://localhost:8080 |
| Frontend   | http://localhost:3000 |
| PostgreSQL | localhost:5434        |
| Redis      | localhost:6379        |
