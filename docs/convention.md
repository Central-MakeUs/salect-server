# Spring 백엔드 프로젝트 컨벤션

작성자: 전우선

> 공통 규칙을 모아 둔 문서다. 코드를 쓰기 전에 먼저 읽어 두면 리뷰에서 스타일 이야기를 반복하지 않고 더 중요한 부분에 집중할 수 있다. 각 규칙에는 근거(왜 이렇게 하는지)도 함께 적는다.
>
> **이 문서가 팀 컨벤션의 기준이다.** 규칙을 바꿀 때는 이 파일을 PR로 수정한다.

---

## 1. 핵심 요약 (TL;DR)

| 항목 | 규칙 |
|---|---|
| 언어 / 런타임 | Java 21 (LTS) + Spring Boot 4.x |
| 빌드 | Gradle Kotlin DSL (`build.gradle.kts`) |
| 데이터베이스 | PostgreSQL |
| 클라이언트 | iOS·Android 네이티브 앱 |
| 패키지 구조 | 최상위는 도메인별로 나누고, 각 도메인 안에서 계층형(controller/service/repository/domain/dto) |
| 공통 응답 | 성공은 DTO 그대로(+ 목록은 `PageResponse`), 에러는 `ProblemDetail` (RFC 9457) |
| 예외 처리 | `@RestControllerAdvice` 전역 핸들러(`ResponseEntityExceptionHandler` 상속) + `BusinessException` 하나로. Security 예외는 전역 핸들러로 위임 |
| 에러 코드 | `ErrorCode` enum 한 곳에서 `{HTTP status, 코드, 메시지}` 관리. 코드는 도메인 접두어 + 3자리 |
| API 문서 | springdoc(Swagger). 어노테이션은 컨트롤러가 아니라 `XxxApiDocs` 인터페이스에만, 에러 예시는 `@ApiErrorCodes`로 자동 생성. prod에서는 끔 |
| 엔티티 | `@Setter`·`@Data` 금지, 연관관계 LAZY 기본, Auditing으로 생성/수정 시각 자동 |
| 트랜잭션 | `@Transactional`은 서비스 계층, 조회는 `readOnly = true`, OSIV 끔 |
| 의존성 주입 | 생성자 주입(`@RequiredArgsConstructor`)만, 필드 주입 금지 |
| 테스트 | 슬라이스 우선(`@WebMvcTest` / `@DataJpaTest`), 통합만 `@SpringBootTest` |
| 브랜치 전략 | `develop`(기본·개발) + `main`(운영 배포), 기능은 `feature/*`로 |
| 커밋 메시지 | Conventional Commits (`type(scope): subject`), scope 필수 |

### 1.1 기술 스택 선택

#### Java 21 (vs 17)

새로 시작하는 프로젝트이므로 Java는 21(LTS)로 정한다.

| | Java 17 | Java 21 (선택) |
|---|---|---|
| 성격 | LTS (2021) | LTS (2023) |
| 가상 스레드(Loom) | 없음 | 있음 — I/O 많은 REST 백엔드에 잘 맞음 |
| 문법 편의 | 기본 | record 패턴, switch 패턴 매칭, 시퀀스드 컬렉션 추가 |

- 근거: 레거시 제약이 없는 새 프로젝트이므로 21로 정한다. 가상 스레드는 설정 한 줄(`spring.threads.virtual.enabled=true`)로 켜며, 요청마다 외부 API·DB를 기다리는 백엔드에서 적은 자원으로 동시 요청을 더 잘 받아낸다. 단, DB 처리량의 상한은 여전히 커넥션 풀이다.
- 로컬에 21이 없어도 Gradle toolchain(foojay resolver)이 자동으로 내려받는다.

#### Spring Boot 4.x (vs 3.x)

Spring Boot는 4.x로 정한다.

- 근거: 프로젝트 시작 시점(2026-12) 기준 3.x 라인은 오픈소스 지원이 끝나 보안 패치를 받을 수 없다. 새 프로젝트를 표준 도구(start.spring.io)로 만들면 4.x가 기본으로 나온다.
- 3.x 자료를 참고할 때 다른 점: starter가 기능별 모듈로 쪼개짐(`spring-boot-starter-webmvc`, `-flyway`, 테스트용 `-webmvc-test`·`-data-jpa-test` 등), Jackson 3, Testcontainers 2, `@MockitoBean`.

#### PostgreSQL (vs MySQL)

| | MySQL | PostgreSQL (선택) |
|---|---|---|
| 강점 | 러닝커브 낮음, 단순 CRUD·읽기 위주에 가볍고 빠름 | 기능 풍부(JSONB·배열·CTE·윈도우 함수·전문 검색), 표준 SQL 준수 |
| 복잡한 쿼리 | 무난 | 강함 |
| 확장 기능 | 상대적으로 적음 | PostGIS, 다양한 인덱스(GIN/GiST) 등 |

- 근거: 처음엔 단순 CRUD라도 커 가면서 "JSON 컬럼", "통계·집계 쿼리" 같은 요구가 붙는다. PostgreSQL이면 DB를 갈아엎지 않고 기능으로 받아낼 수 있다.

---

## 2. 네이밍 컨벤션

### 2.1 기본 원칙

- 이름은 영어로, 되도록 줄이지 않고 풀어서 쓴다. `usr` → `user`, `reqDto` → `request`
  - 근거: 축약어는 사람마다 다르게 줄여서(`cnt`, `qty`, `num`) 검색하거나 읽을 때 헷갈린다.
- 이름만 봐도 역할이 드러나게 쓴다.

### 2.2 대상별 규칙

