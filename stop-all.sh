#!/usr/bin/env bash
set -Eeuo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"
[[ -f .service-pids ]] || { echo "Эта копия не запущена.";exit 0; }
DELIVERY_STOP_ID="$(cat .launcher-run-id 2>/dev/null || true)"
[[ -n "$DELIVERY_STOP_ID" ]] || { echo "Нет активного запуска. Проверьте терминал проекта.";exit 1; }
printf '%s\n' "$DELIVERY_STOP_ID" >.stop-request
for _ in {1..225};do
 if [[ ! -f .service-pids || "$(cat .launcher-run-id 2>/dev/null || true)" != "$DELIVERY_STOP_ID" ]];then echo "Остановлено. Заказы и рейсы сохранены.";exit 0;fi
 sleep .2
done
echo "Запрос остановки отправлен. Проверьте терминал, где запущен start-all.sh."
exit 1
