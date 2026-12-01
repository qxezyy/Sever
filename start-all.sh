#!/usr/bin/env bash
set -Eeuo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"
VERIFY=false
BUILD=false
WITH_POSTGRES=false
for arg in "$@"; do
 case "$arg" in
  --verify) VERIFY=true;;
  --build) BUILD=true;;
  --with-postgres) WITH_POSTGRES=true;;
  *) echo "Использование: bash start-all.sh [--build] [--verify] [--with-postgres]";exit 1;;
 esac
done
for command in java curl flock; do command -v "$command" >/dev/null 2>&1 || { echo "Не найдена команда $command. Для Debian: sudo apt install openjdk-17-jre curl util-linux";exit 1; };done
for command in java curl flock; do command -v "$command" >/dev/null 2>&1 || { echo "Не найдена команда $command. Для Debian: sudo apt install openjdk-17-jre curl util-linux";exit 1; };done
mkdir -p logs local-data
exec 9> .launcher.lock
flock -n 9 || { echo "Эта копия уже запущена. Остановите её через Ctrl+C.";exit 1; }
if [[ "$BUILD" == true || ! -f run/api-gateway.jar ]]; then bash build.sh >logs/build.log 2>&1 || { tail -n 60 logs/build.log;exit 1; };fi
for service in config-server discovery-server user-service courier-service delivery-service api-gateway; do
 [[ -f "run/$service.jar" ]] || { echo "Нет run/$service.jar. Выполните bash build.sh";exit 1; }
done
if [[ ! -f .session-secret ]]; then (umask 077; head -c 48 /dev/urandom | base64 >.session-secret);fi
export DELIVERY_SESSION_SECRET="${DELIVERY_SESSION_SECRET:-$(cat .session-secret)}"
for port in 8888 8761 8081 8082 8083 8080; do
 if (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null;then echo "Порт $port занят. Остановите старую копию проекта.";exit 1;fi
done
if [[ "$WITH_POSTGRES" == true ]]; then
  command -v docker >/dev/null 2>&1 || { echo "Не найден docker. Установите Docker: https://docs.docker.com/get-docker/";exit 1; }
  [[ -f docker-compose.yml ]] || { echo "Нет docker-compose.yml в корне проекта";exit 1; }
  echo "Запускаю PostgreSQL…"
  docker compose up -d postgres
  PG_READY=false
  for _ in {1..30};do
    if docker compose exec -T postgres pg_isready -U sever -d sever_admin -q 2>/dev/null;then PG_READY=true;break;fi
    sleep 1
  done
  [[ "$PG_READY" == true ]] || { echo "Postgres не готов за 30 секунд. Проверьте: docker compose logs postgres";exit 1; }
  echo "PostgreSQL готов (порт 5433)"
  export SPRING_PROFILES_ACTIVE=postgres
fi
rm -f .stop-request
DELIVERY_RUN_ID="$(date +%s%N)-$RANDOM"
printf '%s\n' "$DELIVERY_RUN_ID" >.launcher-run-id
stop_requested(){ [[ -f .stop-request ]] && [[ "$(cat .stop-request 2>/dev/null || true)" == "$DELIVERY_RUN_ID" ]]; }
: > .service-pids
DELIVERY_CHILDREN=()
cleanup(){
 trap - EXIT INT TERM
 for ((i=${#DELIVERY_CHILDREN[@]}-1;i>=0;i--));do
  child="${DELIVERY_CHILDREN[i]}"
  if jobs -pr | grep -qx "$child";then kill -TERM "$child" 2>/dev/null || true;fi
  wait "$child" 2>/dev/null || true
 done
 if [[ "$(cat .launcher-run-id 2>/dev/null || true)" == "$DELIVERY_RUN_ID" ]];then
  mv .service-pids logs/last-service-pids 2>/dev/null || true
  rm -f .stop-request .launcher-run-id
 fi
 echo "Все сервисы остановлены. Данные сохранены."
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
start(){
 local service="$1" port="$2"
 echo "Запускаю $service…"
 java -Xms48m -Xmx256m -Dfile.encoding=UTF-8 -Dspring.config.additional-location=optional:file:./settings.properties -jar "$PROJECT_DIR/run/$service.jar" 9>&- >"logs/$service.log" 2>&1 &
 local pid=$!
 DELIVERY_CHILDREN+=("$pid")
 echo "$pid $service" >>.service-pids
 for _ in {1..120};do
  if stop_requested;then exit 0;fi
  if ! kill -0 "$pid" 2>/dev/null;then tail -n 50 "logs/$service.log";exit 1;fi
  if curl -fsS --max-time 3 "http://localhost:$port/actuator/health" 2>/dev/null | grep -q '"status"[[:space:]]*:[[:space:]]*"UP"';then echo "$service: OK";return;fi
  sleep 1
 done
 tail -n 50 "logs/$service.log";exit 1
}
start config-server 8888
start discovery-server 8761
start user-service 8081
start courier-service 8083
start delivery-service 8082
start api-gateway 8080
READY=false
for _ in {1..60};do
 if stop_requested;then exit 0;fi
 if curl -fsS --max-time 5 http://localhost:8080/deliveries/api/geo/demo-addresses >/dev/null 2>&1 && [[ "$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 http://localhost:8080/couriers/api/couriers/me)" == 401 ]];then READY=true;break;fi
 sleep 1
done
[[ "$READY" == true ]] || { echo "Маршрутизация Gateway не готова. Проверьте logs/api-gateway.log";exit 1; }
for port in 8081 8082 8083;do curl -fsS --max-time 5 "http://localhost:$port/actuator/health/db" | grep -q '"status"[[:space:]]*:[[:space:]]*"UP"' || { echo "Ошибка базы на порту $port";exit 1; };done
if [[ "$VERIFY" == true ]];then bash verify-all.sh;fi
echo "Готово: http://localhost:8080"
echo "Интерфейс и API работают через Gateway. Отдельно запускать Vue не нужно."
echo "Eureka: http://localhost:8761 · Логи: $PROJECT_DIR/logs"
echo "Остановка: Ctrl+C или bash stop-all.sh"
declare -A DELIVERY_FAILED=()
while true;do
 if stop_requested;then exit 0;fi
 while read -r pid service;do
  if ! kill -0 "$pid" 2>/dev/null && [[ -z "${DELIVERY_FAILED[$service]:-}" ]];then
   DELIVERY_FAILED[$service]=1
   echo "$service недоступен. Остальные сервисы продолжают работу. Лог: logs/$service.log"
  fi
 done <.service-pids
 sleep 3
done
