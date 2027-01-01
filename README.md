# SALECT Backend

패션 시즌 세일에서 **실제 할인율**(기록된 최저가 대비)과 **예산**을 기준으로 구매 조합을 설계해 주는 패션 구매 에이전트의 백엔드.
클라이언트는 iOS·Android 네이티브 앱이다.

- 개발 컨벤션: [docs/convention.md](docs/convention.md) — 코드 쓰기 전에 먼저 읽는다.
- 배포·운영: [deploy/README.md](deploy/README.md) — `develop` push는 개발 서버, `main` 머지는 운영 서버에 자동 배포.
- **앱 연동용 API 문서(개발 서버 Swagger)**: https://salect-server-dev-226054046865.asia-northeast3.run.app/swagger-ui/index.html

## 기술 스택

Java 21 · Spring Boot 4.2 · Gradle (Kotlin DSL) · PostgreSQL 17 · Flyway · Spring Security · Testcontainers

## 아키텍처

```mermaid
flowchart LR
    app["iOS · Android 앱"]
    social["카카오 · 애플"]
    subgraph github["GitHub"]
        actions["Actions<br/>검사 · 이미지 빌드 · 배포"]
    end
    subgraph gcp["Google Cloud"]
        run["Cloud Run<br/>Spring Boot"]
        sql[("Cloud SQL<br/>PostgreSQL 17")]
        secret["Secret Manager"]
        scheduler["Cloud Scheduler"]
    end
    app -->|"소셜 로그인"| social
    app -->|"REST API · JWT"| run
    run -->|"ID 토큰 검증 키 조회 · 연결 끊기"| social
    run --> sql
    secret -->|"비밀값 주입"| run
    scheduler -->|"매일 만료 데이터 정리"| run
    actions -->|"새 버전 배포"| run
```

- 개발 서버와 운영 서버는 Cloud Run 서비스와 DB가 따로다. 자세한 구성은 [deploy/README.md](deploy/README.md)에 있다.
- 캡처 이미지 인식은 앱이 하고, 가격 비교와 조합 계산은 서버가 한다. 캡처 이미지는 서버로 보내지 않는다.
- 서버는 도메인별 패키지로 나눈다.

| 패키지 | 맡은 일 |
|---|---|
| `auth` | 소셜 로그인, 가입, 토큰 |
| `user` | 내 정보와 설정, 탈퇴 |
| `terms` | 약관과 동의 내역 |
| `wishlist` | 위시리스트 담기와 관리 |
| `product` | 상품, 가격 기록, 최저가 비교 |
| `coupon` | 회원이 가진 쿠폰 관리 |
| `event` | 행사와 장바구니 쿠폰 등록 |
| `pricing` | 상품 쿠폰과 등급 할인을 뺀 상품 단가, 주문 쿠폰의 조건과 할인액 계산 |
| `combination` | 예산 안 추천 조합과 직접 고른 상품의 금액 계산, 조합 저장 |
| `purchase` | 구매하러 간 조합 기록, 조합대로 샀는지에 대한 답 |
| `notification` | 알림 받을 기기 |
| `appversion` | 앱 업데이트 안내에 쓰는 최소·최신 버전 |
| `global` | 보안, 에러 처리, 공통 설정 |

주요 기술 결정과 이유는 [docs/adr](docs/adr/README.md)에 있다.

## ERD

