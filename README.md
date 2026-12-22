# SALECT Backend

패션 시즌 세일에서 **실제 할인율**(기록된 최저가 대비)과 **예산**을 기준으로 구매 조합을 설계해 주는 패션 구매 에이전트의 백엔드.
클라이언트는 iOS·Android 네이티브 앱이다.

- 개발 컨벤션: [docs/convention.md](docs/convention.md) — 코드 쓰기 전에 먼저 읽는다.

## 기술 스택

Java 21 · Spring Boot 4.2 · Gradle (Kotlin DSL) · PostgreSQL 17 · Flyway · Spring Security · Testcontainers

## 로컬 실행

```bash
docker compose up -d     # PostgreSQL (호스트 포트 5433)
./gradlew bootRun        # 기본 프로필 local, http://localhost:8080
curl localhost:8080/actuator/health
```

API 문서(Swagger UI): http://localhost:8080/swagger-ui/index.html (local·dev만, prod는 꺼짐)

로컬에 Java 21이 없어도 Gradle이 toolchain을 자동으로 내려받는다.

## 테스트

```bash
./gradlew test           # Docker 필요 (Testcontainers가 PostgreSQL을 띄움)
```

## 프로필 / 환경변수

| 프로필 | 용도 | DB 설정 |
|---|---|---|
| `local` (기본) | 로컬 개발 | docker-compose 기본값, `DB_URL` 등으로 덮어쓰기 가능 |
| `dev` | 개발 서버 | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 필수 |
| `prod` | 운영 서버 | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 필수 |

프로필 선택: `SPRING_PROFILES_ACTIVE=prod`

## 브랜치

`develop`(기본) 에서 `feature/*` 로 분기 → PR → `develop`. 배포 시 `develop` → `main`. 자세한 건 [컨벤션 12장](docs/convention.md#12-브랜치-전략).
