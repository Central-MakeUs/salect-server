#!/usr/bin/env bash
#
# GitHub Actions가 GCP에 키 파일 없이 배포할 수 있게 한 번만 설정한다. 다시 실행해도 안전하다.
#   - 배포용 서비스 계정 salect-deployer (최소 권한)
#   - Workload Identity Federation: 이 저장소의 main 브랜치 workflow만 배포 계정을 빌릴 수 있다
#
# 전제: Cloud Run(salect-server), Cloud SQL(salect-db), Artifact Registry(salect),
#       실행용 서비스 계정(salect-run)은 이미 있다. (deploy/README.md "최초 세팅" 참고)
#
# 실행: bash deploy/setup-gcp.sh

set -euo pipefail

PROJECT_ID="${PROJECT_ID:-salect-518504}"
REGION="asia-northeast3"
GITHUB_REPO="Central-MakeUs/salect-server"
AR_REPO="salect"

DEPLOY_SA_NAME="salect-deployer"
RUNTIME_SA_NAME="salect-run"
POOL_ID="github-actions"
PROVIDER_ID="salect-server"
DB_POWER_ROLE_ID="salectDbPower"

PROJECT_NUMBER=$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')
DEPLOY_SA="${DEPLOY_SA_NAME}@${PROJECT_ID}.iam.gserviceaccount.com"
RUNTIME_SA="${RUNTIME_SA_NAME}@${PROJECT_ID}.iam.gserviceaccount.com"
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

echo "▶ 프로젝트: $PROJECT_ID ($PROJECT_NUMBER)"

# ---- 배포용 서비스 계정 ----
if ! g iam service-accounts describe "$DEPLOY_SA" >/dev/null 2>&1; then
    g iam service-accounts create "$DEPLOY_SA_NAME" --display-name="SALECT GitHub Actions 배포용"
fi
echo "✔ 서비스 계정 $DEPLOY_SA"

# Cloud Run 새 버전 배포·트래픽 전환 (서비스 삭제나 공개 범위 변경은 못 한다)
retry g projects add-iam-policy-binding "$PROJECT_ID" \
    --member="serviceAccount:$DEPLOY_SA" --role=roles/run.developer --condition=None >/dev/null
# 이미지 업로드는 salect 저장소에만
retry g artifacts repositories add-iam-policy-binding "$AR_REPO" --location="$REGION" \
    --member="serviceAccount:$DEPLOY_SA" --role=roles/artifactregistry.writer >/dev/null
# 새 버전을 실행용 계정(salect-run)으로 띄우는 것만 허용
retry g iam service-accounts add-iam-policy-binding "$RUNTIME_SA" \
    --member="serviceAccount:$DEPLOY_SA" --role=roles/iam.serviceAccountUser >/dev/null
echo "✔ 배포 권한 (run.developer, artifactregistry.writer, salect-run actAs)"

# db-power.yml: Cloud SQL 켜기·끄기만 할 수 있는 커스텀 역할 (등급 변경·삭제 권한 없는 cloudsql.editor 대신)
if ! g iam roles describe "$DB_POWER_ROLE_ID" >/dev/null 2>&1; then
    g iam roles create "$DB_POWER_ROLE_ID" --title="SALECT DB 전원 제어" \
        --permissions=cloudsql.instances.get,cloudsql.instances.update --stage=GA >/dev/null
fi
retry g projects add-iam-policy-binding "$PROJECT_ID" \
    --member="serviceAccount:$DEPLOY_SA" --role="projects/$PROJECT_ID/roles/$DB_POWER_ROLE_ID" \
    --condition=None >/dev/null
echo "✔ DB 전원 제어 권한 (커스텀 역할 $DB_POWER_ROLE_ID)"

# ---- Workload Identity Federation ----
if ! g iam workload-identity-pools describe "$POOL_ID" --location=global >/dev/null 2>&1; then
    g iam workload-identity-pools create "$POOL_ID" --location=global --display-name="GitHub Actions"
fi
# 토큰을 받을 수 있는 건 이 저장소의 main 브랜치에서 돈 workflow뿐이다
CONDITION="assertion.repository=='${GITHUB_REPO}' && assertion.ref=='refs/heads/main'"
if ! g iam workload-identity-pools providers describe "$PROVIDER_ID" \
    --location=global --workload-identity-pool="$POOL_ID" >/dev/null 2>&1; then
    g iam workload-identity-pools providers create-oidc "$PROVIDER_ID" \
        --location=global --workload-identity-pool="$POOL_ID" \
        --display-name="salect-server (main)" \
        --issuer-uri="https://token.actions.githubusercontent.com" \
        --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository,attribute.ref=assertion.ref" \
        --attribute-condition="$CONDITION"
else
    g iam workload-identity-pools providers update-oidc "$PROVIDER_ID" \
        --location=global --workload-identity-pool="$POOL_ID" \
        --attribute-condition="$CONDITION" >/dev/null
fi
echo "✔ Workload Identity ($POOL_ID/$PROVIDER_ID, 조건: $CONDITION)"

PRINCIPAL="principalSet://iam.googleapis.com/projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/${POOL_ID}/attribute.repository/${GITHUB_REPO}"
retry g iam service-accounts add-iam-policy-binding "$DEPLOY_SA" \
    --member="$PRINCIPAL" --role=roles/iam.workloadIdentityUser >/dev/null
echo "✔ $GITHUB_REPO → $DEPLOY_SA_NAME 연결"

PROVIDER="projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/${POOL_ID}/providers/${PROVIDER_ID}"
cat <<EOF

완료. GitHub 저장소 Settings → Secrets and variables → Actions → Variables 에 아래 두 값을 등록한다.
(비밀값이 아니므로 Secrets가 아니라 Variables에 넣는다)

  GCP_WIF_PROVIDER = $PROVIDER
  GCP_DEPLOY_SA    = $DEPLOY_SA

gh로 등록하려면:
  gh variable set GCP_WIF_PROVIDER -R $GITHUB_REPO --body "$PROVIDER"
  gh variable set GCP_DEPLOY_SA    -R $GITHUB_REPO --body "$DEPLOY_SA"
EOF
