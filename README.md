# 냉큼 먹자 (fridge-bot)

혼자 살면서 유통기한을 놓쳐 버리는 식재료를 줄이고, 있는 재료로 만들 수 있는 요리를 알려 주는 PWA 서비스. 영수증 사진을 올리면 AI가 품목·가격을 뽑아 재고에 넣고, 유통기한이 다가오면 알려 주고, 남은 재료로 메뉴를 추천한다.

| 문서 | 내용 |
|---|---|
| [기획](docs/00_기획.md) | 문제, 사용자, 범위(MVP·2차·하지 않을 것), 성공 기준 |
| [설계](docs/01_설계.md) | 기술 선택과 버린 대안, DB, API, AI 실패 처리, 일정 |
| [결정 기록(ADR)](docs/adr/README.md) | 구현하면서 정한 결정, AI 제안과 다르게 판단한 것 |
| [AI 활용 방식](docs/ai/작업방식.md) · [검증 기록](docs/ai/검증기록.md) | 역할 나누기, 지시 형식, AI 결과에서 잡아낸 오류 |
| [측정 결과](docs/결과.md) | 테스트·커버리지, 정확도·비용·응답 시간 |
- 진행 상황: 4주차 (프론트 뼈대: PWA, 로그인, 가구, 재고 화면)

## 구조

```
backend/    Spring Boot 4.1 (Java 25, Gradle)
frontend/   React 19 + Vite PWA (TypeScript, TanStack Query, Tailwind)
docs/       기획, 설계, 결정 기록(adr/), AI 활용(ai/), 측정 결과
```

## 로컬 실행

필요한 것: JDK 25, Docker, Node 24 (`frontend/.nvmrc`)

```bash
cd backend && ./gradlew check     # Testcontainers로 pgvector·Redis를 띄워 테스트 + 커버리지
cd frontend && npm ci && npm test # 화면 테스트 (Vitest, MSW)
```

앱 실행:

1. `.env.example`을 `.env`로 복사해 JWT·소셜 로그인·Claude API(`ANTHROPIC_API_KEY`, `AI_RECEIPT_MODEL`, `AI_MONTHLY_BUDGET_USD`)·영수증 저장 폴더(`RECEIPT_UPLOAD_DIR`) 값을 채운다. DB·Redis 줄은 주석으로 둔다 (Testcontainers가 채움).
   - `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`: 유통기한 알림(Web Push)을 보내는 서버임을 증명하는 키 한 쌍. 발급받는 것이 아니라 `cd backend && ./gradlew vapidKeys`로 만든 두 줄을 붙여 넣는다. 없거나 짝이 맞지 않으면 앱이 뜨지 않는다. 한 번 정하면 바꾸지 않는다 (바꾸면 켜 둔 알림 구독이 모두 무효가 됨) ([ADR 0021](docs/adr/0021-유통기한-알림은-하루-한-번-묶어서-Web-Push는-직접-구현.md))
   - 로그인에 쓰지 않는 소셜 로그인 쪽과 영수증 인식을 안 쓸 때의 `ANTHROPIC_API_KEY`는 아무 값(예: `dummy`)이어도 앱은 뜬다
   - 영수증 인식을 Claude 대신 **내 컴퓨터의 무료 로컬 모델**로 하려면 ([ADR 0023](docs/adr/0023-영수증-인식은-로컬-Ollama로도-돌릴-수-있게.md)):
     1. [Ollama](https://ollama.com)를 설치하고 켠 뒤 비전 모델을 받는다: `ollama pull qwen2.5vl:7b` (약 6GB, 메모리 16GB 이상 권장)
     2. `.env`에 `AI_CHAT_PROVIDER=ollama`, `AI_RECEIPT_MODEL=qwen2.5vl:7b`를 넣는다. `ANTHROPIC_API_KEY`는 필요 없다
     3. 영수증 한 장에 수십 초~1분 넘게 걸릴 수 있다. 결과가 부족하면 두 줄을 Claude 설정으로 되돌리고 백엔드를 다시 켠다
   - `NAVER_CLIENT_ID`·`NAVER_CLIENT_SECRET`은 질문으로 메뉴 찾기에만 필요하다. 없어도 앱은 뜬다
   - 냉장고 재료로 메뉴 추천은 임베딩 없이도 된다(재료 이름으로 찾음). 벡터 검색까지 쓰려면 `ollama pull bge-m3`(약 1.2GB) 후 `.env`에 `AI_EMBEDDING_PROVIDER=ollama`를 넣는다. 레시피는 켠 뒤 1분 안에 묶음으로 임베딩된다 ([ADR 0027](docs/adr/0027-레시피-임베딩은-로컬-bge-m3로-후보는-벡터와-재료-이름으로-찾는다.md))
   - `FOODSAFETY_API_KEY`는 레시피 적재 명령에만 필요하다. [식품안전나라](https://www.foodsafetykorea.go.kr) Open API에서 키를 받은 뒤 "조리식품의 레시피 DB(COOKRCP01)"를 따로 활용신청해야 한다 (안 하면 INFO-110)
     - 로컬은 앱을 끄면 DB가 사라지므로 적재하고 그대로 띄워 둔다: `./gradlew bootTestRun --args='--import-recipes --keep-running'`
2. 구글·카카오 개발자 콘솔에 로그인 콜백 주소를 등록한다: `http://localhost:5173/login/oauth2/code/google`, `http://localhost:5173/login/oauth2/code/kakao`
   - 카카오: `KAKAO_CLIENT_ID`는 [앱 키]의 REST API 키(앱 ID 숫자가 아님), `KAKAO_CLIENT_SECRET`은 [보안]의 Client Secret(활성화). [카카오 로그인]을 켜고 [동의항목]에서 닉네임을 설정한다. 빠지면 KOE101(앱 키), KOE205(동의항목) 오류가 난다.
3. 백엔드와 프론트를 각각 실행하고 `http://localhost:5173`을 연다. 프론트 개발 서버가 `/api`, `/oauth2`, `/login/oauth2`를 백엔드(8080)로 넘긴다 ([ADR 0014](docs/adr/0014-프론트는-같은-출처로-토큰은-메모리에.md)).

```bash
cd backend && set -a && source ../.env && set +a && ./gradlew bootTestRun
```

```bash
cd frontend && npm run dev
```

실제 LLM API를 부르는 테스트(`@Tag("llm")`)는 CI에서 제외하고 직접 실행한다. 비용이 들고, 영수증 사진은 개인 정보라 저장소 밖 폴더에서 읽는다.

```bash
cd backend && set -a && source ../.env && set +a && RECEIPT_SAMPLES_DIR=~/receipts ./gradlew llmTest
```

사진 방식과 OCR 방식, 모델별 비교는 [tools/receipt-ocr](tools/receipt-ocr/README.md)를 본다.

## 비밀값

- `application.yml`에는 접속 정보·키의 기본값을 두지 않는다. 환경변수로만 받는다.
- `.env.example`을 복사해 `.env`를 만들어 쓴다. `.env*`(예시 파일 제외), `*.pem`, `*.key`는 커밋되지 않는다.
- 모든 PR에서 gitleaks로 비밀값 검사를 한다.
