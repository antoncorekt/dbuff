#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SNAPSHOT_QUERY='SELECT patch, snapshot_date, pair_rows FROM windrun_snapshot'

usage() {
  echo "Usage: $0 local|prod <file.sql>" >&2
  exit 2
}

load_local() {
  local file="$1"
  if [ "$(docker inspect -f '{{.State.Running}}' dbuff-postgres 2>/dev/null || true)" != "true" ]; then
    echo "error: container dbuff-postgres is not running" >&2
    exit 1
  fi
  docker exec -i dbuff-postgres psql -U postgres -d dbuff -v ON_ERROR_STOP=1 -1 -f - < "$file"
  docker exec dbuff-postgres psql -U postgres -d dbuff -c "$SNAPSHOT_QUERY"
}

load_prod() {
  local file="$1" name account backup_out
  if [ "${AWS_PROFILE:-}" != "dbuff" ]; then
    echo "error: set AWS_PROFILE=dbuff" >&2
    exit 1
  fi
  export AWS_REGION="${AWS_REGION:-eu-north-1}"

  backup_out="$("$ROOT/infrastructure/cloudformation/deploy.sh" backup-now)"
  echo "$backup_out"
  if ! grep -q '^Success' <<< "$backup_out"; then
    echo "error: backup did not report Success, nothing was loaded" >&2
    exit 1
  fi

  REGION="$AWS_REGION"
  STACK_NAME="${STACK_NAME:-dbuff}"
  INSTANCE="$(aws cloudformation describe-stack-resources --stack-name "$STACK_NAME" \
    --region "$REGION" \
    --query "StackResources[?LogicalResourceId=='AppInstance'].PhysicalResourceId" \
    --output text)"
  # shellcheck source=../lib/ssm.sh
  source "$ROOT/scripts/lib/ssm.sh"

  account="$(aws sts get-caller-identity --query Account --output text)"
  name="windrun-$(date +%Y%m%d-%H%M%S).sql"
  # Global: the EXIT trap runs after this function has returned, when its locals are gone.
  UPLOAD="s3://dbuff-deploy-${account}/windrun/${name}"

  trap 'aws s3 rm "$UPLOAD" --region "$REGION" >/dev/null 2>&1 || true' EXIT
  log "uploading $name"
  aws s3 cp "$file" "$UPLOAD" --region "$REGION"

  run_ssm "windrun snapshot load" "set -e
trap 'rm -f /tmp/${name}' EXIT
aws s3 cp ${UPLOAD} /tmp/${name} --region ${REGION}
sudo -u postgres psql -d dbuff -v ON_ERROR_STOP=1 -1 -f /tmp/${name}
sudo -u postgres psql -d dbuff -c '${SNAPSHOT_QUERY}'"
}

[ $# -eq 2 ] || usage
mode="$1"
file="$2"
[ -f "$file" ] || { echo "error: no such file: $file" >&2; exit 2; }

case "$mode" in
  local) load_local "$file" ;;
  prod) load_prod "$file" ;;
  *) usage ;;
esac