| 대상 | 규칙 | 예시 |
|---|---|---|
| 패키지 | 전부 소문자, 구분자 없음 | `com.salect.user.service` |
| 클래스 / 인터페이스 | PascalCase + 역할 접미사 | `UserController`, `UserRepository` |
| 메서드 | camelCase, 동사로 시작 | `createUser()`, `findById()`, `isActive()` |
| 변수 / 필드 | camelCase | `userId`, `createdAt` |
| 상수 (`static final`) | UPPER_SNAKE_CASE | `MAX_RETRY_COUNT` |
| boolean | `is` / `has` / `can` 접두어 | `isDeleted`, `hasPermission` |
| 제네릭 타입 파라미터 | 대문자 한 글자 | `T`, `E`, `K`, `V` |

### 2.3 클래스 접미사 규칙

| 접미사 | 용도 |
|---|---|
| `Controller` | HTTP 요청 진입점 |
| `Service` | 비즈니스 로직 |
| `Repository` | 영속성 계층 |
| `Request` / `Response` | 요청/응답 DTO (`UserCreateRequest`, `UserResponse`) |
| `Exception` | 예외 클래스 |
| `Config` | 설정 클래스 |

> `ServiceImpl`은 꼭 필요할 때만 둔다. 구현이 하나뿐인데 인터페이스 + `Impl`로 나누면 파일만 늘어난다. 구현을 갈아끼울 일이 실제로 생기면 그때 인터페이스를 뽑는다(YAGNI).

### 2.4 DTO 네이밍

- `XxxDto`처럼 뭉뚱그린 이름 대신 방향과 용도가 드러나는 이름을 쓴다.
  - 요청: `UserCreateRequest`, `UserUpdateRequest`
  - 응답: `UserResponse`, `UserSummaryResponse`
- 근거: DTO 하나로 요청·응답을 같이 쓰면 필드가 뒤섞이고, 검증·보안 규칙도 나눠 두어야 적용하기 편하다.

### 2.5 REST URL

- 소문자 + 복수형 명사 + kebab-case로, 자원의 계층을 경로에 담는다.
- 동사는 URL에 넣지 않는다. 행위는 HTTP 메서드가 말한다.

```
GET    /api/v1/users              # 목록 조회
GET    /api/v1/users/{userId}     # 단건 조회
POST   /api/v1/users              # 생성
PATCH  /api/v1/users/{userId}     # 부분 수정
DELETE /api/v1/users/{userId}     # 삭제
GET    /api/v1/users/{userId}/posts   # 하위 자원

# 이런 건 피한다
GET  /api/v1/getUserList
POST /api/v1/user/create
```

- 근거: `v1`을 처음부터 붙여 두면 호환이 깨지는 변경 때 구버전을 두고 `v2`를 같이 둘 수 있다. **클라이언트가 네이티브 앱이라 강제 업데이트가 어려우므로** 버저닝을 미리 챙긴다.

### 2.6 주석

- 클래스에는 **무슨 책임을 지는지** 한두 줄 Javadoc을 단다.
- 코드 안 주석은 **왜** 그렇게 했는지가 코드만으로 안 보일 때만 단다(프레임워크 함정, 일부러 고른 대안, 보안상 이유 등).
- 코드를 그대로 읽어 주는 주석(`// 사용자 조회`)과 바뀐 이력(`// 수정함`)은 쓰지 않는다. 이력은 git이 남긴다.

### 2.7 DB 테이블 / 컬럼

- 테이블·컬럼은 snake_case, 테이블명은 복수형. 예: `users`, `post_tags`, `created_at`
- 근거: Spring Boot 기본 `CamelCaseToUnderscoresNamingStrategy`가 자바 필드(`createdAt`)와 컬럼(`created_at`)을 매핑한다.

### 2.8 포맷 · 정적 검사 (자동)

스타일은 사람이 아니라 도구가 맞춘다. 리뷰에서 스타일 이야기를 하지 않기 위해서다.

| 도구 | 역할 | 설정 |
|---|---|---|
| Spotless | 포맷 자동 정리 (google-java-format **AOSP**, 4칸 들여쓰기, 안 쓰는 import 제거) | `build.gradle.kts` |
| Checkstyle | 네이밍·import·기본 품질 규칙 검사 (포맷은 다루지 않음) | `config/checkstyle/checkstyle.xml` |

- 직접 돌리기: `./gradlew spotlessApply`(포맷 정리), `./gradlew check`(포맷 검사 + Checkstyle + 테스트)
- CI도 `./gradlew check`를 돌린다.

**git 훅** (`.githooks/`) — 클론 후 첫 빌드 때 자동 등록된다(`core.hooksPath`).

| 훅 | 하는 일 |
|---|---|
| `pre-commit` | 스테이징된 자바 파일을 Spotless로 정리하고 Checkstyle 검사 |
| `commit-msg` | 커밋 메시지가 13장 형식(scope 필수, 마침표·이모지 금지, 제목과 본문 사이 빈 줄)인지 검사 |
| `pre-push` | 전체 테스트 실행 (Docker 필요). 급할 때만 `git push --no-verify` |

---

## 3. 패키지 구조: 도메인별 분리 + 내부 계층형

### 3.1 구조

