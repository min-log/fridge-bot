# 운영 배포

main에 들어온 변경은 GitHub Actions(`.github/workflows/deploy.yml`)가 서버에 올린다.

```
테스트(백엔드·프론트) → 이미지 2개 빌드·GHCR 푸시 → SSH로 서버의 deploy.sh 실행 → 헬스 체크
                                                                     └ 실패하면 직전 태그로 되돌림
```

| 파일 | 하는 일 |
|---|---|
| `../backend/Dockerfile` | 백엔드 이미지 `ghcr.io/min-log/fridge-bot-app` |
| `web.Dockerfile`, `Caddyfile` | 프론트 빌드 + Caddy 이미지 `ghcr.io/min-log/fridge-bot-web`. HTTPS, 정적 파일, `/api`·`/oauth2`·`/login/oauth2` 프록시 |
| `compose.yaml` | 서버에서 web·app·postgres·redis를 띄움 (메모리 상한 포함) |
| `deploy.sh` | 이미지 받기 → 띄우기 → `/actuator/health/readiness` 확인 → 실패 시 되돌림 |
| `backup.sh` | DB를 `backups/`에 gzip으로 덤프, 최근 7개 보관 |
| `server.env.example` | 서버 `.env` 양식 |

## 처음 한 번 (서버 준비)

1. **Lightsail 인스턴스**: Ubuntu, 2GB 메모리. 고정 IP를 붙이고 방화벽에서 TCP 22·80·443을 연다.
2. **도메인**: DNS A 레코드를 고정 IP로 지정한다. Caddy가 처음 뜰 때 이 도메인으로 인증서를 받는다.
3. **Docker 설치** (서버에서):
   ```bash
   curl -fsSL https://get.docker.com | sudo sh
   sudo usermod -aG docker $USER   # 다시 로그인
   ```
4. **스왑 1GB** (빌드는 GitHub에서 하지만, 2GB 서버에서 메모리가 튈 때 대비):
   ```bash
   sudo fallocate -l 1G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
   echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
   ```
5. **`.env`**: `mkdir ~/fridge-bot`, `server.env.example`을 `~/fridge-bot/.env`로 복사해 값을 채우고 `chmod 600 ~/fridge-bot/.env`. VAPID 키(유통기한 알림)는 내 컴퓨터의 `backend`에서 `./gradlew vapidKeys`로 만든 두 줄을 넣는다.
6. **소셜 로그인 콜백 등록**: 구글·카카오 개발자 콘솔에 `https://{DOMAIN}/login/oauth2/code/google`, `.../kakao`를 추가한다. 카카오는 사이트 도메인에 `https://{DOMAIN}`도 등록한다.
7. **배포용 SSH 키**: 내 컴퓨터에서 배포 전용 키를 만들고 공개키를 서버에 등록한다.
   ```bash
   ssh-keygen -t ed25519 -f fridge-deploy -C fridge-bot-deploy -N ''
   ssh-copy-id -i fridge-deploy.pub ubuntu@{고정 IP}
   ssh-keyscan {고정 IP}             # DEPLOY_KNOWN_HOSTS 값
   ```
8. **GitHub 저장소 설정** → Settings → Environments → `production`을 만들고 Secrets를 넣는다.

   | 이름 | 값 |
   |---|---|
   | `DEPLOY_HOST` | 고정 IP (또는 도메인) |
   | `DEPLOY_USER` | `ubuntu` |
   | `DEPLOY_SSH_KEY` | `fridge-deploy` 개인키 내용 전체 |
   | `DEPLOY_KNOWN_HOSTS` | `ssh-keyscan` 출력 |

   개인키는 Secrets에 넣은 뒤 내 컴퓨터에서 지운다.
9. **첫 배포**: Actions → deploy → Run workflow. 끝나면 GitHub Packages에서 `fridge-bot-app`, `fridge-bot-web` 패키지가 생긴다. 저장소가 공개라 **두 패키지의 공개 범위를 Public으로 바꾼다** (Package settings → Change visibility). 비공개로 두려면 서버에서 `read:packages` 권한 토큰으로 `docker login ghcr.io`를 한다. 바꾼 뒤 Run workflow를 한 번 더 누른다.
10. **레시피 적재** (한 번, 원본이 바뀌면 다시): [식품안전나라](https://www.foodsafetykorea.go.kr/api/main.do)에서 "조리식품의 레시피 DB"(COOKRCP01) 인증키를 받아 `.env`의 `FOODSAFETY_API_KEY`에 넣고 서버에서 실행한다. 다시 돌려도 원본 번호로 찾아 고치므로 중복되지 않는다.
    ```bash
    cd ~/fridge-bot
    IMAGE_TAG=$(cat .deployed-tag) docker compose run --rm app --import-recipes --import-limit=5   # 먼저 5건만
    IMAGE_TAG=$(cat .deployed-tag) docker compose run --rm app --import-recipes                   # 전체
    ```
    끝나면 로그에 "재료 나누기: N줄 중 이름 …(%)"가 나온다. 이 숫자를 `docs/결과.md`에 남긴다. https로 연결되지 않으면 `--app.recipe.public-api-base-url=http://openapi.foodsafetykorea.go.kr/api`를 덧붙인다.
11. **백업 등록**: `crontab -e`에 `30 4 * * * /home/ubuntu/fridge-bot/backup.sh >> /home/ubuntu/fridge-bot/backups/backup.log 2>&1`

## 평소

- main에 merge하면 자동 배포된다. 수동 배포·재배포는 Actions → deploy → Run workflow.
- 지금 서버에 떠 있는 버전: 서버의 `~/fridge-bot/.deployed-tag` (커밋 SHA).
- 특정 버전으로 되돌리기: 서버에서 `cd ~/fridge-bot && bash deploy.sh <커밋 SHA>`. DB 마이그레이션(Flyway)은 되돌리지 않으므로, 스키마가 바뀐 버전 앞으로는 되돌릴 수 없다.
- 로그: `docker compose logs -f app` (`IMAGE_TAG=$(cat .deployed-tag)`를 앞에 붙인다).
- 복원: `gunzip -c backups/<파일>.sql.gz | IMAGE_TAG=$(cat .deployed-tag) docker compose exec -T postgres psql -U fridgebot -d fridgebot`