```mermaid
erDiagram
    users ||--o{ refresh_tokens : ""
    users ||--o{ social_accounts : ""
    users ||--o{ terms_agreements : ""
    users ||--o{ user_devices : ""
    products ||--o{ price_records : ""
    products ||--o| product_prices : ""
    products ||--o{ wishlist_items : ""
    users ||--o{ wishlist_items : ""
    users ||--o{ owned_coupons : ""
    users ||--o{ saved_combinations : ""
    saved_combinations ||--o{ saved_combination_items : ""
    wishlist_items ||--o{ saved_combination_items : ""
    users ||--o{ purchases : ""
    purchases ||--o{ purchase_items : ""
    wishlist_items |o--o{ purchase_items : ""
    events ||--o{ cart_coupons : ""
    users {
        bigint id PK
        boolean is_demo "심사용 데모 회원"
        smallint musinsa_grade "무신사 등급 1~9. null 가능"
        integer budget "예산(원). null 가능"
        timestamptz budget_updated_at "예산을 마지막으로 바꾼 시각. null 가능"
        boolean is_recombination_notification_enabled
        boolean is_coupon_deadline_notification_enabled
        varchar(100) name "메뉴에 보여 줄 이름. null 가능"
        boolean is_benefit_notification_agreed "혜택 알림(광고) 수신 동의"
        timestamptz benefit_notification_changed_at "동의나 철회로 마지막에 바뀐 시각. null 가능"
        timestamptz created_at
        timestamptz updated_at
    }
    social_accounts {
        bigint id PK
        bigint user_id FK
        varchar(20) provider "KAKAO, APPLE"
        varchar(255) provider_user_id "소셜 회원 번호"
        timestamptz created_at
        timestamptz updated_at
    }
    terms_agreements {
        bigint id PK
        bigint user_id FK
        varchar(30) type "약관 종류"
        varchar(20) version "동의한 약관 버전"
        timestamptz agreed_at
    }
    refresh_tokens {
        bigint id PK
        bigint user_id FK
        uuid family_id "한 번의 로그인에서 이어진 토큰 묶음"
        varchar(64) token_hash UK "원문은 저장하지 않음"
        timestamptz expires_at
        timestamptz used_at "재발급에 쓴 시각. null 가능"
        timestamptz created_at
    }
    user_devices {
        bigint id PK
        bigint user_id FK
        varchar(200) fid UK "Firebase 설치 ID"
        timestamptz created_at
        timestamptz updated_at
    }
    wishlist_items {
        bigint id PK
        bigint user_id FK
        bigint product_id FK
        varchar(200) truncated_name "끝이 잘린 이름으로 담았으면 그 이름. null 가능"
        varchar(200) misread_name "잘못 읽힌 단어를 고쳐 담았으면 고치기 전 이름. null 가능"
        varchar(200) custom_name "회원이 고친 이름. null 가능"
        varchar(20) category "1단계 분류"
        varchar(20) category_source "CAPTURED, GUESSED, EDITED"
        varchar(30) sub_category "null 가능"
        varchar(50) option_text "색상 메모. null 가능"
        integer sale_price
        integer coupon_price "null 가능"
        timestamptz priced_at "지금 가격이 정해진 시각"
        timestamptz added_at "처음 담은 시각"
        boolean is_must_buy "고정 상품"
        boolean is_price_check_needed "회원의 가격 확인을 기다림"
        boolean is_added_price_recorded
        boolean is_recordable_on_confirm
        varchar(20) price_source "CAPTURED, EDITED, FOLLOWED"
        integer added_price "변화를 견줄 담았을 때 판매가. null 가능"
        timestamptz price_changed_at "지금 가격으로 바뀐 시각. null 가능"
        integer own_price "따라가기 전에 내가 본 판매가. null 가능"
        timestamptz own_priced_at "own_price를 본 시각. null 가능"
        timestamptz created_at
        timestamptz updated_at
    }
    products {
        bigint id PK
        varchar(100) brand "null 가능"
        varchar(200) name "캡처한 상품명"
        varchar(500) price_group_key "가격 기록을 함께 쓰는 상품끼리 같은 값. null 가능"
        timestamptz created_at
        timestamptz updated_at
    }
    price_records {
        uuid id PK
        bigint product_id FK
        integer sale_price
        integer coupon_price "null 가능"
        varchar(20) source "USER_CAPTURE, USER_CONFIRMED, ADMIN"
        date captured_on "시각 없이 날짜만 저장"
    }
    product_prices {
        bigint product_id PK, FK
        integer sale_price "가장 최근에 본 판매가"
        timestamptz priced_at "이 가격을 본 시각"
        timestamptz changed_at "지금 판매가로 바뀐 시각"
    }
    owned_coupons {
        bigint id PK
        bigint user_id FK
        varchar(50) name
        integer discount_amount "할인액. 할인율과 둘 중 하나. null 가능"
        integer discount_rate "할인율(%). null 가능"
        integer min_amount "최소 주문 금액. null 가능"
        integer min_count "최소 상품 수. null 가능"
        integer max_discount_amount "null 가능"
        date valid_until "이날(한국 날짜)까지 쓸 수 있음"
        timestamptz created_at
        timestamptz updated_at
    }
    saved_combinations {
        bigint id PK
        bigint user_id FK
        varchar(20) kind "MAX_DISCOUNT, MAX_COUNT, VARIETY, MUST_BUY_ONLY, CUSTOM"
        integer budget "저장할 때의 예산(원). null 가능"
        integer item_count "저장할 때의 상품 수"
        timestamptz saved_at "마지막으로 저장하거나 상품을 바꾼 시각"
        timestamptz created_at
        timestamptz updated_at
    }
    saved_combination_items {
        bigint id PK
        bigint saved_combination_id FK
        bigint wishlist_item_id FK
        integer saved_expected_price "저장할 때의 추가 할인 예상가"
        timestamptz created_at
        timestamptz updated_at
    }
    purchases {
        bigint id PK
        bigint user_id FK
        varchar(20) kind "MAX_DISCOUNT, MAX_COUNT, VARIETY, MUST_BUY_ONLY, CUSTOM"
        integer budget "구매하러 갈 때의 예산(원). null 가능"
        bigint payment_amount "그때의 예상 결제 금액"
        bigint saved_amount "그때의 아낀 금액"
        timestamptz went_at "마지막으로 구매하러 간 시각"
        varchar(20) answer "AS_PLANNED, DIFFERENT. 답하지 않았으면 null"
        timestamptz answered_at "처음 답한 시각. null 가능"
        boolean is_prompt_hidden "팝업으로 더 묻지 않을지"
        timestamptz created_at
        timestamptz updated_at
    }
    purchase_items {
        bigint id PK
        bigint purchase_id FK
        bigint wishlist_item_id FK "위시리스트에서 지웠으면 null"
        varchar(100) brand "null 가능"
        varchar(200) name "그때 보이던 이름"
        varchar(20) category "1단계 분류"
        integer sale_price
        integer coupon_price "null 가능"
        integer expected_price "추가 할인 예상가"
        boolean is_must_buy "고정 상품"
        timestamptz created_at
        timestamptz updated_at
    }
    events {
        bigint id PK
        varchar(50) code UK "운영진이 정한 행사 코드"
        varchar(100) name
        timestamptz starts_at
        timestamptz ends_at
        timestamptz created_at
        timestamptz updated_at
    }
    cart_coupons {
        bigint id PK
        bigint event_id FK
        varchar(50) code "행사 안에서 쿠폰을 구분하는 코드"
        integer min_amount "최소 주문 금액. null 가능"
        integer min_count "최소 상품 수. null 가능"
        integer discount_amount "할인액. 할인율과 둘 중 하나. null 가능"
        integer discount_rate "할인율(%). null 가능"
        integer max_discount_amount "null 가능"
        boolean is_stackable "회원이 가진 쿠폰과 함께 쓸 수 있는지"
        timestamptz valid_from
        timestamptz valid_until
        timestamptz collected_at "운영진이 마지막으로 확인한 시각"
        timestamptz created_at
        timestamptz updated_at
    }
    category_rules {
        bigint id PK
        varchar(10) type "MODEL, BRAND, WORD"
        varchar(100) brand "WORD에서 null이면 모든 브랜드"
        varchar(100) name_part "모델명이나 이름 속 말. null 가능"
        varchar(50) last_word "WORD의 마지막 단어. null 가능"
        varchar(20) category "채울 1단계 분류"
        boolean is_before_words "MODEL을 이름 속 단어보다 먼저 볼지"
        boolean is_usable_when_truncated "BRAND를 이름이 잘려도 쓸지"
        timestamptz created_at
        timestamptz updated_at
    }
    app_versions {
        bigint id PK
        varchar(20) platform UK "IOS, ANDROID"
        varchar(29) minimum_version "이보다 낮은 앱은 꼭 업데이트"
        varchar(29) latest_version "이보다 낮은 앱에는 업데이트 권유"
        varchar(500) store_url "스토어의 https 주소"
        timestamptz created_at
        timestamptz updated_at
    }
    signup_tickets {
        bigint id PK
        varchar(64) token_hash UK "signupToken의 해시"
        varchar(20) provider
        varchar(255) provider_user_id
        timestamptz expires_at
        timestamptz created_at
    }
    social_unlink_tasks {
        bigint id PK
        varchar(20) provider
        varchar(255) provider_user_id
        timestamptz created_at
    }
    demo_login_lock {
        smallint id PK
        integer failed_count
        timestamptz locked_until "null 가능"
    }
```

