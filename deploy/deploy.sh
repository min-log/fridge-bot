#!/usr/bin/env bash
# 서버에서 실행: ./deploy.sh <이미지 태그(커밋 SHA)>
# 새 이미지를 받아 띄우고 헬스 체크를 기다린다. 실패하면 직전 태그로 되돌리고 실패로 끝낸다.
set -euo pipefail
cd "$(dirname "$0")"

TAG="${1:?사용법: ./deploy.sh <이미지 태그>}"
PREVIOUS="$(cat .deployed-tag 2>/dev/null || true)"

up() {
	IMAGE_TAG="$1" docker compose pull --quiet web app
	IMAGE_TAG="$1" docker compose up -d --remove-orphans
}

# 앱이 준비됐는지 서버 안에서 확인한다 (/actuator는 밖으로 열지 않음). 첫 실행은 Flyway 마이그레이션 때문에 오래 걸릴 수 있다
healthy() {
	for _ in $(seq 1 60); do
		if IMAGE_TAG="$1" docker compose exec -T web wget -qO- http://app:8080/actuator/health/readiness 2>/dev/null | grep -q '"UP"'; then
			return 0
		fi
		sleep 3
	done
	return 1
}

echo "배포: ${PREVIOUS:-(처음)} -> $TAG"
up "$TAG"
if healthy "$TAG"; then
	echo "$TAG" > .deployed-tag
	docker image prune -f > /dev/null
	echo "배포 성공: $TAG"
	exit 0
fi

echo "헬스 체크 실패: $TAG" >&2
IMAGE_TAG="$TAG" docker compose logs --tail 80 app >&2 || true
if [ -n "$PREVIOUS" ]; then
	echo "되돌림: $PREVIOUS" >&2
	up "$PREVIOUS"
	healthy "$PREVIOUS" && echo "되돌림 성공: $PREVIOUS" >&2 || echo "되돌린 버전도 헬스 체크 실패" >&2
fi
exit 1