```
com.salect
├── global/                  # 모든 도메인이 함께 쓰는 공통 코드
│   ├── config/              # JpaConfig 등 기술 설정
│   ├── common/
│   │   ├── response/        # PageResponse 등 공통 응답 (5장)
│   │   ├── entity/          # BaseTimeEntity 등 (8장)
│   │   ├── json/            # 여러 도메인이 쓰는 JSON 변환기
│   │   └── validation/      # 여러 도메인이 쓰는 검증 어노테이션
│   ├── error/               # ErrorCode, BusinessException, GlobalExceptionHandler, ProblemDetailFactory (6·7장)
│   ├── security/            # SecurityConfig, 401·403 핸들러 (이후 토큰 필터·소셜 토큰 검증기도 여기) (6.4, 11.3)
│   ├── swagger/             # SwaggerConfig, @ApiErrorCodes, 에러 예시 생성기 (5.5)
│   └── util/
│
├── user/                    # ── 도메인 ──
│   ├── controller/          # UserController + UserApiDocs(Swagger 전용 인터페이스)
│   ├── service/
│   ├── repository/
│   ├── domain/              # 엔티티, enum 등
│   └── dto/
│
└── ...                      # 도메인이 늘면 최상위에 폴더 하나 추가
```

### 3.2 왜 "도메인 분리 + 내부 계층형"인가

| 기준 | 순수 계층형 | 도메인 분리 + 내부 계층형 (선택) |
|---|---|---|
| 변경 범위 | controller/·service/·repository/를 돌아다녀야 함 | 도메인 패키지 한 곳만 열면 됨 |
| 규모 확장 | service/ 안에 클래스가 평평하게 쌓임 | 최상위에 폴더 하나만 추가 |
| 팀 협업 | 같은 폴더를 건드려 충돌이 잦음 | 사람별로 도메인을 나눠 맡기 편함 |
| 경계 파악 | 도메인 경계가 코드에 잘 안 드러남 | 패키지가 곧 도메인 경계 |
| 나중에 분리 | 추출이 번거로움 | 도메인 패키지째로 들어내기 편함 |

- 도메인 안을 다시 계층형으로 두는 이유는 "진입점 → 로직 → 영속성" 흐름이 명확하기 때문이다.

---

## 4. 의존성 주입 · Lombok

### 4.1 생성자 주입만 쓴다

- 필드 주입(`@Autowired` 필드)·setter 주입을 쓰지 않는다. `final` 필드 + `@RequiredArgsConstructor`.

```java
@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
}
```

- 근거: (1) 의존성을 `final`로 고정해 불변성 보장, (2) 테스트에서 `new`로 쉽게 주입, (3) 순환 의존을 기동 시점에 드러낸다.

### 4.2 Lombok 사용 범위

| 허용 | 용도 |
|---|---|
| `@Getter` | 조회 |
| `@RequiredArgsConstructor` | 생성자 주입 |
| `@Slf4j` | 로깅 |
| `@Builder` | 생성 인자가 많을 때 (신중히) |
| `@NoArgsConstructor(access = PROTECTED)` | JPA 엔티티 기본 생성자 |

- 금지: **엔티티에 `@Data`·`@Setter`·`@AllArgsConstructor`** (8장).
- DTO는 `record`를 우선 쓴다.

---

## 5. 공통 응답 포맷

성공은 자원(DTO)을 알맞은 HTTP 상태코드와 함께 그대로 내려주고(목록만 `PageResponse`로 감싼다), 에러는 `ProblemDetail`(RFC 9457, `application/problem+json`)로 통일한다.

### 5.1 성공 응답

```java
// 조회 — 200 OK
@GetMapping("/api/v1/users/{userId}")
public UserResponse getUser(@PathVariable Long userId) {
    return userService.getUser(userId);
}

// 생성 — 201 Created
@PostMapping("/api/v1/users")
@ResponseStatus(HttpStatus.CREATED)
public UserResponse create(@RequestBody @Valid UserCreateRequest request) {
    return userService.create(request);
}

// 본문 없음 — 204 No Content
@DeleteMapping("/api/v1/users/{userId}")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void delete(@PathVariable Long userId) {
    userService.delete(userId);
}
```

### 5.2 목록 응답

`Page<T>`(PageImpl)를 그대로 반환하지 않는다 — 직렬화 구조가 Spring 버전에 따라 바뀔 수 있다. 구현: `global/common/response/PageResponse`.

```java
public record PageResponse<T>(
        List<T> content, int page, int size,
        long totalElements, int totalPages, boolean last) {

    public static <T> PageResponse<T> from(Page<T> page) { ... }
}
```

### 5.3 에러 응답 (`ProblemDetail`)

표준 필드(`type`·`title`·`status`·`detail`·`instance`)에 더해, 앱이 분기에 쓸 비즈니스 코드를 `code` 확장 필드로 싣는다. (`type`이 `about:blank`이면 직렬화에서 생략된다 — RFC상 생략은 `about:blank`와 같다.)

```json
// 404 Not Found (Content-Type: application/problem+json)
{
  "title": "Not Found", "status": 404,
  "detail": "요청한 리소스를 찾을 수 없습니다.", "instance": "/api/v1/users/42",
  "code": "C003"
}
```

검증 실패는 `fieldErrors`를 함께 담는다.

```json
// 400 Bad Request
{
  "title": "Bad Request", "status": 400,
  "detail": "입력값이 올바르지 않습니다.", "instance": "/api/v1/users",
  "code": "C001",
  "fieldErrors": [
    { "field": "email", "value": "not-an-email", "reason": "올바른 형식의 이메일 주소여야 합니다" }
  ]
}
```

### 5.4 근거

