# Explore With Me: микросервисная архитектура

Проект разделен на инфраструктурные сервисы, сервис статистики и четыре core-сервиса. Внешний API остается прежним: клиентские запросы идут через Gateway на `http://localhost:8080`, а Gateway маршрутизирует их к нужному приложению через Eureka.

## Сервисы

- `infra/discovery-server` - Eureka Server, реестр сервисов.
- `infra/config-server` - Spring Cloud Config Server в native-режиме; конфигурации лежат в `infra/config-server/src/main/resources/config`.
- `infra/gateway-server` - API Gateway, единственная внешняя точка входа на порт `8080`.
- `ewm-stats-service/stats-server` - сервис статистики просмотров.
- `core/user-service` - администрирование пользователей, владеет таблицей `users`.
- `core/event-service` - события, категории и подборки, владеет таблицами `events`, `categories`, `compilations`, `compilation_events`.
- `core/request-service` - заявки на участие, владеет таблицей `userRequests` и является источником `confirmedRequests`.
- `core/comment-service` - дополнительная функциональность комментариев и лайков, владеет таблицами `comments`, `comment_likes`.

Старый `core/main-service` оставлен только как пустая Spring Boot-оболочка и не участвует в маршрутизации Gateway.

## Маршруты Gateway

- `/admin/users/**` -> `user-service`
- `/users/{userId}/requests/**` -> `request-service`
- `/users/{userId}/events/{eventId}/requests/**` -> `request-service`
- `/events/**`, `/admin/events/**`, `/users/{userId}/events/**` -> `event-service`
- `/categories/**`, `/admin/categories/**` -> `event-service`
- `/compilations/**`, `/admin/compilations/**` -> `event-service`
- `/comments/**`, `/admin/comments/**`, `/users/{userId}/comments/**` -> `comment-service`

## Внутренний API

Внутренние endpoint'ы не являются частью внешней спецификации и используются Feign-клиентами из `core/common`.

- `user-service`
  - `GET /internal/users/{userId}` - получить `UserDto` для проверки существования пользователя.
  - `GET /internal/users?ids=...` - получить batch `UserShortDto`.
- `event-service`
  - `GET /internal/events/{eventId}/participation` - получить `EventParticipationDto` с правилами участия.
  - `GET /internal/events/{eventId}/short` - получить `EventShortDto`.
  - `GET /internal/events/short?ids=...` - получить batch `EventShortDto`.
- `request-service`
  - `GET /internal/requests/counts?eventIds=...` - получить batch подтвержденных заявок по событиям.

Для не критичных данных используются fallback-значения: `confirmedRequests = 0`, `views = 0`, stub-DTO пользователя или события. Для операций записи, где проверка другого сервиса критична, Feign-ошибки преобразуются в управляемые 4xx-ответы.

## Запуск

1. Собрать проект:

```bash
mvn clean package
```

2. Запустить инфраструктуру и сервисы:

```bash
docker compose up --build
```

3. Отправлять все внешние запросы через:

```text
http://localhost:8080
```

## Спецификации API

- Основной API: `ewm-main-service-spec.json`
- Комментарии: `ewm-comments-spec.json`
- Статистика: `ewm-stats-service-spec.json`