영역별 그림과 설명은 [docs/erd.md](docs/erd.md)에 있다.

## 로컬 실행

```bash
docker compose up -d     # PostgreSQL (호스트 포트 5433)
./gradlew bootRun        # 기본 프로필 local, http://localhost:8080
curl localhost:8080/actuator/health
```

API 문서(Swagger UI): http://localhost:8080/swagger-ui/index.html (local·dev만, prod는 꺼짐)

로컬에 Java 21이 없어도 Gradle이 toolchain을 자동으로 내려받는다.

## 테스트 · 검사

```bash
./gradlew test           # 테스트. Docker 필요 (Testcontainers가 PostgreSQL을 띄움)
./gradlew spotlessApply  # 포맷 정리
./gradlew check          # 포맷 검사 + Checkstyle + 테스트 (CI와 동일)
```

git 훅(`.githooks/`)은 클론 후 첫 빌드 때 자동으로 켜진다. 수동으로 켜려면 `git config core.hooksPath .githooks`.

## 프로필 / 환경변수

| 프로필 | 용도 | DB 설정 |
|---|---|---|
| `local` (기본) | 로컬 개발 | docker-compose 기본값, `DB_URL` 등으로 덮어쓰기 가능 |
| `dev` | 개발 서버 | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 필수 (+ 아래 인증 환경변수) |
| `prod` | 운영 서버 | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` 필수 (+ 아래 인증 환경변수) |

인증 환경변수

| 이름 | 용도 | 없을 때 |
|---|---|---|
| `JWT_SECRET` | Access Token 서명 키. 32바이트 이상 임의 값(`openssl rand -base64 48`)이고 dev·prod를 따로 쓴다 | `local`은 로컬 전용 기본값, `dev`·`prod`는 서버가 뜨지 않음 |
| `KAKAO_NATIVE_APP_KEY` | 카카오 네이티브 앱 키. ID 토큰이 우리 앱에 발급됐는지 확인한다 | 카카오 로그인을 모두 거부(A005) |
| `KAKAO_ADMIN_KEY` | 카카오 어드민 키(비밀값). 회원이 탈퇴할 때 카카오 연결을 끊는다 | 탈퇴는 되지만 카카오 연결을 끊지 않고 재시도 대상(`social_unlink_tasks`)으로 남김. 30일이 지나면 끊지 못했어도 지움 |
| `APPLE_BUNDLE_ID` | iOS 앱의 Bundle ID. 애플 ID 토큰이 우리 앱에 발급됐는지 확인한다 | 애플 로그인을 모두 거부(A005) |
| `APPLE_TEAM_ID`, `APPLE_KEY_ID` | 애플 팀 ID와 Sign in with Apple 키 ID. 회원이 탈퇴할 때 애플 연결을 끊는다 | 탈퇴는 되지만 애플 연결을 끊지 않음 |
| `APPLE_PRIVATE_KEY` | 위 키의 `.p8` 파일 내용 그대로(비밀값, 줄바꿈 포함) | 위와 같음. 값이 있는데 형식이 틀리면 서버가 뜨지 않음 |
| `JOB_TOKEN` | 예약 정리 작업(`POST /internal/jobs/cleanup`)을 부를 때 `X-Job-Token` 헤더로 보내는 토큰(비밀값). dev·prod를 따로 쓴다 | 서버는 뜨지만 이 작업의 요청을 모두 거부(A001) |
| `ADMIN_TOKEN` | 운영진 가격 등록(`PUT /internal/admin/price-records`), 행사·쿠폰 등록(`PUT /internal/admin/events/{eventCode}`), 분류 규칙 등록(`PUT /internal/admin/category-rules`), 앱 버전 등록(`PUT /internal/admin/app-versions/{platform}`)을 부를 때 `X-Admin-Token` 헤더로 보내는 토큰(비밀값). `JOB_TOKEN`과 다른 값을 쓰고 dev·prod를 따로 쓴다 | 서버는 뜨지만 이 API들의 요청을 모두 거부(A001) |
| `DEMO_LOGIN_ENABLED` | 앱 심사용 데모 로그인(`POST /api/v1/auth/demo/login`)을 켤지(`true`/`false`). dev·prod에서 따로 켜고 끈다 | 꺼짐. 데모 로그인 요청에 404(C003) |
| `DEMO_LOGIN_ID` | 데모 계정 아이디. 추측하기 어려운 12~100자 | 꺼져 있으면 없어도 됨. 켰는데 없거나 12자보다 짧으면 서버가 뜨지 않음 |
| `DEMO_LOGIN_PASSWORD` | 데모 계정 비밀번호(비밀값). 20~100자이고 dev·prod를 따로 쓴다 | 위와 같음. 20자보다 짧아도 뜨지 않음 |
| `DEMO_LOGIN_ITEMS` | 데모 계정에 담아 둘 예시 상품 1~20개(JSON 배열). 형식은 [deploy/README.md](deploy/README.md#심사용-데모-로그인)에 있다 | 위와 같음. 형식이나 값이 틀려도 뜨지 않음 |
| `SAMPLE_COMBINATION_ITEMS` | 예시 조합(`POST /api/v1/combinations/sample`)에서 모자란 상품 수를 채울 예시 상품 100개까지(JSON 배열). `brand`, `name`, `category`, `salePrice`, `couponPrice`를 쓰고 `name`과 `salePrice`는 필수다. `category`가 없으면 담을 때처럼 채운다. 데모 로그인의 상품과는 다른 값이다 | 예시 상품 없이 보낸 상품만으로 계산. 값이 있는데 형식이나 값이 틀리면 서버가 뜨지 않음 |

서버의 `JWT_SECRET`, `KAKAO_ADMIN_KEY`, `APPLE_PRIVATE_KEY`, `JOB_TOKEN`, `ADMIN_TOKEN`, `DEMO_LOGIN_PASSWORD`는 Secret Manager에서 주입한다(운영에는 아직 `JWT_SECRET`만 만들었고, `DEMO_LOGIN_PASSWORD`는 개발에도 아직 없다). Secret 이름과 연결 방법은 [deploy/README.md](deploy/README.md#인증-환경변수)에 있다.

프로필 선택: `SPRING_PROFILES_ACTIVE=prod`

## 개발 방식

설계와 검증 기준을 먼저 정하고 그 기준에 맞춰 구현하는 하네스 방식으로 개발한다. Claude Code를 쓰며 설정은 [.claude](.claude)에 있다.

```
설계 · 승인 → 실패하는 테스트 작성 → 구현 → 코드 검토 + 실행 검증 → PR · CI → 자동 배포
```

- **설계**: API, 테이블, 에러, 경계 조건, 완료 조건을 정한다. 사람이 승인한 뒤에만 구현한다.
- **구현**: 실패하는 테스트를 먼저 쓰고 통과시킨다.
- **검증**: 코드 검토와 실행 검증을 구현과 다른 에이전트가 맡는다. 실행 검증은 임시 DB와 서버를 띄워 완료 조건을 하나씩 확인한다.
- **반영**: 사람이 결과를 확인하고 커밋과 PR을 올린다. CI를 통과해 병합하면 자동으로 배포한다.
- **기록**: 되돌리기 어려운 기술 결정은 [ADR](docs/adr/README.md)로 남긴다.

## 브랜치

`develop`(기본) 에서 `feature/*` 로 분기 → PR → `develop`. 배포 시 `develop` → `main`. 자세한 건 [컨벤션 12장](docs/convention.md#12-브랜치-전략).