- 성공을 감싸지 않는 이유: `{ success, data, error }` 래퍼는 `data` 중첩이 매번 생기고, `success:false`인데 200을 주는 애매함이 따라붙는다. 상태코드가 이미 성공/실패를 말한다.
- 에러를 `ProblemDetail`로 쓰는 이유: RFC 9457 표준이고, 프레임워크 기본 에러(400·404·405·415 등)까지 같은 모양으로 나온다(6.3).
- 비즈니스 분기는 `code`로: 여러 에러가 400·409로 겹치므로 `code`에 `ErrorCode`를 싣는다. **앱은 이 값으로 분기하므로 API 계약이다.**

### 5.5 API 문서 (Swagger)

springdoc-openapi로 문서를 만든다. local·dev에서 `/swagger-ui/index.html`, **prod에서는 끈다**(운영 API 목록을 외부에 공개하지 않는다).

- **Swagger 어노테이션은 컨트롤러에 달지 않는다.** 컨트롤러마다 같은 패키지에 `XxxApiDocs` 인터페이스를 두고 `@Tag`·`@Operation`·`@ApiErrorCodes` 같은 문서 어노테이션은 거기에만 단다. 컨트롤러는 `implements XxxApiDocs` 하고 매핑·검증 어노테이션만 가진다.
- **에러 응답은 `@ApiErrorCodes`로 적는다.** `ErrorCode`를 나열하면 상태코드별 ProblemDetail 예시가 자동으로 붙는다. 메시지를 문서에 따로 적지 않는다(실제 응답과 어긋나지 않게).
- **인증이 필요한 API의 401(A001·A003)은 자동으로 붙는다.** 기본은 전부 Bearer 토큰 필요로 표시되고, 공개 API만 `@SecurityRequirements`(빈 값)를 단다. `SecurityConfig`의 공개 경로와 반드시 함께 맞춘다.
- 공통 설정·도구는 `global/swagger/`에만 둔다.

```java
// user/controller/UserApiDocs.java — 문서 전용
@Tag(name = "User", description = "회원")
public interface UserApiDocs {

    @Operation(summary = "내 정보 조회")
    @ApiErrorCodes({ErrorCode.USER_NOT_FOUND})
    UserResponse getMe(Long userId);
}

// user/controller/UserController.java — 매핑만
@RestController
@RequiredArgsConstructor
public class UserController implements UserApiDocs {

    private final UserService userService;

    @Override
    @GetMapping("/api/v1/users/me")
    public UserResponse getMe(@AuthenticationPrincipal Long userId) {
        return userService.getUser(userId);
    }
}
```

- 근거: 문서 어노테이션은 금방 컨트롤러 코드보다 길어진다. 인터페이스로 빼면 컨트롤러는 "어떤 URL이 어떤 서비스를 부르는지"만 보이고, 문서는 문서끼리 리뷰할 수 있다. 에러 예시를 `ErrorCode`에서 만들면 코드·메시지가 바뀌어도 문서가 따라간다.

### 5.6 날짜 · 시간

**시각(언제 일어났는지)은 UTC ISO-8601, 초 단위, `Z` 표기로 주고받는다.**

```json
{ "createdAt": "2026-12-22T05:12:00Z" }
```

| 구분 | 자바 타입 | JSON | DB 컬럼 |
|---|---|---|---|
| 시각 (생성·수정 시각, 쿠폰 마감 등) | `Instant` | `"2026-12-22T05:12:00Z"` | `timestamptz` |
| 날짜만 (생일 등, 시각이 의미 없을 때) | `LocalDate` | `"2026-12-22"` | `date` |

- 시각에 `LocalDateTime`을 쓰지 않는다. 타임존이 없어서 클라이언트가 해석할 수 없다.
- 응답의 `Instant`는 전역 직렬화기(`global/config/UtcInstantSerializer`)가 초 아래를 버리고 `Z`로 내보낸다. 필드마다 `@JsonFormat`을 달지 않는다.
- 한국 시간 표시는 클라이언트가 기기 타임존으로 바꾼다. 서버는 UTC만 다룬다(`hibernate.jdbc.time_zone: UTC`).
- 근거: iOS(Swift)의 기본 `.iso8601` 디코더는 타임존이 없거나 소수점 초가 붙으면 디코딩에 실패한다. 형식을 하나로 고정하면 앱마다 별도 포맷터를 둘 필요가 없다.
- `LocalDate`(`"2026-12-22"`)는 Swift 기본 `.iso8601`로 디코딩되지 않으므로, 날짜만 쓰는 필드가 생기면 iOS와 처리 방식을 먼저 맞춘다.

---

## 6. 글로벌 예외 처리

### 6.1 흐름

```
예외 발생
 ├─ BusinessException (ErrorCode를 들고 있음)
 │    └─ GlobalExceptionHandler 가 ProblemDetail(status + code)로 변환
 ├─ 프레임워크 예외 (400·404·405·415 …)
 │    └─ ResponseEntityExceptionHandler(base)가 만들고, handleExceptionInternal 에서 code를 붙임
 └─ Security 예외 (필터 체인)
      └─ RestAuthEntryPoint / RestAccessDeniedHandler 가 GlobalExceptionHandler 로 위임
```

### 6.2 비즈니스 예외 (한 클래스로)

```java
@Getter
public class BusinessException extends RuntimeException {
    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}

User user = userRepository.findById(userId)
        .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
```

> 예외 클래스를 도메인마다 새로 만들지 않는다. 의미는 `ErrorCode`가 담고 운반은 `BusinessException` 하나가 맡는다.

### 6.3 전역 핸들러

**`ResponseEntityExceptionHandler`를 상속한다.** 상속하지 않고 맨 아래에서 `Exception`만 잡으면 `HttpRequestMethodNotSupportedException`(405), `HttpMediaTypeNotSupportedException`(415), `NoResourceFoundException`(404), `MissingServletRequestParameterException`(400) 같은 프레임워크 예외가 전부 그 안전망에 걸려 **500(C999)** 으로 샌다.

