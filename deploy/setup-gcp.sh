#!/usr/bin/env bash
#
# GitHub Actions가 GCP에 키 파일 없이 배포할 수 있게 설정한다. 다시 실행해도 안전하다.
#   - 운영 배포 계정 salect-deployer     : main 브랜치 workflow만 빌릴 수 있다 (운영 배포·DB 전원 제어)
#   - 개발 배포 계정 salect-deployer-dev : develop 브랜치 workflow만 빌릴 수 있다 (dev 서비스 배포만)
#   - Workload Identity Federation: 이 저장소의 main·develop 브랜치 토큰만 받는다
#
# 전제: Cloud Run(salect-server, salect-server-dev), Cloud SQL(salect-db), Artifact Registry(salect),
#       실행 계정(salect-run, salect-run-dev)은 이미 있다. (deploy/README.md "최초 세팅" 참고)
#
# 실행: bash deploy/setup-gcp.sh

set -euo pipefail

PROJECT_ID="${PROJECT_ID:-salect-518504}"
REGION="asia-northeast3"
GITHUB_REPO="Central-MakeUs/salect-server"
AR_REPO="salect"
DEV_SERVICE="salect-server-dev"

PROD_DEPLOY_SA_NAME="salect-deployer"
DEV_DEPLOY_SA_NAME="salect-deployer-dev"
POOL_ID="github-actions"
PROVIDER_ID="salect-server"
DB_POWER_ROLE_ID="salectDbPower"

PROJECT_NUMBER=$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')
sa() { echo "$1@${PROJECT_ID}.iam.gserviceaccount.com"; }
PROD_DEPLOY_SA=$(sa "$PROD_DEPLOY_SA_NAME")
DEV_DEPLOY_SA=$(sa "$DEV_DEPLOY_SA_NAME")
POOL="projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/${POOL_ID}"

g() { gcloud --project "$PROJECT_ID" --quiet "$@"; }
# 방금 만든 서비스 계정은 IAM 전체에 반영되기까지 1분 안팎 걸린다. 그동안 권한 설정이 실패하므로 기다렸다 다시 한다.
retry() {
    for attempt in 1 2 3 4 5 6; do
        "$@" && return 0
        echo "  …반영 대기 중 (${attempt}/6), 10초 뒤 다시 시도"
        sleep 10
    done
    return 1
}
ensure_sa() {
    if ! g iam service-accounts describe "$(sa "$1")" >/dev/null 2>&1; then
        g iam service-accounts create "$1" --display-name="$2"
    fi
}

echo "▶ 프로젝트: $PROJECT_ID ($PROJECT_NUMBER)"

# ---- 운영 배포 계정 ----
ensure_sa "$PROD_DEPLOY_SA_NAME" "SALECT GitHub Actions 배포용 (prod)"
# Cloud Run 새 버전 배포·트래픽 전환 (서비스 삭제나 공개 범위 변경은 못 한다)
retry g projects add-iam-policy-binding "$PROJECT_ID" \
    --member="serviceAccount:$PROD_DEPLOY_SA" --role=roles/run.developer --condition=None >/dev/null
retry g artifacts repositories add-iam-policy-binding "$AR_REPO" --location="$REGION" \
    --member="serviceAccount:$PROD_DEPLOY_SA" --role=roles/artifactregistry.writer >/dev/null
retry g iam service-accounts add-iam-policy-binding "$(sa salect-run)" \
    --member="serviceAccount:$PROD_DEPLOY_SA" --role=roles/iam.serviceAccountUser >/dev/null

# db-power.yml: Cloud SQL 켜기·끄기만 할 수 있는 커스텀 역할 (등급 변경·삭제 권한 없는 cloudsql.editor 대신)
if ! g iam roles describe "$DB_POWER_ROLE_ID" >/dev/null 2>&1; then
    g iam roles create "$DB_POWER_ROLE_ID" --title="SALECT DB 전원 제어" \
        --permissions=cloudsql.instances.get,cloudsql.instances.update --stage=GA >/dev/null
fi
retry g projects add-iam-policy-binding "$PROJECT_ID" \
    --member="serviceAccount:$PROD_DEPLOY_SA" --role="projects/$PROJECT_ID/roles/$DB_POWER_ROLE_ID" \
    --condition=None >/dev/null
echo "✔ 운영 배포 계정 $PROD_DEPLOY_SA_NAME (Cloud Run 배포, 이미지 업로드, DB 전원 제어)"

