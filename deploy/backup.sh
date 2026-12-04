#!/usr/bin/env bash
# DB 백업: 서버 cron으로 매일 실행하고 최근 7개를 남긴다.
#   crontab 예: 30 4 * * * /home/ubuntu/fridge-bot/backup.sh >> /home/ubuntu/fridge-bot/backups/backup.log 2>&1
# 복원: gunzip -c backups/<파일>.sql.gz | docker compose exec -T postgres psql -U fridgebot -d fridgebot
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p backups
IMAGE_TAG="$(cat .deployed-tag)" docker compose exec -T postgres pg_dump -U fridgebot -d fridgebot --no-owner \
	| gzip > "backups/fridgebot-$(date +%Y%m%d-%H%M).sql.gz"
find backups -name 'fridgebot-*.sql.gz' | sort -r | tail -n +8 | xargs -r rm --
echo "$(date '+%F %T') 백업 완료"