- `GlobalExceptionHandler extends ResponseEntityExceptionHandler`
- `@Valid` 본문 검증 실패는 `@ExceptionHandler`가 아니라 **`handleMethodArgumentNotValid` override**로 `fieldErrors`를 넣는다. (상속한 채로 `MethodArgumentNotValidException`·`HttpMessageNotReadableException`에 `@ExceptionHandler`를 또 달면 같은 예외 매핑이 둘이 되어 기동 시 에러가 난다.)
- 프레임워크 예외는 **`handleExceptionInternal` override**에서 HTTP 상태에 맞는 공통 `code`(C001·C002·C003·C004)를 붙인다.
- `ConstraintViolationException`(`@Validated` 파라미터 검증)은 base가 다루지 않으므로 직접 400으로 처리한다. (Spring 6.1+의 내장 메서드 검증은 `HandlerMethodValidationException`을 던지며 base가 400으로 처리한다.)
- 컨트롤러 안에서 터진 `AuthenticationException`·`AccessDeniedException`(`@PreAuthorize` 등)도 직접 401·403으로 처리한다. 안 그러면 `Exception` 안전망에 걸려 500이 된다.
- 검증 실패 필드 record 이름은 Spring의 `FieldError`와 겹치지 않게 **`FieldErrorDetail`** 로 한다.
- 모든 응답의 `instance`에 요청 경로를 채운다.
- **ProblemDetail은 `ProblemDetailFactory`에서만 만든다.** 전역 핸들러와 Swagger 에러 예시(5.5)가 같은 모양을 쓰도록, `code`·`instance`를 채우는 코드를 한 곳에 둔다.

전체 구현: `src/main/java/com/salect/global/error/GlobalExceptionHandler.java`

```java
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException e, HttpServletRequest request) { ... }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(...) { ... }

    @ExceptionHandler(AuthenticationException.class)   // 401 A001
    @ExceptionHandler(AccessDeniedException.class)     // 403 A002

    @ExceptionHandler(Exception.class)                 // 마지막 안전망 500 C999
    public ProblemDetail handleUnexpected(Exception e, HttpServletRequest request) {
        log.error("[Unexpected]", e);                  // 스택트레이스는 서버 로그에만
        ...
    }

    @Override  // @Valid 본문 검증 실패 → fieldErrors
    protected ResponseEntity<Object> handleMethodArgumentNotValid(...) { ... }

    @Override  // 프레임워크 예외에 code 부여
    protected ResponseEntity<Object> handleExceptionInternal(...) { ... }
}

// 같은 패키지: ProblemDetailFactory(응답 모양), FieldErrorDetail(fieldErrors 항목)
```

### 6.4 Security(인증/인가) 예외는 전역 핸들러로 위임한다

`@RestControllerAdvice`는 DispatcherServlet 안의 예외만 잡는다. 필터 체인에서 터지는 인증 실패·권한 거부는 그대로 두면 응답 포맷이 딴판이 된다.

→ `SecurityConfig`에 `AuthenticationEntryPoint`(401)와 `AccessDeniedHandler`(403)를 등록하되, JSON을 직접 쓰지 않고 **`HandlerExceptionResolver`로 `GlobalExceptionHandler`에 위임**한다. 응답 모양을 만드는 곳이 한 군데로 유지된다.

```java
http.exceptionHandling(e -> e
        .authenticationEntryPoint(authenticationEntryPoint)  // 401 → ProblemDetail(A001)
        .accessDeniedHandler(accessDeniedHandler));          // 403 → ProblemDetail(A002)
```

### 6.5 근거

- 한 곳에 모으는 이유: try-catch를 컨트롤러마다 흩으면 응답 모양이 제각각이 되고 중복이 쌓인다.
- 내부 정보를 내보내지 않는다: 500에서 스택트레이스·예외 메시지를 내려주지 않는다. 사용자에겐 일반 메시지, 상세는 서버 로그에만(11.2).

---

## 7. 에러 코드 체계

### 7.1 `ErrorCode` enum 한 곳에서 관리한다

구현: `global/error/ErrorCode`

