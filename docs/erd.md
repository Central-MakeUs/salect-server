# ERD

`src/main/resources/db/migration`의 V1~V28을 적용한 스키마다. 테이블을 바꾸는 PR에서 이 문서도 함께 고친다.

- 시각은 모두 `timestamptz`(UTC)다.
- 정확한 제약과 인덱스는 마이그레이션 파일이 기준이다.

## 회원 · 인증

```mermaid
erDiagram
    users ||--o{ refresh_tokens : ""
    users ||--o{ social_accounts : ""
    users ||--o{ terms_agreements : ""
    users ||--o{ user_devices : ""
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
```

- 회원 한 명이 여러 소셜 계정, 약관 동의, 로그인 토큰, 알림 받을 기기를 가질 수 있는 구조다.
- `social_accounts`는 (`provider`, `provider_user_id`), `terms_agreements`는 (`user_id`, `type`, `version`)이 유일하다.
- 토큰은 원문 대신 해시만 저장한다.
- `budget_updated_at`은 예산 값이 바뀔 때만 바뀐다. 예산이 없거나, 이 컬럼이 생기기 전에 정한 예산이면 null이다.
- 혜택 알림에 지금 동의한 상태인지는 `is_benefit_notification_agreed`로 본다. `terms_agreements`에는 동의한 버전과 그 버전에 처음 동의한 시각이 남고, 철회해도 지우지 않는다. 같은 버전에 다시 동의한 시각은 `benefit_notification_changed_at`으로 안다.
- `terms_agreements`의 `PRIVACY`는 예전에 받은 동의다. 지금은 받지 않는다.

## 상품 · 위시리스트 · 가격 기록

```mermaid
erDiagram
    products ||--o{ price_records : ""
    products ||--o| product_prices : ""
    products ||--o{ wishlist_items : ""
    users ||--o{ wishlist_items : ""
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
```

- `products`는 모든 회원이 함께 쓴다. 회원이 고친 이름과 가격, 메모는 `wishlist_items`에만 남는다.
- `category_source`는 분류가 어디서 왔는지다. `CAPTURED`는 앱이 읽은 것, `GUESSED`는 서버가 채운 것(ETC 포함), `EDITED`는 회원이 바꾼 것이다. 다른 회원의 분류를 채울 때는 `CAPTURED`만 쓴다.
- `products`는 (`name`, `brand`)가 유일하다. 브랜드가 같고 `name`에서 공백과 `_`를 뺀 값이 같으면 같은 상품으로 보고 먼저 만든 행을 쓴다. 이 비교에는 (`brand`, `translate(name, ' _', '')`) 인덱스를 쓴다. 유일 제약은 아니라서 예전에 따로 만들었거나 동시에 만든 행이 둘 이상일 수 있고, 그때는 이름이 똑같은 행, 없으면 `id`가 가장 작은 행을 쓴다.
- `products.name`은 저장된 표기에서 색이 안 잡히고 새로 담는 표기에서 잡힐 때(팬츠블랙 → 팬츠_블랙)만 `price_group_key`와 함께 바뀐다. 서버가 줄바꿈을 이으면서 색으로 짐작해 띄운 이름(그린\n란드)으로는 바꾸지 않는다. 다른 요청이 그 상품을 쓰거나 새 상품을 넣거나 이름을 바꾸는 중이면 건너뛰고 다음에 담을 때 바꾼다.
- `wishlist_items`는 `truncated_name`이 null일 때만 (`user_id`, `product_id`)가 유일하다. 잘린 이름만으로는 다른 상품인지 알 수 없어 같은 상품 행을 여러 번 담을 수 있다.
- `misread_name`은 처음 담을 때의 값이고 그 뒤로 바뀌지 않는다. 응답에는 넣지 않는다.
- 이름이 "..."으로 잘린 `products` 행에는 가격을 기록하지 않고, 색만 다른 상품들의 `price_group_key`를 빌려 비교만 한다. 이유는 [ADR 0006](adr/0006-truncated-product-names.md)에 있다.
- `price_records`에는 누가 기록했는지 알 수 있는 값을 넣지 않는다.
- `product_prices`는 상품마다 하나인 최근 판매가다. 회원이 위시리스트를 읽을 때 자기 `priced_at`보다 나중 가격이면 그 가격으로 계산하고, 담기·수정처럼 쓰는 요청에서 저장한다. 이유는 [ADR 0008](adr/0008-latest-price-per-product.md)에 있다.
- `price_source`는 지금 가격이 어디서 왔는지다. `CAPTURED`는 내 캡처, `EDITED`는 직접 입력하거나 고친 것, `FOLLOWED`는 `product_prices`를 따라간 것이다. `EDITED`는 따라가지 않는다.
- `added_price`는 담은 캡처의 판매가다. 회원의 확인을 기다리는 가격으로 담았으면 그때 `product_prices`의 가격이고, 처음 담은 가격을 확인하면 그 가격으로 바뀐다. 직접 입력해 담았거나 `product_prices`에 가격이 없었으면 null이고, 처음 캡처하거나 확인한 가격 또는 따라간 가격으로 채운다.
- `own_price`와 `own_priced_at`은 `FOLLOWED`일 때만 있다. 잘린 이름의 상품을 짝지을 때 다른 회원의 가격 대신 내가 본 가격으로 견주려고 둔다. 내 캡처나 수정으로 가격이 바뀌면 비운다.