# ---- 개발 배포 계정: dev 서비스 하나에만 배포할 수 있다 ----
ensure_sa "$DEV_DEPLOY_SA_NAME" "SALECT GitHub Actions 배포용 (dev)"
retry g run services add-iam-policy-binding "$DEV_SERVICE" --region="$REGION" \
    --member="serviceAccount:$DEV_DEPLOY_SA" --role=roles/run.developer >/dev/null
retry g artifacts repositories add-iam-policy-binding "$AR_REPO" --location="$REGION" \
    --member="serviceAccount:$DEV_DEPLOY_SA" --role=roles/artifactregistry.writer >/dev/null
retry g iam service-accounts add-iam-policy-binding "$(sa salect-run-dev)" \
    --member="serviceAccount:$DEV_DEPLOY_SA" --role=roles/iam.serviceAccountUser >/dev/null
echo "✔ 개발 배포 계정 $DEV_DEPLOY_SA_NAME ($DEV_SERVICE 배포, 이미지 업로드)"

# ---- Workload Identity Federation ----
if ! g iam workload-identity-pools describe "$POOL_ID" --location=global >/dev/null 2>&1; then
    g iam workload-identity-pools create "$POOL_ID" --location=global --display-name="GitHub Actions"
fi
# 토큰은 이 저장소의 main·develop 브랜치에서 돈 workflow만 받는다
CONDITION="assertion.repository=='${GITHUB_REPO}' && (assertion.ref=='refs/heads/main' || assertion.ref=='refs/heads/develop')"
if ! g iam workload-identity-pools providers describe "$PROVIDER_ID" \
    --location=global --workload-identity-pool="$POOL_ID" >/dev/null 2>&1; then
    g iam workload-identity-pools providers create-oidc "$PROVIDER_ID" \
        --location=global --workload-identity-pool="$POOL_ID" \
        --display-name="salect-server" \
        --issuer-uri="https://token.actions.githubusercontent.com" \
        --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository,attribute.ref=assertion.ref" \
        --attribute-condition="$CONDITION"
else
    g iam workload-identity-pools providers update-oidc "$PROVIDER_ID" \
        --location=global --workload-identity-pool="$POOL_ID" \
        --display-name="salect-server" --attribute-condition="$CONDITION" >/dev/null
fi
echo "✔ Workload Identity ($POOL_ID/$PROVIDER_ID, 조건: $CONDITION)"

# 브랜치별로 빌릴 수 있는 계정을 나눈다. develop 토큰으로는 운영 계정을 빌릴 수 없다.
# (이전 버전이 걸어 둔 "저장소 전체 → 운영 계정" 연결은 develop까지 열리므로 지운다)
g iam service-accounts remove-iam-policy-binding "$PROD_DEPLOY_SA" \
    --member="principalSet://iam.googleapis.com/${POOL}/attribute.repository/${GITHUB_REPO}" \
    --role=roles/iam.workloadIdentityUser >/dev/null 2>&1 || true
retry g iam service-accounts add-iam-policy-binding "$PROD_DEPLOY_SA" \
    --member="principalSet://iam.googleapis.com/${POOL}/attribute.ref/refs/heads/main" \
    --role=roles/iam.workloadIdentityUser >/dev/null
retry g iam service-accounts add-iam-policy-binding "$DEV_DEPLOY_SA" \
    --member="principalSet://iam.googleapis.com/${POOL}/attribute.ref/refs/heads/develop" \
    --role=roles/iam.workloadIdentityUser >/dev/null
echo "✔ main → $PROD_DEPLOY_SA_NAME, develop → $DEV_DEPLOY_SA_NAME"

cat <<EOF

완료. GitHub 저장소 Settings → Secrets and variables → Actions → Variables 에 아래 값을 등록한다.
(비밀값이 아니므로 Secrets가 아니라 Variables에 넣는다. 이미 있는 값은 그대로 두면 된다)

  GCP_WIF_PROVIDER  = ${POOL}/providers/${PROVIDER_ID}
  GCP_DEPLOY_SA     = $PROD_DEPLOY_SA
  GCP_DEPLOY_SA_DEV = $DEV_DEPLOY_SA

gh로 등록하려면:
  gh variable set GCP_WIF_PROVIDER  -R $GITHUB_REPO --body "${POOL}/providers/${PROVIDER_ID}"
  gh variable set GCP_DEPLOY_SA     -R $GITHUB_REPO --body "$PROD_DEPLOY_SA"
  gh variable set GCP_DEPLOY_SA_DEV -R $GITHUB_REPO --body "$DEV_DEPLOY_SA"
EOF
