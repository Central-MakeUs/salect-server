# CLAUDE.md

- 개발 컨벤션은 **[docs/convention.md](docs/convention.md)** 에 있다. 작업 전 반드시 읽고 따른다.
- 실행·테스트 방법은 [README.md](README.md).
- 클라이언트는 iOS·Android 네이티브 앱이다 (CORS 불필요, 토큰 기반 stateless 인증, `/api/v1` 버저닝과 에러 `code` 값은 앱이 분기에 쓰는 계약이므로 함부로 바꾸지 않는다).

## 자주 쓰는 명령

- 테스트: `./gradlew test` (Docker 필요)
- 포맷 정리: `./gradlew spotlessApply` / 전체 검사(CI와 동일): `./gradlew check`
- 로컬 실행: `docker compose up -d && ./gradlew bootRun`

## 주의

- SOLID를 지킨다. 한 클래스에 책임을 섞지 않는다(SRP).
  - 외부 연동(소셜 로그인, 푸시, 메일 등)은 인터페이스로 주입받는다(DIP).
  - 다른 도메인의 서비스는 클래스를 바로 주입받아도 된다. 구현이 둘 이상이거나, 필요한 기능만 좁혀서 열어 주거나, 순환 참조를 끊어야 할 때만 인터페이스를 둔다.
  - 같은 도메인 안의 서비스는 클래스를 바로 주입받는다. 구현이 하나뿐인 `ServiceImpl`은 만들지 않는다.
- 주석은 클래스 책임 한두 줄과, 코드만으로 "왜"가 안 보이는 곳에만 단다 (컨벤션 2.6).

- 새 에러는 `global/error/ErrorCode` 에 추가한다. 배포된 코드값의 의미는 바꾸지 않는다.
- Security는 기본이 "전부 인증 필요"다. 공개 경로는 `global/security/SecurityConfig` 에 명시적으로 열고, 해당 `XxxApiDocs` 메서드에 `@SecurityRequirements`(빈 값)를 같이 단다.
- Swagger 어노테이션은 컨트롤러에 달지 않는다. 같은 패키지의 `XxxApiDocs` 인터페이스에만 달고, 에러는 `@ApiErrorCodes` 로 적는다 (컨벤션 5.5).
- ProblemDetail은 `global/error/ProblemDetailFactory` 로만 만든다.
- 시각은 `Instant`(DB `timestamptz`)로 다루고 `LocalDateTime`을 쓰지 않는다. 응답은 `2026-12-22T05:12:00Z` 형식으로 고정돼 있다 (컨벤션 5.6, iOS 디코딩 계약).
- 테스트 클래스 안의 중첩 클래스(테스트용 컨트롤러 등)는 컴포넌트 스캔에서 빠지므로 `@Import` 로 등록한다.

## 하네스: SALECT 기능 개발

**목표:** 승인된 설계대로 기능을 만들고, 실행해서 확인한 결과만 완료로 보고한다.

**호출 조건:** 기능 추가, API·테이블 추가, 동작 변경을 요청받으면 `salect-feature` 스킬을 사용한다. 설계 논의도 이 스킬이 맡는다. 단순 질문, 오타·한 줄 수정, 배포 설정, 문서 작업은 직접 처리한다.

**변경 이력:**
| 날짜 | 변경 내용 | 대상 | 사유 |
| --- | --- | --- | --- |
| 2026-12-22 | Harness v2로 처음 구성 | 전체 | - |
| 2026-12-22 | 구현할 때 항상 TDD 스킬을 따르게 함 | salect-build | 사용자 요청 |