| 코드 | 상태 | 이름 | 메시지 |
|---|---|---|---|
| C001 | 400 | `INVALID_INPUT_VALUE` | 입력값이 올바르지 않습니다. |
| C002 | 405 | `METHOD_NOT_ALLOWED` | 허용되지 않은 요청입니다. |
| C003 | 404 | `ENTITY_NOT_FOUND` | 요청한 리소스를 찾을 수 없습니다. |
| C004 | 415 | `UNSUPPORTED_MEDIA_TYPE` | 지원하지 않는 요청 형식입니다. |
| C999 | 500 | `INTERNAL_SERVER_ERROR` | 서버 오류가 발생했습니다. |
| A001 | 401 | `UNAUTHORIZED` | 인증이 필요합니다. |
| A002 | 403 | `ACCESS_DENIED` | 접근 권한이 없습니다. |
| A003 | 401 | `ACCESS_TOKEN_EXPIRED` | 인증이 만료되었습니다. |
| A004 | 401 | `INVALID_REFRESH_TOKEN` | 다시 로그인해 주세요. |
| A005 | 401 | `INVALID_SOCIAL_TOKEN` | 소셜 로그인 정보를 확인할 수 없습니다. |
| A006 | 401 | `INVALID_SIGNUP_TOKEN` | 가입 시간이 지났습니다. 다시 로그인해 주세요. |
| A007 | 503 | `SOCIAL_KEY_UNAVAILABLE` | 소셜 로그인 서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요. |
| A008 | 401 | `INVALID_DEMO_CREDENTIALS` | 아이디 또는 비밀번호가 올바르지 않습니다. |
| A009 | 429 | `DEMO_LOGIN_LOCKED` | 여러 번 틀려 로그인이 잠겼습니다. 잠시 후 다시 시도해 주세요. |
| U001 | 400 | `TERMS_NOT_AGREED` | 필수 약관에 모두 동의해 주세요. |
| U002 | 409 | `ALREADY_REGISTERED` | 이미 가입된 계정입니다. |
| W001 | 404 | `WISHLIST_ITEM_NOT_FOUND` | 위시리스트 상품을 찾을 수 없습니다. |
| W002 | 409 | `WISHLIST_LIMIT_EXCEEDED` | 위시리스트에는 500개까지 담을 수 있습니다. |
| P001 | 404 | `OWNED_COUPON_NOT_FOUND` | 쿠폰을 찾을 수 없습니다. |
| P002 | 409 | `OWNED_COUPON_LIMIT_EXCEEDED` | 쿠폰은 100개까지 추가할 수 있습니다. |
| B001 | 404 | `SAVED_COMBINATION_NOT_FOUND` | 저장한 조합을 찾을 수 없습니다. |
| B002 | 409 | `SAVED_COMBINATION_LIMIT_EXCEEDED` | 조합은 10개까지 저장할 수 있습니다. |
| G001 | 404 | `PURCHASE_NOT_FOUND` | 구매 기록을 찾을 수 없습니다. |

- 도메인 코드는 해당 도메인을 만들 때 추가한다.
- 프레임워크 예외의 상태에 딱 맞는 코드가 없으면 4xx는 C001, 5xx는 C999로 보낸다(`ErrorCode.fromFrameworkStatus`).

### 7.2 코드 네이밍 규칙

- 형식: `도메인 접두어 + 3자리 숫자`. **접두어는 영문 1자로 통일한다** (공통 `C`, 인증 `A`, 사용자 `U` …).
  - 근거: `C`와 `CO`처럼 길이를 섞으면 `CO001`이 모호해진다. (도메인이 26개를 넘으면 그때 2자 체계로 일괄 전환한다.)
- 숫자는 `001`부터 순서대로. 시스템 에러는 `C999`처럼 끝 번호로 예약한다.
- **한 번 배포된 코드값의 의미는 바꾸지 않는다.** 더 안 쓰게 되면 번호를 비워 두고 새 번호를 쓴다.

### 7.3 근거 · 다국어

- enum 한 곳에 모으면 새 에러를 한 줄로 추가하고, CS·문서화도 이 파일만 본다.
- 코드값은 클라이언트(앱)가 분기에 쓰는 API 계약이므로 고정한다.
- 한국어 전용 프로젝트이므로 메시지는 enum에 두고 "국제화 미지원"을 전제로 한다. 다국어가 필요해지면 `MessageSource`로 분리한다.

---

## 8. JPA · 엔티티 규칙

> 실무 사고(N+1, 지연 로딩 예외, 무한 재귀, 의도치 않은 update)의 상당수가 엔티티 설계에서 난다. 이 장이 가장 중요하다.

### 8.1 엔티티 기본형

```java
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)   // JPA용, 외부 new 차단
public class User extends BaseTimeEntity {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String nickname;

    @Builder
    private User(String email, String nickname) {    // 생성은 빌더/정적 팩토리로
        this.email = email;
        this.nickname = nickname;
    }

    public void changeNickname(String nickname) {     // 변경은 의미 있는 메서드로
        this.nickname = nickname;
    }
}
```

### 8.2 규칙

- **`@Setter`·`@Data` 금지.** 상태 변경은 `changeNickname()`처럼 의미가 드러나는 메서드로만. `@Data`의 `toString`은 양방향 연관에서 순환 참조로 스택오버플로를 일으킨다.
- **기본 생성자는 `protected`.**
- **연관관계는 `FetchType.LAZY`가 기본.** `@ManyToOne`·`@OneToOne`은 기본이 EAGER이므로 명시적으로 LAZY로 바꾼다.
- **양방향 연관은 꼭 필요할 때만.** 양방향이면 연관관계 편의 메서드와 `toString` 제외를 챙긴다.
- **N+1은 조회 시점에 해결:** fetch join(`@Query`) 또는 `@EntityGraph`. 전역 EAGER로 때우지 않는다.
- **엔티티를 컨트롤러·응답에 직접 노출하지 않는다.** 항상 DTO로 변환한다.
- **PK 전략:** `IDENTITY`(간단) 또는 `SEQUENCE`(배치 insert 최적화 필요 시).
- 컬렉션 필드는 선언과 함께 초기화한다(`new ArrayList<>()`).
- **스키마는 Flyway 마이그레이션(`src/main/resources/db/migration/V{n}__설명.sql`)으로만 바꾼다.** `ddl-auto`는 모든 프로필에서 `validate`다. 테이블을 바꾸면 같은 PR에서 [erd.md](erd.md)와 README의 ERD도 고친다.

### 8.3 생성/수정 시각은 Auditing으로 자동화

구현: `global/common/entity/BaseTimeEntity`, `global/config/JpaConfig`(`@EnableJpaAuditing`).
엔티티가 `BaseTimeEntity`를 상속하면 `created_at`·`updated_at`이 자동으로 채워진다. 마이그레이션에 두 컬럼(`created_at timestamptz not null`, `updated_at timestamptz not null`)을 잊지 않는다(5.6).

