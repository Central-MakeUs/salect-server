# 배포 · 운영 가이드

서버는 GCP 프로젝트 `salect-518504`(서울 `asia-northeast3`)에 있다.

| 환경 | 브랜치 | URL | Swagger |
|---|---|---|---|
| **개발** (앱 연동·테스트용) | `develop` | https://salect-server-dev-226054046865.asia-northeast3.run.app | [/swagger-ui/index.html](https://salect-server-dev-226054046865.asia-northeast3.run.app/swagger-ui/index.html) |
| **운영** | `main` | https://salect-server-226054046865.asia-northeast3.run.app | 꺼짐 |

```
develop push ─┐                       ┌─▶ Cloud Run salect-server-dev (0~1대, salect-run-dev) ─┐
              ├─▶ deploy.yml          │                                                      ├─▶ Cloud SQL salect-db
main push ────┘   check → 이미지 빌드 ─┴─▶ Cloud Run salect-server     (0~3대, salect-run)     ─┘   (DB: salect_dev / salect)
                  → 새 버전(트래픽 0%) → smoke → 트래픽 100%
```

두 환경은 Cloud SQL 인스턴스 하나를 같이 쓰고 **DB·사용자·비밀번호는 따로** 쓴다.

## 리소스

| 리소스 | 운영 | 개발 | 비고 |
|---|---|---|---|
| Cloud Run | `salect-server` (최대 3대) | `salect-server-dev` (최대 1대) | 1 CPU · 1Gi · 최소 0 · 시작 CPU 부스트 |
| Cloud SQL DB / 사용자 | `salect` | `salect_dev` | 인스턴스 `salect-db` (PostgreSQL 17, db-f1-micro, 매일 03:00 백업, 삭제 보호) |
| Secret Manager | `salect-db-password` | `salect-dev-db-password` | Cloud Run 환경변수 `DB_PASSWORD`로 주입 |
| Secret Manager | `salect-jwt-secret` | `salect-dev-jwt-secret` | Cloud Run 환경변수 `JWT_SECRET`으로 주입. 환경마다 값이 다르다 |
| Secret Manager | `salect-kakao-admin-key` (미생성) | `salect-dev-kakao-admin-key` | Cloud Run 환경변수 `KAKAO_ADMIN_KEY`로 주입 |
| Secret Manager | `salect-apple-private-key` (미생성) | `salect-dev-apple-private-key` | Cloud Run 환경변수 `APPLE_PRIVATE_KEY`로 주입 |
| Secret Manager | `salect-job-token` (미생성) | `salect-dev-job-token` | Cloud Run 환경변수 `JOB_TOKEN`으로 주입. [예약 정리 작업](#예약-정리-작업)에 쓴다 |
| Secret Manager | `salect-admin-token` (미생성) | `salect-dev-admin-token` | Cloud Run 환경변수 `ADMIN_TOKEN`으로 주입. [운영진 가격 등록](#운영진-가격-등록), [행사·쿠폰 등록](#운영진-행사쿠폰-등록), [분류 규칙 등록](#운영진-분류-규칙-등록), [앱 버전 등록](#운영진-앱-버전-등록)에 쓴다 |
| Secret Manager | `salect-demo-login-password` (미생성) | `salect-dev-demo-login-password` (미생성) | Cloud Run 환경변수 `DEMO_LOGIN_PASSWORD`로 주입. [심사용 데모 로그인](#심사용-데모-로그인)에 쓴다 |
| Cloud Scheduler | `salect-cleanup` (미생성) | `salect-dev-cleanup` | 매일 10:00(KST)에 정리 작업을 부른다 |
| 실행 계정 | `salect-run` | `salect-run-dev` | Cloud SQL 접속 + 자기 환경 Secret만 읽기 |
| 배포 계정 | `salect-deployer` | `salect-deployer-dev` | 개발 계정은 `salect-server-dev`에만 배포 가능 |
| Artifact Registry | `salect` (공용) | | 이미지 `salect-server:<커밋 7자리>` |
| Workload Identity | `github-actions/salect-server` | | 이 저장소의 **main 토큰 → 운영 계정, develop 토큰 → 개발 계정**만 빌릴 수 있다 |

커넥션 한도: `db-f1-micro`는 동시 접속이 적다. 운영 3대 × 풀 5 + 개발 1대 × 풀 3 = 최대 18로 묶어 두었다. 최대 인스턴스나 풀 크기를 늘리면 합을 다시 본다.

### 인증 환경변수

| 이름 | 넣는 곳 | 없을 때 |
|---|---|---|
| `JWT_SECRET` | Secret Manager (32바이트 이상 임의 값) | 서버가 뜨지 않아 배포가 실패한다 |
| `KAKAO_NATIVE_APP_KEY` | Cloud Run 일반 환경변수 (앱에 들어가는 값이라 비밀값이 아니다) | 서버는 뜨지만 카카오 로그인을 모두 거부한다(A005) |
| `KAKAO_ADMIN_KEY` | Secret Manager | 서버는 뜨고 탈퇴도 되지만, 카카오 연결을 끊지 않고 재시도 대상(`social_unlink_tasks`)으로 남긴다. 30일이 지나면 끊지 못했어도 지운다 |
| `APPLE_BUNDLE_ID` | Cloud Run 일반 환경변수 | 서버는 뜨지만 애플 로그인을 모두 거부한다(A005) |
| `APPLE_TEAM_ID`, `APPLE_KEY_ID` | Cloud Run 일반 환경변수 | 서버는 뜨고 탈퇴도 되지만, 애플 연결을 끊지 않는다(재시도 대상으로도 남기지 않는다) |
| `APPLE_PRIVATE_KEY` | Secret Manager (`.p8` 파일 내용 그대로) | 위와 같다. 값이 있는데 형식이 틀리면 서버가 뜨지 않아 배포가 실패한다 |
| `JOB_TOKEN` | Secret Manager | 서버는 뜨지만 예약 정리 작업을 모두 거부한다(A001) |
| `ADMIN_TOKEN` | Secret Manager | 서버는 뜨지만 운영진 가격 등록, 행사·쿠폰 등록, 분류 규칙 등록, 앱 버전 등록을 모두 거부한다(A001) |
| `DEMO_LOGIN_ENABLED` | Cloud Run 일반 환경변수 (`true`/`false`) | 데모 로그인이 꺼진다(C003) |
| `DEMO_LOGIN_ID`, `DEMO_LOGIN_ITEMS` | Cloud Run 일반 환경변수 | 데모 로그인을 켰을 때만 필요하다. 비었거나 틀리면 서버가 뜨지 않아 배포가 실패한다 |
| `DEMO_LOGIN_PASSWORD` | Secret Manager (20~100자) | 위와 같다 |
| `SAMPLE_COMBINATION_ITEMS` | Cloud Run 일반 환경변수 (JSON 배열) | 예시 조합이 예시 상품 없이 계산된다. 값이 틀리면 서버가 뜨지 않아 배포가 실패한다 |

`deploy.yml`은 이미지만 바꾸고 환경변수·Secret은 기존 서비스 설정을 이어받으므로 한 번만 연결하면 된다.
`JWT_SECRET`은 개발·운영 모두 연결했다 (2026-12-22). 운영에는 아래 명령을 썼다.

```bash
P=salect-518504; R=asia-northeast3
openssl rand -base64 48 | tr -d '\n' | gcloud secrets create salect-jwt-secret --data-file=- --project $P
gcloud secrets add-iam-policy-binding salect-jwt-secret --project $P \
  --member=serviceAccount:salect-run@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
gcloud run services update salect-server --region $R --project $P \
  --update-secrets JWT_SECRET=salect-jwt-secret:latest --no-traffic
```

카카오 앱 키는 서비스마다 넣는다. iOS와 Android가 같은 키를 쓴다. 개발 서버에는 등록했다 (2026-12-23). 개발 서버는 서비스 이름만 `salect-server-dev`로 바꾼다.

```bash
gcloud run services update salect-server --region asia-northeast3 --project salect-518504 \
  --update-env-vars KAKAO_NATIVE_APP_KEY=<네이티브 앱 키>
```

카카오 어드민 키는 비밀값이라 Secret Manager에 넣는다. 개발 서버에는 아래 명령으로 등록했고 (2026-12-23), **운영 Secret은 아직 만들지 않았다.**
운영은 Secret `salect-kakao-admin-key`, 실행 계정 `salect-run`, 서비스 `salect-server`로 바꾼다.
`read` 줄에서 키를 붙여 넣고 Enter를 누른다. 명령 기록에 키가 남지 않는다.

```bash
P=salect-518504; R=asia-northeast3
read -rs KEY
printf '%s' "$KEY" | gcloud secrets create salect-dev-kakao-admin-key --data-file=- --project ${P}; unset KEY
gcloud secrets add-iam-policy-binding salect-dev-kakao-admin-key --project ${P} \
  --member=serviceAccount:salect-run-dev@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
gcloud run services update salect-server-dev --region ${R} --project ${P} \
  --update-secrets KAKAO_ADMIN_KEY=salect-dev-kakao-admin-key:latest
```

애플 값은 Apple Developer에서 확인한다. Bundle ID는 Identifiers, 팀 ID는 Membership, 키 ID와 `.p8` 파일은 Keys(Sign in with Apple 사용)에 있다.
개발 서버에는 아래 명령으로 등록했고 (2026-12-24), **운영에는 아직 등록하지 않았다.** 운영은 Secret `salect-apple-private-key`, 실행 계정 `salect-run`, 서비스 `salect-server`로 바꾼다.
`.p8`은 한 번만 내려받을 수 있다. 저장소 밖에 안전하게 보관하고, 내용을 고치지 않고 파일째 넣는다(줄바꿈이 있어야 한다).

```bash
P=salect-518504; R=asia-northeast3
gcloud secrets create salect-dev-apple-private-key --data-file=<.p8 파일 경로> --project ${P}
gcloud secrets add-iam-policy-binding salect-dev-apple-private-key --project ${P} \
  --member=serviceAccount:salect-run-dev@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
gcloud run services update salect-server-dev --region ${R} --project ${P} \
  --update-env-vars APPLE_BUNDLE_ID=<Bundle ID>,APPLE_TEAM_ID=<팀 ID>,APPLE_KEY_ID=<키 ID> \
  --update-secrets APPLE_PRIVATE_KEY=salect-dev-apple-private-key:latest
```

**카카오와 애플 값은 등록한 뒤 다시 배포해야 적용된다.** 트래픽이 기존 버전에 고정돼 있어 위 명령으로 만든 새 버전은 요청을 받지 않는다.

```bash
gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref develop   # 운영은 --ref main
```

이미지는 그대로 두고 설정만 적용하려면 재배포 대신 트래픽을 직접 넘겨도 된다(개발 서버 기준). 먼저 새 버전에 전용 URL을 붙여 확인한다.

```bash
P=salect-518504; R=asia-northeast3; SVC=salect-server-dev
REV=$(gcloud run services describe ${SVC} --region ${R} --project ${P} --format="value(status.latestCreatedRevisionName)")
gcloud run services update-traffic ${SVC} --region ${R} --project ${P} --set-tags check=${REV}
URL=$(gcloud run services describe ${SVC} --region ${R} --project ${P} --format=json \
  | jq -r '.status.traffic[] | select(.tag == "check") | .url')
curl -s "${URL}/actuator/health"   # status가 UP이어야 한다
curl -s "${URL}/api/v1/smoke"      # code가 A001이어야 한다
```

둘 다 맞으면 트래픽을 넘기고 태그를 지운다. 하나라도 다르면 첫 줄은 건너뛰고 태그만 지운다. 트래픽은 기존 버전에 그대로 있다.

```bash
gcloud run services update-traffic ${SVC} --region ${R} --project ${P} --to-revisions ${REV}=100
gcloud run services update-traffic ${SVC} --region ${R} --project ${P} --remove-tags check
```

## 배포

**자동**: `develop`에 push하면 개발 서버, `develop` → `main` 머지하면 운영 서버에 `deploy.yml`이 배포한다. 문서(`docs/`, `*.md`)만 바뀌면 배포하지 않는다.
smoke 테스트(`/actuator/health`가 UP, 보호된 API가 401 `A001`)를 통과해야 트래픽이 넘어간다. 실패하면 트래픽은 기존 버전 그대로다.

**같은 커밋 다시 배포**
```bash
gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref main      # 운영
gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref develop   # 개발
```

**롤백**: 이전 버전으로 트래픽만 돌린다 (이미지·DB는 그대로). 개발 서버는 서비스 이름만 `salect-server-dev`로 바꾼다.
```bash
gcloud run revisions list --service salect-server --region asia-northeast3 --project salect-518504
gcloud run services update-traffic salect-server --region asia-northeast3 --project salect-518504 \
  --to-revisions <이전-revision>=100
```
DB 스키마를 바꾼 배포(Flyway)를 롤백할 때는 이전 버전 코드가 새 스키마에서도 도는지 먼저 확인한다. Flyway는 자동으로 되돌리지 않는다.

## 예약 정리 작업

Cloud Scheduler가 매일 10:00(KST)에 `POST /internal/jobs/cleanup`을 부른다. 실패한 카카오 연결 끊기를 다시 시도하고, 만료된 가입 대기표와 Refresh Token을 지운다.
카카오 연결을 끊지 못한 채 30일이 지난 재시도 대상도 지운다. **DB가 꺼져 있으면 그날은 실패하고** 다음 날 다시 돈다.

개발에는 만들었고 (2026-12-23), **운영에는 아직 만들지 않았다.** 이 코드를 배포한 뒤 환경마다 한 번씩 아래 순서로 만든다(개발 서버 기준). 운영에서 바꿀 이름은 다음과 같다.

| | 개발 | 운영 |
|---|---|---|
| Secret | `salect-dev-job-token` | `salect-job-token` |
| 실행 계정 | `salect-run-dev` | `salect-run` |
| Cloud Run 서비스 | `salect-server-dev` | `salect-server` |
| Scheduler 작업 | `salect-dev-cleanup` | `salect-cleanup` |
| 주소 | `https://salect-server-dev-226054046865…` | `https://salect-server-226054046865…` |
| 재배포 브랜치 | `develop` | `main` |

1. 토큰을 만들어 서버에 연결한다. 토큰은 화면에 나오지 않는다.
   ```bash
   P=salect-518504; R=asia-northeast3
   openssl rand -hex 32 | tr -d '\n' | gcloud secrets create salect-dev-job-token --data-file=- --project ${P}
   gcloud secrets add-iam-policy-binding salect-dev-job-token --project ${P} \
     --member=serviceAccount:salect-run-dev@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   gcloud run services update salect-server-dev --region ${R} --project ${P} \
     --update-secrets JOB_TOKEN=salect-dev-job-token:latest
   ```
2. 다시 배포한다. 트래픽이 기존 버전에 고정돼 있어, 배포가 끝나야 토큰이 적용된다.
   ```bash
   gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref develop
   ```
3. 배포가 끝나면 Cloud Scheduler API를 켜고(프로젝트에 한 번) 작업을 만든다. `--format`을 빼면 만든 작업의 헤더에 있는 토큰이 화면에 나온다.
   ```bash
   P=salect-518504; R=asia-northeast3
   gcloud services enable cloudscheduler.googleapis.com --project ${P}
   gcloud scheduler jobs create http salect-dev-cleanup --location ${R} --project ${P} \
     --schedule="0 10 * * *" --time-zone="Asia/Seoul" --attempt-deadline=90s \
     --uri="https://salect-server-dev-226054046865.asia-northeast3.run.app/internal/jobs/cleanup" \
     --http-method=post \
     --headers="X-Job-Token=$(gcloud secrets versions access latest --secret=salect-dev-job-token --project ${P})" \
     --format="value(name,state)"
   ```
4. 한 번 직접 실행하고 결과를 확인한다. 실행은 바로 끝나지 않으므로 1분쯤 뒤에 확인한다.
   ```bash
   gcloud scheduler jobs run salect-dev-cleanup --location ${R} --project ${P} --format="value(name)"
   # Scheduler가 받은 응답. 204면 성공, 401이면 토큰이 다르거나 재배포 전, 500이면 아래 서버 로그를 본다
   gcloud logging read 'resource.type="cloud_scheduler_job" AND resource.labels.job_id="salect-dev-cleanup"' \
     --project ${P} --limit 5 --format='value(timestamp,severity,httpRequest.status)'
   # 작업별 건수와 카카오 실패 원인. "정리 작업 실패"가 나오면 그 시각의 전체 로그를 본다
   gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="salect-server-dev" AND (textPayload:"정리" OR textPayload:"연결 끊기")' \
     --project ${P} --limit 20 --format='value(timestamp,textPayload)'
   ```

- 비용: Scheduler 작업은 결제 계정당 3개까지 무료이고 이후 하나에 월 $0.10이다(2026-12-23 기준). 개발·운영 2개라 무료다.
- Scheduler 작업 설정을 볼 수 있는 프로젝트 권한자는 토큰도 볼 수 있다. 유출돼도 할 수 있는 일은 정리 작업 실행뿐이다.

## 운영진 가격 등록

운영진이 관측한 상품 가격을 CSV로 등록한다. `deploy/import-prices.py`가 파일을 검사해 `PUT /internal/admin/price-records`로 보낸다. Python 3.9 이상이면 되고 따로 설치할 것은 없다.

### 토큰 만들기 (환경마다 한 번)

개발에는 만들었고 (2026-12-23), **운영에는 아직 만들지 않았다.** `JOB_TOKEN`은 Scheduler 설정을 보는 사람에게도 보이므로 함께 쓰지 않고 따로 만든다. 이 코드를 배포한 뒤 아래 순서로 만든다(개발 서버 기준). 운영은 Secret `salect-admin-token`, 실행 계정 `salect-run`, 서비스 `salect-server`, 브랜치 `main`으로 바꾼다. 토큰은 화면에 나오지 않는다.

```bash
P=salect-518504; R=asia-northeast3
openssl rand -hex 32 | tr -d '\n' | gcloud secrets create salect-dev-admin-token --data-file=- --project ${P}
gcloud secrets add-iam-policy-binding salect-dev-admin-token --project ${P} \
  --member=serviceAccount:salect-run-dev@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
gcloud run services update salect-server-dev --region ${R} --project ${P} \
  --update-secrets ADMIN_TOKEN=salect-dev-admin-token:latest
```

다시 배포해야 토큰이 적용된다. 트래픽이 기존 버전에 고정돼 있다.

```bash
gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref develop
```

### 등록하기

1. 검사만 한다. 서버에 아무것도 보내지 않고 토큰도 필요 없다. 틀린 곳이 있으면 줄 번호와 이유가 모두 나온다. 통과하면 상품 수와 쿠폰 적용가 건수가 나오니 파일과 맞는지 본다.
   ```bash
   python3 deploy/import-prices.py <CSV 파일>
   ```
2. 통과하면 `--url`과 `--apply`를 붙여 보낸다. 토큰은 이 명령에만 환경변수로 넣는다. 화면과 명령 기록에 남지 않는다.
   ```bash
   P=salect-518504
   ADMIN_TOKEN="$(gcloud secrets versions access latest --secret=salect-dev-admin-token --project ${P})" \
     python3 deploy/import-prices.py <CSV 파일> --apply \
     --url https://salect-server-dev-226054046865.asia-northeast3.run.app
   ```

- 종료 코드는 성공 0, 실패 1, 명령을 잘못 썼으면 2다. 하나라도 틀리면 아무것도 등록하지 않는다.
- 다시 보내도 늘지 않는다. **가격을 잘못 넣었으면 고친 파일을 다시 보낸다.** 관측 일시의 날짜는 처음 보낸 그대로 둔다. 같은 상품·날짜의 운영진 가격만 새 값으로 바뀌고, 회원이 담은 기록은 그대로다. 잘못된 가격으로 바뀐 회원의 위시리스트 가격도 고친 가격으로 바뀐다. 그 사이 회원이 다른 가격을 캡처했으면 그 가격을 덮지 않는다. 응답을 받지 못했을 때도 같은 파일을 다시 보내면 된다.
- 브랜드나 상품명을 고쳐서 보내면 다른 상품으로 등록되고 옛 상품과 기록은 남는다. 지우는 기능은 없으니 보내기 전에 이름을 확인한다.
- 한 번에 500개까지다. 넘으면 나눠 보내지 않고 실패하므로 파일을 나눈다.
- CSV 파일은 저장소에 넣지 않는다(`.gitignore`에 `*.csv`가 있다).

CSV는 UTF-8이고 첫 줄이 열 이름이다. 아래 열만 쓰고 나머지는 무시한다. 순서는 상관없다.

| 열 | 값 |
|---|---|
| `브랜드` | 필수, 100자까지 |
| `상품명` | 필수, 200자까지. 끝이 `..`, `...`, `…`처럼 잘린 이름은 어느 상품인지 알 수 없어 받지 않는다. 전체 이름을 적는다 |
| `관측 일시` | 필수. 한국 시간 `2026-01-31 20:00` 형식이고 날짜만 쓴다. 2020-01-01부터 오늘까지 |
| `판매가` | 필수. 쉼표와 단위 없는 숫자, 1원부터 1억 원까지 |
| `쿠폰 적용가` | 열이 없거나 비어 있어도 된다. 판매가보다 클 수 없다. 이미 등록한 상품·날짜를 이 값 없이 다시 보내면 등록된 쿠폰 적용가가 지워진다 |

## 운영진 행사·쿠폰 등록

행사 하나와 그 행사의 장바구니 쿠폰 조건을 JSON 파일로 등록한다. 토큰은 [운영진 가격 등록](#토큰-만들기-환경마다-한-번)과 같은 것을 쓴다.

1. JSON 파일을 저장소 밖에 만든다. 아래는 형식을 보여 주려고 **지어낸 값**이다.
   ```json
   {
     "name": "예시 행사",
     "startsAt": "2030-01-01T00:00:00+09:00",
     "endsAt": "2030-01-08T00:00:00+09:00",
     "coupons": [
       {"code": "example-amount", "minAmount": 10000, "discountAmount": 1000, "isStackable": true,
        "validFrom": "2030-01-01T00:00:00+09:00", "validUntil": "2030-01-01T23:59:59+09:00"},
       {"code": "example-rate", "minCount": 2, "discountRate": 5, "maxDiscountAmount": 2000, "isStackable": false,
        "validFrom": "2030-01-02T00:00:00+09:00", "validUntil": "2030-01-02T23:59:59+09:00"}
     ]
   }
   ```
2. 행사 코드를 주소 끝에 붙여 보낸다(개발 서버 기준). 토큰은 화면과 명령 기록에 남지 않는다.
   ```bash
   P=salect-518504
   gcloud secrets versions access latest --secret=salect-dev-admin-token --project ${P} \
     | sed 's/^/X-Admin-Token: /' \
     | curl -sS -X PUT -H @- -H 'Content-Type: application/json' --data-binary @<JSON 파일> \
       -w '\n%{http_code}\n' \
       https://salect-server-dev-226054046865.asia-northeast3.run.app/internal/admin/events/<행사 코드>
   ```
3. `200`이면 저장된 값이 나온다. **보낸 값과 같은지 확인한다.** 이름을 잘못 적은 항목은 오류 없이 무시되어 `null`로 나온다. 시각은 UTC라 한국 시간보다 9시간 이르다.

- `400`이면 아무것도 바뀌지 않는다. 범위나 조건이 틀리면 `fieldErrors`에 항목과 이유가 나온다. JSON 형식이나 값의 종류(정수, `true`/`false`, 시각)가 틀리면 항목은 나오지 않는다. `401`이면 토큰이 다른 것이다.
- **같은 행사 코드로 다시 보내면 전체가 바뀐다.** 파일에서 뺀 쿠폰은 지워지고, `coupons`가 빈 목록이면 모두 지워진다. 한 쿠폰만 고칠 때도 모든 쿠폰을 보낸다.
- 쿠폰은 `code`로 구분한다. 고칠 때 `code`를 바꾸면 지우고 새로 만든 쿠폰이 된다.
- 행사를 지우는 기능은 없으니 보내기 전에 행사 코드를 확인한다.

| 항목 | 값 |
|---|---|
| 행사 코드, `code` | 필수. 영문 소문자, 숫자, `-`로 1~50자. `code`는 한 행사 안에서 겹칠 수 없다 |
| `name` | 필수, 100자까지 |
| `startsAt`, `endsAt`, `validFrom`, `validUntil` | 필수. `+09:00`처럼 시간대를 꼭 적는다. 2020년부터 2100년까지(UTC)이고 시작이 끝보다 빨라야 한다. `validUntil` 시각까지 쓸 수 있다. 초 아래는 버린다 |
| `coupons` | 필수. 50개까지 |
| `discountAmount`, `discountRate` | 둘 중 하나만. 할인액은 1원부터 1억 원까지, 할인율은 1~100 |
| `maxDiscountAmount` | 없어도 된다. `discountRate`가 있을 때만 쓴다. 1원부터 1억 원까지 |
| `minAmount`, `minCount` | 없어도 된다. 최소 주문 금액은 1원부터 1억 원까지, 최소 상품 개수는 1~100 |
| `isStackable` | 필수. 회원이 가진 쿠폰과 함께 쓸 수 있으면 `true` |

## 운영진 분류 규칙 등록

앱이 분류를 읽지 못했고 상품명에도 종류가 없을 때 브랜드와 모델명으로 분류를 채우는 규칙을 JSON 파일로 등록한다. 배포하지 않아도 다음 요청부터 쓴다. 토큰은 [운영진 가격 등록](#토큰-만들기-환경마다-한-번)과 같은 것을 쓴다.

1. JSON 파일을 저장소 밖에 만든다. 실제 브랜드와 모델명은 저장소에 적지 않는다. 아래는 형식을 보여 주려고 **지어낸 값**이다.
   ```json
   {
     "models": [
       {"brand": "구름상점", "model": "별빛 7", "category": "SHOES", "isBeforeWords": false}
     ],
     "brands": [
       {"brand": "바람상점", "category": "BAG", "isUsableWhenTruncated": true}
     ],
     "words": [
       {"brand": "구름상점", "namePart": "별털", "lastWord": "후디", "category": "OUTER"},
       {"brand": null, "namePart": "달털", "lastWord": "half zip", "category": "OUTER"}
     ]
   }
   ```
2. 보낸다(개발 서버 기준). 토큰은 화면과 명령 기록에 남지 않는다.
   ```bash
   P=salect-518504
   gcloud secrets versions access latest --secret=salect-dev-admin-token --project ${P} \
     | sed 's/^/X-Admin-Token: /' \
     | curl -sS -X PUT -H @- -H 'Content-Type: application/json' --data-binary @<JSON 파일> \
       -w '\n%{http_code}\n' \
       https://salect-server-dev-226054046865.asia-northeast3.run.app/internal/admin/category-rules
   ```
3. `200`이면 `{"modelCount": 1, "brandCount": 1, "wordCount": 2}`처럼 등록한 수가 나온다. **파일의 수와 같은지 확인한다.**

- **보낼 때마다 전체가 바뀐다.** 규칙 하나만 고칠 때도 모든 규칙을 보낸다. 세 목록을 모두 빈 목록으로 보내면 모든 규칙이 지워진다.
- `400`이면 아무것도 바뀌지 않는다. 조건이 같은 규칙이 둘이면 분류가 같아도 `400`이다. `401`이면 토큰이 다른 것이다.
- 이미 담긴 상품의 분류는 바뀌지 않고, 회원이 다시 캡처할 때 새 규칙으로 채운다. 앱이 읽었거나 회원이 바꾼 분류는 그대로다.
- 여러 규칙에 맞으면 파일에서 먼저 적은 것을 쓴다.

| 항목 | 값 |
|---|---|
| `models`, `brands`, `words` | 필수. 각각 1,000개까지 |
| `brand` | 100자까지. 캡처에 나오는 브랜드와 같아야 하고 영문 대소문자만 무시한다. `words`에서만 `null`일 수 있고, 그러면 모든 브랜드에 쓴다. **`words`에서 항목 이름을 잘못 적어도 `null`로 본다** |
| `model` | 필수, 100자까지. 한글 앞뒤와 띄어 적은 자리의 띄어쓰기, 영문 대소문자를 무시한다. `777`은 `777GR`에서 찾지만 `7777`과 `U777`에서는 찾지 않는다 |
| `namePart` | 필수, 100자까지. 이름 어디에든 있으면 된다. 띄어쓰기도 같아야 한다 |
| `lastWord` | 필수, 50자까지. 서버가 분류를 찾는 단어(`CategoryWords`의 1순위 단어)여야 한다. 다른 말을 적으면 쓰이지 않는다 |
| `category` | 필수. `TOP`, `OUTER`, `PANTS`, `DRESS_SKIRT`, `SHOES`, `BAG`, `ACCESSORY`, `ETC` |
| `isBeforeWords` | 필수. 모델명에 다른 종류의 단어가 들어 있어 상품명의 단어보다 먼저 봐야 하면 `true` |
| `isUsableWhenTruncated` | 필수. 이름이 `...`으로 잘렸을 때도 쓰면 `true`. 여러 종류를 파는 브랜드는 `false` |

## 운영진 앱 버전 등록

앱이 업데이트를 안내할 때 쓰는 버전과 스토어 주소를 플랫폼마다 등록한다. 배포하지 않아도 다음 조회부터 바로 쓴다. 토큰은 [운영진 가격 등록](#토큰-만들기-환경마다-한-번)과 같은 것을 쓴다.

1. 플랫폼(`IOS`, `ANDROID`)을 주소 끝에 붙여 보낸다(개발 서버 기준). 버전과 주소는 **지어낸 값**이다. 토큰은 화면과 명령 기록에 남지 않는다.
   ```bash
   P=salect-518504
   gcloud secrets versions access latest --secret=salect-dev-admin-token --project ${P} \
     | sed 's/^/X-Admin-Token: /' \
     | curl -sS -X PUT -H @- -H 'Content-Type: application/json' \
       --data '{"minimumVersion": "1.0.0", "latestVersion": "1.2.0", "storeUrl": "https://store.example.com/app"}' \
       -w '\n%{http_code}\n' \
       https://salect-server-dev-226054046865.asia-northeast3.run.app/internal/admin/app-versions/IOS
   ```
2. `200`이면 저장된 값이 나온다. **보낸 값과 같은지 확인한다.**

- **`minimumVersion`보다 낮은 앱은 업데이트해야만 쓸 수 있다.** `latestVersion`보다 낮은 앱에는 업데이트를 권한다. 새 버전을 스토어에서 받을 수 있게 된 뒤에 올린다.
- 세 값을 모두 보낸다. 잘못 올렸으면 고친 값을 다시 보낸다. 다른 플랫폼의 값은 바뀌지 않는다.
- 지우는 기능은 없다. 안내를 멈추려면 두 버전을 모두 `0.0.0`으로 보낸다.
- `400`이면 아무것도 바뀌지 않는다. 값이 틀리면 `fieldErrors`에 항목과 이유가 나온다. 플랫폼이나 JSON 형식이 틀리면 항목은 나오지 않는다. `401`이면 토큰이 다른 것이다.

| 항목 | 값 |
|---|---|
| `minimumVersion`, `latestVersion` | 필수. `1.2.3`처럼 점으로 나눈 숫자 세 개. 숫자마다 9자리까지이고 `01`처럼 0으로 시작할 수 없다. 앞뒤 공백도 안 된다. `minimumVersion`이 `latestVersion`보다 높을 수 없고, 비교는 숫자로 한다(`1.10.0`이 `1.9.0`보다 높다) |
| `storeUrl` | 필수. `https://`로 시작하는 주소, 500자까지. 한글과 공백은 `%`로 바꿔 적는다 |

## 심사용 데모 로그인

앱 심사자가 카카오·애플 계정 없이 아이디와 비밀번호로 데모 계정 하나에 로그인하게 한다. **심사하는 동안만 켠다.** 환경마다 따로 켜고 끄며, 아래는 개발 서버 기준이다. 운영에서 바꿀 이름은 다음과 같다.

| | 개발 | 운영 |
|---|---|---|
| Secret | `salect-dev-demo-login-password` | `salect-demo-login-password` |
| 실행 계정 | `salect-run-dev` | `salect-run` |
| Cloud Run 서비스 | `salect-server-dev` | `salect-server` |
| 재배포 브랜치 | `develop` | `main` |

아이디, 비밀번호, 예시 상품은 저장소에 적지 않는다.

### 비밀번호 만들기 (환경마다 한 번)

비밀번호는 화면에 나오지 않는다. 개발과 운영에 다른 값을 쓴다.

```bash
P=salect-518504
openssl rand -hex 24 | tr -d '\n' | gcloud secrets create salect-dev-demo-login-password --data-file=- --project ${P}
gcloud secrets add-iam-policy-binding salect-dev-demo-login-password --project ${P} \
  --member=serviceAccount:salect-run-dev@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
```

심사 메모에 적을 때는 클립보드로 복사한다(macOS).

```bash
gcloud secrets versions access latest --secret=salect-dev-demo-login-password --project ${P} | pbcopy
```

### 켜기

1. 예시 상품 JSON 파일을 저장소 밖에 만든다. 1~20개이고, 목록에서는 뒤에 적은 상품이 위에 나온다.
   ```json
   [
     {"brand": "브랜드", "name": "상품명", "category": "TOP", "subCategory": "니트", "salePrice": 10000}
   ]
   ```
   `name`과 `salePrice`(1원부터 1억 원까지, 정수)는 꼭 있어야 한다. `category`는 `TOP`, `OUTER`, `PANTS`, `DRESS_SKIRT`, `SHOES`, `BAG`, `ACCESSORY`, `ETC` 중 하나이고 없으면 `ETC`다. 다른 이름의 항목이 있으면 서버가 뜨지 않는다.
2. 서버에 연결한다. `^|^`는 JSON 안의 쉼표에서 값이 나뉘지 않게 구분 문자를 `|`로 바꾸는 표시다. 상품에 `|`를 쓰지 않는다.
   아이디는 `openssl rand -hex 8`로 만든 값처럼 추측하기 어려운 12자 이상으로 정한다. `demo`나 `reviewer`처럼 쉬우면 모르는 사람이 비밀번호를 일부러 틀려 심사자를 계속 잠글 수 있다.
   ```bash
   P=salect-518504; R=asia-northeast3
   ITEMS=$(jq -c . <예시 상품 JSON 파일>)
   gcloud run services update salect-server-dev --region ${R} --project ${P} \
     --update-env-vars "^|^DEMO_LOGIN_ENABLED=true|DEMO_LOGIN_ID=<아이디>|DEMO_LOGIN_ITEMS=${ITEMS}" \
     --update-secrets DEMO_LOGIN_PASSWORD=salect-dev-demo-login-password:latest
   ```
   값이 틀리면 새 버전이 뜨지 않아 이 명령이 실패한다. 기존 버전은 그대로 요청을 받는다. 이유는 [로그](#로그)에 나온다(비밀번호는 나오지 않는다). 틀린 값을 두면 다음 자동 배포도 실패하므로 바로 고치거나 끈다.
3. 다시 배포한다. **트래픽이 기존 버전에 고정돼 있어 이때 적용된다.** 재배포 대신 [트래픽을 직접 넘겨도](#인증-환경변수) 된다.
   ```bash
   gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref develop
   ```
4. 확인한다. 비밀번호는 화면과 명령 기록에 남지 않는다. `200`이면 켜진 것이고, `404`면 아직 적용되지 않은 것이다.
   ```bash
   gcloud secrets versions access latest --secret=salect-dev-demo-login-password --project ${P} \
     | jq -Rs '{loginId: "<아이디>", password: .}' \
     | curl -s -o /dev/null -w '%{http_code}\n' -H 'Content-Type: application/json' --data @- \
       https://salect-server-dev-226054046865.asia-northeast3.run.app/api/v1/auth/demo/login
   ```

### 끄기

끄고 나서도 다시 배포하거나 트래픽을 넘겨야 적용된다. 나머지 값은 지우지 않아도 된다.

```bash
P=salect-518504; R=asia-northeast3
gcloud run services update salect-server-dev --region ${R} --project ${P} \
  --update-env-vars DEMO_LOGIN_ENABLED=false
gh workflow run deploy.yml -R Central-MakeUs/salect-server --ref develop
```

- 끄면 새 로그인만 막힌다. 이미 로그인한 기기는 토큰을 재발급받으며 계속 쓸 수 있다. 데모 계정까지 없애려면 끄기 전에 데모 계정으로 로그인해 탈퇴한다.
- [롤백](#배포)하면 그 버전을 만들 때의 설정으로 돌아가 데모 로그인이 다시 켜질 수 있다. 롤백한 뒤 위 4번으로 `404`인지 확인한다. V8(데모 로그인) 이전 버전은 데모 계정을 구분하지 못해 데모 계정이 담은 가격도 공용 기록에 넣으므로, 롤백하기 전에 데모 계정으로 탈퇴한다.
- 비밀번호를 바꾸려면 `openssl rand -hex 24 | tr -d '\n' | gcloud secrets versions add salect-dev-demo-login-password --data-file=- --project ${P}`를 실행하고 다시 배포한다.
- 비밀번호를 연속으로 10번 틀리면 10분 동안 잠겨 맞는 비밀번호도 거부한다(A009). 아이디가 틀린 요청은 세지 않는다.
- 예시 상품은 데모 계정을 처음 만들 때와, 로그인할 때 위시리스트가 비어 있으면 담는다. 상품을 바꿨으면 데모 계정의 위시리스트를 비우고 다시 로그인한다.
- 데모 계정이 담거나 확인한 가격은 공용 가격 기록에 들어가지 않는다.
- 여러 심사자가 같은 계정을 쓰므로 한 명이 탈퇴하면 다른 사람도 다시 로그인해야 한다.

## DB 켜기 · 끄기

Cloud SQL은 켜져 있는 시간만큼 과금된다. **출시 전** 개발 기간에 밤·주말 동안 끄는 용도다.
꺼져 있는 동안 API는 DB 에러를 내고, 켜는 데 몇 분 걸린다. 인스턴스를 같이 쓰므로 **운영·개발 서버가 함께 멈춘다.** 앱 팀이 개발 서버로 테스트하는 시간에는 끄지 않는다.

```bash
gh workflow run db-power.yml -R Central-MakeUs/salect-server --ref main -f action=stop    # 끄기
gh workflow run db-power.yml -R Central-MakeUs/salect-server --ref main -f action=start   # 켜기
gh workflow run db-power.yml -R Central-MakeUs/salect-server --ref main -f action=status  # 상태
```

## 로그

```bash
gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="salect-server"' \
  --project salect-518504 --limit 50 --format='value(timestamp,textPayload)'
```
콘솔: Cloud Run → `salect-server` → 로그.

## 비용 · 성능 메모

- Cloud Run은 요청이 없으면 0대로 줄어 거의 과금되지 않는다. 대신 **첫 요청은 콜드 스타트 약 10초**가 걸린다.
  출시 시점에 최소 인스턴스를 1로 올리면 콜드 스타트가 없어진다(항상 1대분 과금):
  `gcloud run services update salect-server --min-instances 1 --region asia-northeast3 --project salect-518504`
- Cloud SQL `db-f1-micro`는 동시 접속 수가 적다. 그래서 Cloud Run 최대 3대 × 커넥션 풀 5로 묶어 두었다(`application-prod.yml`). 최대 인스턴스를 늘리면 풀 크기도 같이 본다.
- 결제 계정은 무료 체험 크레딧이다. 결제 → 크레딧에서 남은 금액과 만료일을 확인한다.

## 최초 세팅 (기록)

새 환경을 다시 만들 때의 순서다. 2026-12-22에 `salect-518504`에 이미 적용했다.

1. 콘솔에서 프로젝트를 만들고 결제 계정을 연결한다.
2. API·저장소·DB·Secret·실행 계정
   ```bash
   P=salect-518504; R=asia-northeast3
   gcloud services enable run.googleapis.com sqladmin.googleapis.com artifactregistry.googleapis.com \
     secretmanager.googleapis.com cloudbuild.googleapis.com iam.googleapis.com --project $P
   gcloud artifacts repositories create salect --repository-format=docker --location=$R --project $P
   gcloud sql instances create salect-db --project $P --database-version=POSTGRES_17 --edition=ENTERPRISE \
     --tier=db-f1-micro --region=$R --storage-type=SSD --storage-size=10GB --storage-auto-increase \
     --backup-start-time=18:00 --deletion-protection
   gcloud sql databases create salect --instance=salect-db --project $P
   # 비밀번호는 랜덤으로 만들어 Secret에만 넣는다 (화면에 출력하지 않는다)
   PW=$(openssl rand -base64 33 | tr -d '/+=\n' | cut -c1-32)
   printf '%s' "$PW" | gcloud secrets create salect-db-password --data-file=- --project $P
   gcloud sql users create salect --instance=salect-db --password="$PW" --project $P; unset PW
   gcloud iam service-accounts create salect-run --project $P
   gcloud projects add-iam-policy-binding $P --member=serviceAccount:salect-run@$P.iam.gserviceaccount.com \
     --role=roles/cloudsql.client --condition=None
   gcloud secrets add-iam-policy-binding salect-db-password --project $P \
     --member=serviceAccount:salect-run@$P.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   # Access Token 서명 키
   openssl rand -base64 48 | tr -d '\n' | gcloud secrets create salect-jwt-secret --data-file=- --project $P
   gcloud secrets add-iam-policy-binding salect-jwt-secret --project $P \
     --member=serviceAccount:salect-run@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   ```
3. 첫 배포 (Cloud Run 서비스 생성 — 이후 배포는 deploy.yml이 이 설정을 이어받는다)
   ```bash
   gcloud builds submit --project $P --region $R --tag $R-docker.pkg.dev/$P/salect/salect-server:init .
   gcloud run deploy salect-server --project $P --region $R \
     --image $R-docker.pkg.dev/$P/salect/salect-server:init \
     --service-account salect-run@$P.iam.gserviceaccount.com --allow-unauthenticated \
     --cpu 1 --memory 1Gi --min-instances 0 --max-instances 3 --cpu-boost --timeout 60 \
     --set-env-vars "SPRING_PROFILES_ACTIVE=prod,DB_USERNAME=salect,DB_URL=jdbc:postgresql:///salect?cloudSqlInstance=$P:$R:salect-db&socketFactory=com.google.cloud.sql.postgres.SocketFactory" \
     --set-secrets DB_PASSWORD=salect-db-password:latest,JWT_SECRET=salect-jwt-secret:latest
   ```
4. 개발 환경 (같은 인스턴스에 DB·사용자·Secret·실행 계정·서비스를 따로 만든다)
   ```bash
   gcloud sql databases create salect_dev --instance=salect-db --project $P
   PW=$(openssl rand -base64 33 | tr -d '/+=\n' | cut -c1-32)
   printf '%s' "$PW" | gcloud secrets create salect-dev-db-password --data-file=- --project $P
   gcloud sql users create salect_dev --instance=salect-db --password="$PW" --project $P; unset PW
   gcloud iam service-accounts create salect-run-dev --project $P
   gcloud projects add-iam-policy-binding $P --member=serviceAccount:salect-run-dev@$P.iam.gserviceaccount.com \
     --role=roles/cloudsql.client --condition=None
   gcloud secrets add-iam-policy-binding salect-dev-db-password --project $P \
     --member=serviceAccount:salect-run-dev@$P.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   openssl rand -base64 48 | tr -d '\n' | gcloud secrets create salect-dev-jwt-secret --data-file=- --project $P
   gcloud secrets add-iam-policy-binding salect-dev-jwt-secret --project $P \
     --member=serviceAccount:salect-run-dev@${P}.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   # zsh에서는 "$P:a…"가 경로 수식자로 해석되므로 반드시 ${P}로 감싼다
   gcloud run deploy salect-server-dev --project $P --region $R --image <이미지> \
     --service-account salect-run-dev@${P}.iam.gserviceaccount.com --allow-unauthenticated \
     --cpu 1 --memory 1Gi --min-instances 0 --max-instances 1 --cpu-boost --timeout 60 \
     --set-env-vars "SPRING_PROFILES_ACTIVE=dev,DB_USERNAME=salect_dev,DB_URL=jdbc:postgresql:///salect_dev?cloudSqlInstance=${P}:${R}:salect-db&socketFactory=com.google.cloud.sql.postgres.SocketFactory" \
     --set-secrets DB_PASSWORD=salect-dev-db-password:latest,JWT_SECRET=salect-dev-jwt-secret:latest
   ```
5. GitHub Actions 연결: `bash deploy/setup-gcp.sh` → 출력된 값을 저장소 Variables(`GCP_WIF_PROVIDER`, `GCP_DEPLOY_SA`, `GCP_DEPLOY_SA_DEV`)에 등록
