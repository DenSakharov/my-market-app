# MyMarket — витрина интернет-магазина

Учебное веб-приложение, разработанное в рамках курса Java-разработки Яндекс Практикума. В шестом спринте приложение переведено с Spring MVC и JPA на Spring WebFlux и Spring Data R2DBC с сохранением функциональности.

## Функциональность

- Просмотр каталога товаров с поиском, сортировкой и пагинацией.
- Просмотр карточки товара и его изображения.
- Добавление новых товаров с загрузкой изображений.
- Управление корзиной: изменение количества и удаление товаров.
- Оформление покупки, просмотр истории и деталей заказов.

## Технологии

Java 21, Spring Boot 3.4.12, Spring WebFlux, Project Reactor, Reactor Netty, Thymeleaf, Spring Data R2DBC, H2, PostgreSQL, Flyway, Maven, Docker, JUnit 5, Mockito, StepVerifier, WebTestClient, Testcontainers.

Приложение использует реактивный доступ к БД через R2DBC. JDBC-драйверы используются для выполнения миграций Flyway при запуске.

## Требования для запуска

- JDK 21.
- Maven (или Maven Wrapper из репозитория).
- Docker с Docker Compose — для интеграционных тестов, PostgreSQL и запуска приложения в контейнере.

Команды ниже выполняются из корневой директории проекта, где находится `pom.xml`. Вместо `mvn` можно использовать `./mvnw` (Linux/macOS) или `mvnw.cmd` (Windows).

## Запуск в IntelliJ IDEA

1. Откройте проект через `pom.xml` и дождитесь загрузки Maven-зависимостей.
2. Выберите JDK 21 в настройках Project SDK.
3. Запустите класс `ru.yandex.practicum.mymarket.MyMarketAppApplication`.
4. Откройте [витрину магазина](http://localhost:8080/).

По умолчанию активен профиль `dev`, используется H2 в памяти. Отдельная база данных для этого режима не требуется. После остановки приложения данные удаляются.

## Локальная сборка и запуск JAR

Запустите Docker перед сборкой: интеграционные тесты используют Testcontainers.

```bash
mvn -v
mvn clean verify
java -jar target/my-market-app-0.0.1-SNAPSHOT.jar
```

Убедитесь, что Maven использует Java 21. Приложение доступно по адресу <http://localhost:8080/>. JAR содержит встроенный сервер Reactor Netty.

## Запуск через Docker Compose

Docker Compose запускает приложение с профилем `prod` и PostgreSQL 16. Перед созданием образа необходимо собрать JAR:

```bash
mvn clean verify
docker compose up -d --build
```

Откройте <http://localhost:8080/>. Приложение подключается к PostgreSQL по R2DBC, а Flyway автоматически применяет миграции через JDBC.

Проверить состояние контейнеров и посмотреть логи приложения:

```bash
docker compose ps
docker compose logs app
```

Для остановки приложения и базы данных:

```bash
docker compose down
```

Данные PostgreSQL сохраняются в именованном томе `postgres_data` между запусками. При использовании `docker compose down -v` том и его данные будут удалены.

## Локальный запуск с PostgreSQL

Для сохранения данных между запусками предусмотрен профиль `prod`. Поднимите PostgreSQL с помощью имеющегося в проекте файла `compose.yml`:

```bash
docker compose up -d --wait postgres
```

После сборки JAR запустите приложение с параметрами подключения (Linux/macOS):

```bash
SPRING_PROFILES_ACTIVE=prod \
DB_R2DBC_URL=r2dbc:postgresql://localhost:5432/market \
DB_URL=jdbc:postgresql://localhost:5432/market \
DB_USERNAME=market \
DB_PASSWORD=market \
java -jar target/my-market-app-0.0.1-SNAPSHOT.jar
```

Параметр `DB_R2DBC_URL` используется приложением для доступа к БД, а `DB_URL` — Flyway для миграций. Учётные данные соответствуют локальной конфигурации Docker Compose и предназначены для разработки. Для других окружений необходимо указать собственные настройки подключения и учётные данные. Flyway применяет миграции автоматически при запуске приложения.

Для остановки PostgreSQL:

```bash
docker compose down
```

Данные сохраняются в именованном томе PostgreSQL. Этот вариант запускает приложение на хосте, а базу данных — в Docker.

## Основные страницы

| Адрес | Назначение |
| --- | --- |
| `/` или `/items` | Каталог товаров |
| `/items/new` | Добавление товара |
| `/items/{id}` | Карточка товара |
| `/cart/items` | Корзина |
| `/orders` | История заказов |
| `/orders/{id}` | Детали заказа |

Если каталог пуст, добавьте товар через страницу `/items/new`: заполните название, описание, цену и загрузите изображение. Затем добавьте товар в корзину и оформите покупку. Поддерживаются изображения JPEG, PNG, GIF и BMP размером до 5 МБ. Реальная оплата не предусмотрена.

## Тестирование

Для запуска всех тестов при работающем Docker выполните:

```bash
mvn clean test
```

В проекте используются unit-тесты сервисов с Mockito и StepVerifier, тесты WebFlux-контроллеров с WebTestClient, тесты R2DBC-репозиториев и интеграционные тесты с PostgreSQL через Testcontainers. CI на GitHub Actions выполняет сборку и тестирование на Java 21.