---

## 9. 트랜잭션 규칙

### 9.1 규칙

- **`@Transactional`은 서비스 계층에 둔다.**
- **조회 전용은 `@Transactional(readOnly = true)`.** 클래스에 `readOnly = true`를 걸고 쓰기 메서드에만 `@Transactional`을 다시 단다.

```java
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {
    public UserResponse getUser(Long id) { ... }        // readOnly 적용

    @Transactional                                      // 쓰기만 재정의
    public UserResponse create(UserCreateRequest req) { ... }
}
```

- **OSIV는 끈다:** `spring.jpa.open-in-view: false` (적용됨).
- **외부 API 호출을 트랜잭션 안에 넣지 않는다.** 네트워크 대기 동안 DB 커넥션을 붙잡는다. (OCR 호출 등)

### 9.2 흔한 함정

- **체크 예외는 기본적으로 롤백되지 않는다.** 필요하면 `rollbackFor`.
- **셀프 인보케이션은 트랜잭션이 안 먹는다.** 별도 빈으로 분리한다.
- `readOnly = true` 안에서 엔티티를 바꿔도 반영되지 않는다(의도된 동작).

---

## 10. 테스트 규칙

### 10.1 슬라이스 테스트를 우선한다

| 대상 | 방식 |
|---|---|
| 컨트롤러 | `@WebMvcTest` + `MockMvc`, 서비스는 `@MockitoBean`으로 대체 |
| 리포지토리/쿼리 | `@DataJpaTest` + Testcontainers PostgreSQL |
| 서비스 로직 | 순수 단위 테스트 + Mockito (스프링 컨텍스트 없이) |
| 통합/시나리오 | `@SpringBootTest` (최소한으로) |

### 10.2 규칙

- 네이밍: `@DisplayName`에 한글로 "무엇을 검증하는지", 메서드명은 `대상_상황_기대결과`.
- 구조는 given-when-then.
- 한 테스트는 한 가지만 검증한다.
- 테스트 간 격리: `@Transactional` 롤백 또는 `@Sql`로 초기화. (단, `webEnvironment = RANDOM_PORT`인 `@SpringBootTest`에서는 `@Transactional` 롤백이 동작하지 않는다.)
- **테스트 DB는 운영과 같은 PostgreSQL을 쓴다(Testcontainers).** H2 금지. 컨테이너 연결은 `TestcontainersConfiguration`의 `@ServiceConnection`으로 한다. `@DataJpaTest`에서는 `@Import(TestcontainersConfiguration.class)`와 함께 쓴다.
- `@WebMvcTest`에는 `SecurityConfig`가 자동으로 안 들어온다. 보안까지 검증하려면 `@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})`. 인증된 요청은 `@WithMockUser`.
- 테스트 클래스 안에 중첩으로 둔 테스트용 컨트롤러는 컴포넌트 스캔에서 빠지므로 `@Import`로 등록한다.
- 커버리지 숫자(%)를 목표로 삼지 않는다. **핵심 비즈니스 규칙·경계 조건이 깨지면 실패하는** 테스트를 우선한다.
- 비동기/외부 연동은 전달 상태가 아니라 **최종 결과 상태**를 검증한다.

---

## 11. 설정 · 로깅 · 보안

### 11.1 설정 / 시크릿

- 환경별 설정은 `application-{profile}.yml`(`local`·`dev`·`prod`). 프로필을 지정하지 않으면 `local`.
- **비밀값(DB 비번, 토큰, 키)을 git에 커밋하지 않는다.** `dev`·`prod`는 환경변수(`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`)로만 주입한다.
- 스키마 자동 변경(`ddl-auto`)을 쓰지 않는다. `validate` + Flyway.
- 로컬 DB는 `docker compose up -d` (호스트 포트 5433).

### 11.2 로깅

- **민감정보를 로그에 남기지 않는다:** 비밀번호·토큰·주민번호·정확한 위치 좌표 등. 예외 메시지에 사용자 입력이 섞이지 않게 주의한다(프레임워크 예외는 클래스 이름만 남긴다).
- 레벨: 운영은 `INFO` 이상, 예상된 실패는 `WARN`, 장애만 `ERROR` + 스택트레이스.
- 요청 추적이 필요하면 `X-Request-Id` 같은 헤더/MDC로 상관관계 ID를 남긴다.

### 11.3 보안 기본값

- 클라이언트가 네이티브 앱이므로 **stateless**, CSRF·폼 로그인·HTTP Basic 끔, **CORS 설정 없음**(어드민 웹이 생기면 추가).
- 기본은 **전부 인증 필요**. 공개 경로(`/actuator/health` 등)는 `global/security/SecurityConfig`에 명시적으로 연다.
- Swagger 경로는 Swagger가 켜진 환경(local·dev)에서만 열린다.

---

## 12. 브랜치 전략

### 12.1 develop에서 개발하고, main으로 배포한다

- `main`: 운영 서버에 배포된 최종 상태. 배포는 항상 `main` 기준.
- `develop`: 기본(default) 브랜치. 평소 개발·통합.
- 새 작업은 `develop`에서 분기하고, 리뷰가 끝나면 `develop`으로 모은다.
- 배포 시점에 `develop`을 `main`으로 올리고 버전 태그를 단다.

### 12.2 브랜치 종류

| 브랜치 | 용도 | 분기 기준 | 병합 대상 |
|---|---|---|---|
| `main` | 운영 배포 최종 | — | — |
| `develop` | 기본 브랜치, 개발 통합 | `main` | — |
| `feature/*` | 새 기능 | `develop` | `develop` (PR) |
| `fix/*` | 일반 버그 수정 | `develop` | `develop` (PR) |
| `hotfix/*` | 운영 긴급 수정 | `main` | `main` + `develop` |
| `release/*` (선택) | 배포 버전 동결 | `develop` | `main` + `develop` + 태그 |

