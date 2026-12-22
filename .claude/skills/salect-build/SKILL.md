---
name: salect-build
description: "SALECT 백엔드에서 기능을 구현하는 순서와 이 저장소에서 자주 틀리는 부분을 안내한다. 승인된 설계로 Flyway 마이그레이션, 엔티티, 서비스, 컨트롤러, ApiDocs, 테스트를 작성하거나 검토 지적을 고칠 때 사용한다. 새 기능을 처음부터 요청받았으면 이 스킬이 아니라 salect-feature로 시작한다."
---

# SALECT 기능 구현

규칙의 기준은 `docs/convention.md`다. 여기에는 순서와 함정만 적는다. 둘이 다르면 컨벤션을 따르고 차이를 보고한다.

## 구현 순서

시작하기 전에 `superpowers:test-driven-development` 스킬을 불러와 따른다. 동작이 있는 코드는 실패하는 테스트를 먼저 쓰고, 실패를 눈으로 확인한 뒤 통과할 만큼만 구현하고 정리한다. 마이그레이션과 설정은 그것을 쓰는 테스트로 확인한다. 스킬을 불러올 수 없으면 같은 순서를 지키고 보고에 적는다.

앞 단계가 뒤 단계의 전제가 되므로 이 순서로 만든다.

1. **마이그레이션**: `src/main/resources/db/migration/V{n}__설명.sql`. 기존 파일의 가장 큰 번호 다음을 쓴다.
2. **엔티티·리포지토리**: 컨벤션 8장. 쿼리를 직접 썼으면 `@DataJpaTest`를 함께 만든다.
3. **에러 코드**: 설계에 적힌 것만 `ErrorCode`에 추가한다.
4. **서비스**: 단위 테스트부터 쓴다. 핵심 규칙과 경계 조건을 우선한다.
5. **DTO·컨트롤러·`XxxApiDocs`**: `@WebMvcTest`로 정상 응답, 검증 실패, 인증 실패를 확인한다.
6. **공개 경로**: 설계에 있을 때만 `SecurityConfig`와 `XxxApiDocs`의 `@SecurityRequirements`를 함께 바꾼다.
7. `./gradlew spotlessApply` 뒤에 `./gradlew check`를 실행한다.

## 자주 틀리는 부분

**DB**
- `ddl-auto`가 `validate`라서 엔티티만 만들고 마이그레이션을 빠뜨리면 서버가 뜨지 않는다.
- 이미 push된 마이그레이션은 고치지 않는다. Flyway 체크섬이 달라져 개발·운영 서버가 뜨지 않는다. `git ls-files`와 `git log origin/develop -- <파일>`로 확인하고, push됐으면 새 버전을 추가한다.
- `BaseTimeEntity`를 상속하면 `created_at`, `updated_at`을 `timestamptz not null`로 만든다.
- PostgreSQL은 외래 키에 인덱스를 자동으로 만들지 않는다. 조회 조건으로 쓰는 외래 키에는 직접 만든다.
- 중복 방지를 애플리케이션 조회로만 하면 동시 요청에서 뚫린다. 유니크 제약을 함께 둔다.

**트랜잭션·외부 연동**
- OSIV가 꺼져 있다. DTO 변환은 서비스의 트랜잭션 안에서 끝낸다.
- OCR, 소셜 로그인, 푸시 같은 외부 호출은 트랜잭션 밖에서 한다. DB 커넥션 풀이 운영 5개, 개발 3개뿐이라 몇 건만 물려도 서버 전체가 멈춘다.
- 외부 호출에는 타임아웃을 둔다.

**인증·소유권**
- 사용자 소유 자원은 ID만으로 조회하지 않고 `userId`를 조건에 함께 넣는다. 로그인 여부만 보면 남의 데이터가 보인다.
- 사용자 식별자는 요청 본문이나 쿼리로 받지 않고 인증 정보에서 꺼낸다.

**앱 계약**
- 시각은 `Instant`, 금액은 원 단위 정수로 다룬다. 금액에 `double`, `float`을 쓰지 않는다.
- 배포된 응답 필드, enum 값, 에러 `code`를 바꾸거나 없애지 않는다. 구버전 앱이 깨진다.

**의존성 방향**
- 외부 연동은 인터페이스로 주입받는다(DIP).
- 다른 도메인의 서비스는 클래스를 바로 주입받아도 된다. 구현이 둘 이상이거나, 필요한 기능만 좁혀서 열어 주거나, 순환 참조를 끊어야 할 때만 인터페이스를 둔다.
- 같은 도메인의 컨트롤러가 서비스를 부를 때는 컨벤션 2.3과 5.5의 예시처럼 서비스 클래스를 바로 쓴다. 구현이 하나뿐인 `ServiceImpl`은 만들지 않는다.

**테스트**
- Boot 4의 패키지를 쓴다. 예: `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`. import가 헷갈리면 기존 테스트를 본다.
- `@WebMvcTest`에서 보안을 검증하려면 `SecurityConfig`, `RestAuthEntryPoint`, `RestAccessDeniedHandler`를 `@Import`한다. 예시는 `GlobalExceptionHandlerTest`에 있다.