## 보유 쿠폰

```mermaid
erDiagram
    users ||--o{ owned_coupons : ""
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
```

- 회원이 따로 가진 쿠폰이다. 운영진이 등록하는 `cart_coupons`와 이어지지 않는다.
- 할인액과 할인율 중 하나만 있고, 최대 할인액은 할인율 쿠폰에만 있다.
- 회원을 지우면 함께 지워진다(`on delete cascade`).

## 저장한 조합

```mermaid
erDiagram
    users ||--o{ saved_combinations : ""
    saved_combinations ||--o{ saved_combination_items : ""
    wishlist_items ||--o{ saved_combination_items : ""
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
```

- 어떤 상품을 골랐는지만 저장하고, 금액은 볼 때마다 지금 가격·쿠폰·등급으로 다시 계산한다.
- `saved_combination_items`는 (`saved_combination_id`, `wishlist_item_id`)가 유일하다.
- 위시리스트에서 상품을 지우면 조합에서도 빠진다(`on delete cascade`). 남은 행이 `item_count`보다 적으면 빠진 상품이 있다는 뜻이다. 상품이 모두 빠진 조합은 없는 것으로 보고 다음 저장 때 지운다.
- 회원을 지우면 함께 지워진다(`on delete cascade`).

## 구매 기록

```mermaid
erDiagram
    users ||--o{ purchases : ""
    purchases ||--o{ purchase_items : ""
    wishlist_items |o--o{ purchase_items : ""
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
```

- 구매하러 간 조합이다. 저장한 조합과 달리 금액과 상품을 그때 값으로 남긴다. 이유는 [ADR 0009](adr/0009-purchase-snapshot.md)에 있다.
- `answer`와 `answered_at`은 함께 있거나 함께 null이다. 처음 답하면 `users.budget`을 비운다. 구매하러 간 뒤 다른 기록의 답으로 예산이 이미 끝났으면 비우지 않는다.
- 답하지 않은 기록은 회원마다 최근 20개까지만 둔다. 같은 `kind`와 상품의 답하지 않은 기록은 하나뿐이고, 회원 행을 잠그고 확인한다.
- 위시리스트에서 상품을 지우면 `wishlist_item_id`만 null이 된다(`on delete set null`).
- 회원을 지우면 함께 지워진다(`on delete cascade`).

## 행사 · 장바구니 쿠폰

```mermaid
erDiagram
    events ||--o{ cart_coupons : ""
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
```

- 운영진이 내부 API로 등록한다. `cart_coupons`는 (`event_id`, `code`)가 유일하다.
- 할인액과 할인율 중 하나만 있고, 최대 할인액은 할인율 쿠폰에만 있다.

## 다른 테이블과 이어지지 않는 테이블

```mermaid
erDiagram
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

- `category_rules`: 앱이 분류를 읽지 못했을 때 브랜드와 모델명으로 채우는 규칙. 운영진이 내부 API로 전체를 한 번에 바꾸고, 조건(`type`, `brand`, `name_part`, `last_word`)이 같은 규칙은 하나뿐이다. `id` 순서가 등록할 때 보낸 순서다.
- `app_versions`: 앱이 업데이트를 안내할 때 쓰는 값. 운영진이 내부 API로 바꾸고 플랫폼마다 한 행이다. 등록하기 전에는 행이 없다. 버전은 `1.2.3` 형식의 글자로 두고, 비교는 숫자로 한다.
- `signup_tickets`: 소셜 로그인은 했지만 아직 약관에 동의하지 않은 사람의 가입 대기 정보.
- `social_unlink_tasks`: 탈퇴할 때 끊지 못한 카카오 연결. 예약 정리 작업이 다시 시도한다.
- `demo_login_lock`: 데모 로그인을 여러 번 틀렸을 때 잠그기 위한 한 줄짜리 테이블.
