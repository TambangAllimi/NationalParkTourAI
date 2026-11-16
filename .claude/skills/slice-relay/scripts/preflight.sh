#!/usr/bin/env bash
# slice-relay preflight — 읽기 전용 점검. 아무것도 수정하지 않는다.
# 사용법: bash preflight.sh <worktree-path> [base-ref]
#   base-ref 기본값: feature/server-init 과의 merge-base
set -u

WT="${1:?usage: preflight.sh <worktree-path> [base-ref]}"
cd "$WT" || { echo "ERROR: cannot cd to $WT"; exit 2; }

BRANCH=$(git rev-parse --abbrev-ref HEAD)
HEAD_SHA=$(git rev-parse --short HEAD)
BASE="${2:-$(git merge-base HEAD feature/server-init)}"
BASE_SHA=$(git rev-parse --short "$BASE")
if [ -z "${2:-}" ] && git merge-base --is-ancestor HEAD feature/server-init 2>/dev/null; then
  echo "NOTE: 이 브랜치는 이미 feature/server-init 에 머지됐다. 기본 base 로는 diff 가 비므로"
  echo "      슬라이스 분기점(예: 첫 커밋의 부모)을 두 번째 인자로 넘겨 다시 실행한다."
fi

echo "== 브랜치/커밋"
echo "worktree : $WT"
echo "branch   : $BRANCH"
echo "head     : $HEAD_SHA"
echo "base     : $BASE_SHA"
echo "commits  : $(git rev-list --count "$BASE"..HEAD) (base..head)"
git log --oneline "$BASE"..HEAD

CHANGED=$(git diff --name-only "$BASE"..HEAD)

echo
echo "== 변경 경로 요약 (base..head, 상위 디렉터리별 파일 수)"
echo "$CHANGED" | sed -E 's#^(server/src/(main|test)/java/com/npjourney/[^/]+(/[^/]+)?)/.*#\1#; s#^(docs/[^/]+)/.*#\1#' | sort | uniq -c

echo
echo "== 핫스팟 변경 (있으면 통합 요청 또는 허용된 예외인지 확인)"
HOT=$(echo "$CHANGED" | grep -E 'build\.gradle$|settings\.gradle$|/ErrorCode\.java$|/application[^/]*\.ya?ml$|db/migration/V1__|/SecurityConfig\.java$|^docs/adr/README\.md$|^\.claude/|^web/' || true)
if [ -z "$HOT" ]; then echo "(없음)"; else echo "$HOT"; fi

echo
echo "== 타 팀 소유 패키지 변경 (place, theme, record, pipeline/llm|search|client)"
OTHER=$(echo "$CHANGED" | grep -E 'com/npjourney/(place|theme|record)/|com/npjourney/pipeline/(llm|search|client)/' || true)
if [ -z "$OTHER" ]; then echo "(없음)"; else echo "$OTHER"; fi

echo
echo "== Flyway 마이그레이션 추가"
MIG=$(echo "$CHANGED" | grep -E 'db/migration/V' || true)
if [ -z "$MIG" ]; then echo "(없음)"; else echo "$MIG"; fi

echo
echo "== 커밋에 섞인 .claude 변경 (base..head)"
CL=$(echo "$CHANGED" | grep -E '^\.claude/' || true)
if [ -z "$CL" ]; then echo "(없음)"; else echo "$CL"; fi

echo
echo "== 작업 트리 미커밋 변경"
DIRTY=$(git status --short)
if [ -z "$DIRTY" ]; then echo "(깨끗함)"; else echo "$DIRTY"; fi

echo
echo "== Docker"
if docker info >/dev/null 2>&1; then echo "running"; else echo "NOT RUNNING — Testcontainers 테스트가 실패한다"; fi