### 12.3 브랜치 네이밍

```
feature/user-signup
feature/42-oauth-login     # 이슈 번호를 붙이면 추적이 쉽다
fix/login-null-check
hotfix/post-view-count
release/1.1.0
```

### 12.4 운영 규칙

- `main`·`develop`에 직접 push하지 않고, **모든 변경은 PR로 올린다.** PR 본문은 `.github/pull_request_template.md` 양식을 채운다.
- 백엔드 1인 개발 동안은 CI 통과 후 셀프 병합한다. 백엔드 인원이 늘면 리뷰 1명 이상 승인 후 병합으로 바꾼다(branch protection).
- 기능 브랜치는 작고 짧게.
- 병합 방식: 기능 → `develop`은 Squash merge, `develop` → `main`은 Merge commit. 병합 커밋 제목은 PR 제목을 그대로 쓰므로 **PR 제목도 13장 커밋 형식**(`type(scope): subject`)으로 쓴다.
- 운영 긴급 수정은 `hotfix/*`를 `main`에서 떼어 고치고 `main`·`develop` 양쪽에 반영한다.

### 12.5 릴리스

**`main` 배포(Deploy 성공) 한 번마다 GitHub Release를 하나 만든다.** develop에만 쌓인 변경이나 실패한 배포는 릴리스하지 않는다.

```bash
gh release create v0.2.0 -R Central-MakeUs/salect-server --target main --title "v0.2.0" --generate-notes
```

| 이번 배포에 들어간 것 | 버전 (출시 전 `0.x`) |
|---|---|
| 기능 추가(`feat`)가 하나라도 있음 | 가운데 숫자 (`v0.1.0` → `v0.2.0`) |
| 수정·설정 변경만 있음 (`fix`, `chore` 등) | 끝 숫자 (`v0.2.0` → `v0.2.1`) |
| 앱 정식 출시 | `v1.0.0` |

- `v1.0.0` 이후 앱을 깨뜨리는 API 변경은 버전을 올리기 전에 `/api/v2`로 구버전 앱을 지키는 게 먼저다(2.5).
- 근거: 릴리스 목록만 보고 "운영에 언제 무엇이 나갔는지" 알 수 있다. 버전은 사람이 정하면서 이번 배포 내용을 한 번 더 확인한다.

### 12.6 근거 · 대안

- `develop`/`main`을 나누는 이유: "개발이 모이는 곳"과 "실제 떠 있는 것"을 분리한다. 배포 타이밍이 외부(앱스토어 심사 등)에 묶이는 경우에 특히 맞는다.
- 대안(GitHub Flow): 소규모·지속 배포 팀이라면 `main` 하나 + 짧은 `feature/*`가 더 단순하다.

---

## 13. 커밋 메시지 규칙

### 13.1 Conventional Commits

```
<type>(<scope>): <subject>

<body>     # 선택: 무엇을·왜
<footer>   # 선택: 이슈 참조, Breaking Change
```

```
feat(user): 이메일 회원가입 API 추가

- 이메일 중복 검사 후 BCrypt로 비밀번호 저장
- 가입 직후 인증 메일 발송

Closes #42
```

### 13.2 type 목록

| type | 용도 |
|---|---|
| `feat` | 새 기능 |
| `fix` | 버그 수정 |
| `docs` | 문서만 변경 |
| `style` | 동작에 영향 없는 포맷 변경 |
| `refactor` | 동작 변화 없는 구조 개선 |
| `test` | 테스트 추가/수정 |
| `chore` | 빌드·설정·의존성 등 |
| `perf` | 성능 개선 |
| `ci` | CI 설정 변경 |

- **`scope`는 항상 붙인다.** 코드는 패키지명, 그 밖의 파일은 아래 고정 scope를 쓴다.

| scope | 대상 |
|---|---|
| 도메인 패키지명 (`user`, `auth` …) | 해당 도메인 패키지 |
| `global` | `global/` 패키지 |
| `build` | `build.gradle.kts`, `settings.gradle.kts`, Gradle wrapper, `.gitignore`, `.githooks/`, `config/checkstyle/` 등 빌드·검사 도구 |
| `config` | `application*.yml`, `docker-compose.yml`, Flyway 등 실행 환경 설정 |
| `workflow` | `.github/workflows` |
| `deploy` | `deploy/`의 배포 스크립트·운영 가이드, `Dockerfile` 등 배포 이미지 |
| `github` | `.github/`의 PR 템플릿 |
| `guide` | `docs/`, `README.md`, `CLAUDE.md` |

### 13.3 작성 규칙

- subject는 명령형으로 간결하게("추가"), 마침표 없이, 50자 안쪽.
- type·scope는 영어, **subject는 한글**.
- body에는 무엇을·왜. "어떻게"는 diff가 보여준다.
- 한 커밋에는 한 가지 변경만.

### 13.4 근거

- `type`으로 변경 성격이 한눈에 들어오고 `git log --grep`으로 찾기 쉽다. CHANGELOG 자동 생성·자동 버저닝 도구에도 쓴다.
- 한 커밋에 한 변경을 담으면 리뷰하기 좋고 `git revert`로 그 변경만 되돌린다.

---

> 이 문서는 팀이 맞춰 둔 기준점이다. 적용하다 안 맞는 규칙이 나오면 함께 수정한다.
