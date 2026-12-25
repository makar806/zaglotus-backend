# Сервер на небольшой машине

Вместо четырёх JVM запуск compact использует одну JVM с теми же gRPC-сервисами и HTTP-шлюзом. PostgreSQL хранит три базы в одном постоянном томе. Вместо отдельного брокера локальный обработчик читает outbox и вызывает PetService.handle с защитой от повторной доставки через processed_events. Обычный docker-compose.yml в корне по-прежнему запускает лабораторную с Kafka.

Для обновления соберите `./gradlew :compact:installDist` из корня. В /opt/zaglotus должны находиться compose.yaml, init.sql, lib из compact/build/install/compact и файл .env с отдельными случайными DB_PASSWORD, JWT_SECRET, SERVICE_SECRET. Не заменяйте действующие секреты при обновлении. Запустите `docker compose up -d --force-recreate api` из /opt/zaglotus. Проверьте `curl -fsS http://127.0.0.1:18581/ready`. База не имеет публичного порта. Для резервного копирования используйте `docker compose exec -T db pg_dumpall -U zaglotus` с выводом в защищённый файл.

В nginx в блоке http задайте `limit_req_zone $binary_remote_addr zone=zaglotus_api:1m rate=12r/s;`. В существующем HTTPS-сервере подключите `include /opt/zaglotus/nginx.inc;`. Проверьте `nginx -t` перед перезагрузкой конфигурации. Файл Zaglotus.apk раздаётся по точному пути. Проверка доступности — https://45.95.235.85/zaglotus/ready.

В компактной сборке для отладки одного профиля задайте в закрытом .env переменные `ZAGLOTUS_DEBUG_ROUTES=true` и `ZAGLOTUS_DEBUG_USER=<UUID владельца>`. Пересоздайте контейнер api. Маршруты используют авторизованного пользователя. Сервис pets проверяет UUID при чтении признака доступа и при каждом сбросе. Без UUID кнопки отключены у всех.

Сезоны работают в общем сервисе pets и не требуют отдельного планировщика. После обновления `:compact:installDist` перезапустите api для применения миграции V6. Досрочное завершение сезона доступно тому же тестовому владельцу, что и остальные команды отладки. [Обмен данными и переход месяца](../RUNBOOK.md#сезоны).
