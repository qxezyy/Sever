# PostgreSQL (вместо H2)

1. Установите Docker Desktop или Postgres 16 локально.
2. `docker compose up -d postgres` (в корне проекта). Ждём ~5 сек.
3. `bash start-all.sh` / `start-all.ps1` — как обычно.
4. Остановка Postgres: `docker compose stop postgres` (данные сохраняются в volume).

Старые H2-файлы `local-data/*.mv.db` больше не используются. Удалить или оставить как есть — приложение их не читает.