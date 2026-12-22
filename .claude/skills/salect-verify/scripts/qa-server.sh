#!/bin/bash
# 검증용 서버를 사용자의 로컬 환경과 분리해 띄우고 끈다. 사용법: qa-server.sh start|stop
set -euo pipefail

PORT_QA=18080
DB_QA=salect_qa
ROOT=$(cd "$(dirname "$0")/../../../.." && pwd)
WORK="$ROOT/_workspace/qa-server"
PID_FILE="$WORK/server.pid"
LOG_FILE="$WORK/server.log"
cd "$ROOT"

sql() { docker compose exec -T postgres psql -q -v ON_ERROR_STOP=1 -U salect -d salect -c "$1"; }
listener() { lsof -nP -tiTCP:$PORT_QA -sTCP:LISTEN 2>/dev/null || true; }

stop() {
    # 이 스크립트가 띄운 프로세스만 끈다
    if [ -f "$PID_FILE" ]; then
        local pid
        pid=$(cat "$PID_FILE")
        if [ "$(listener)" = "$pid" ]; then
            kill "$pid"
            for _ in $(seq 1 30); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
        fi
        rm -f "$PID_FILE"
    fi
    sql "drop database if exists $DB_QA with (force)"
    echo "검증용 서버와 DB를 정리했습니다."
}

start() {
    if [ -n "$(listener)" ]; then
        echo "포트 $PORT_QA 이 이미 사용 중입니다. qa-server.sh stop 을 먼저 실행하세요." >&2
        exit 1
    fi
    mkdir -p "$WORK"
    docker compose up -d --wait
    for _ in $(seq 1 30); do
        docker compose exec -T postgres pg_isready -q -U salect -d salect && break
        sleep 1
    done
    sql "drop database if exists $DB_QA with (force)"
    sql "create database $DB_QA"

    PORT=$PORT_QA SPRING_PROFILES_ACTIVE=local \
        DB_URL="jdbc:postgresql://localhost:5433/$DB_QA" DB_USERNAME=salect DB_PASSWORD=salect \
        nohup ./gradlew bootRun --console=plain >"$LOG_FILE" 2>&1 </dev/null &
    local gradle_pid=$!

    for _ in $(seq 1 120); do
        if curl -fs "http://localhost:$PORT_QA/actuator/health" >/dev/null 2>&1; then
            listener >"$PID_FILE"
            echo "준비됨: http://localhost:$PORT_QA (DB $DB_QA, 로그 $LOG_FILE)"
            return
        fi
        kill -0 "$gradle_pid" 2>/dev/null || break
        sleep 1
    done
    echo "서버가 뜨지 않았습니다. 로그: $LOG_FILE" >&2
    tail -40 "$LOG_FILE" >&2
    [ -n "$(listener)" ] && listener >"$PID_FILE"
    kill "$gradle_pid" 2>/dev/null || true
    stop
    exit 1
}

case "${1:-}" in
    start) start ;;
    stop) stop ;;
    *) echo "사용법: $0 start|stop" >&2; exit 2 ;;
esac
