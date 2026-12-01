#!/usr/bin/env bash
set -Eeuo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"
if command -v npm >/dev/null 2>&1; then
  (cd frontend-vue && npm ci --no-audit --no-fund && npm run build)
elif [[ ! -f frontend-vue/dist/index.html ]]; then
  echo "Для сборки интерфейса нужен Node.js 20+ с npm."
  exit 1
else
  echo "Использую приложенную сборку интерфейса."
fi
mkdir -p api-gateway/src/main/resources/static
find api-gateway/src/main/resources/static -mindepth 1 -maxdepth 1 -exec rm -rf -- {} +
cp -R frontend-vue/dist/. api-gateway/src/main/resources/static/
rm -rf api-gateway/target/classes/static
if command -v mvn >/dev/null 2>&1; then
  mvn -B -ntp package "$@"
else
  bash mvnw -B -ntp package "$@"
fi
python3 package-runtime.py
echo "Сборка готова. Запуск: bash start-all.sh"
