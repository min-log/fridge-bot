# 0023. 영수증 인식은 설정 하나로 로컬 Ollama 비전 모델로도 돌릴 수 있게 한다

- 상태: 제안
- 날짜: 2026-12-08

## 배경
영수증 인식은 Claude API로만 돌았다(ADR 0016). 로컬에서 앱을 확인할 때도 크레딧이 있어야 인식 단계를 넘길 수 있다. 크레딧이 없으면 그 뒤의 품목 고치기·담기·지출 기록도 확인하지 못한다.

내 컴퓨터에서 도는 비전 모델(Ollama + Qwen2.5-VL 등)을 쓰면 비용 없이 실제 사진을 읽게 할 수 있다. 사진도 밖으로 나가지 않는다. 다만 정확도가 Claude만큼 나올지는 알 수 없다. 운영 서버(Lightsail 소형)에서는 메모리 때문에 돌리기 어렵다.

## 결정
- **`AI_CHAT_PROVIDER`로 고른다**
  - 값은 `anthropic`(기본) 또는 `ollama`. 같은 값이 Spring AI의 `spring.ai.model.chat`과 앱의 `app.ai.provider`에 같이 들어가, 어느 `ChatModel`이 뜰지와 어떤 호출 옵션을 쓸지가 어긋나지 않는다.
  - 기본값이 `anthropic`이므로 운영 서버 `.env`는 바꾸지 않는다.
  - Ollama 주소는 Spring AI 기본값(`http://localhost:11434`)을 쓴다. 바꿀 때만 `SPRING_AI_OLLAMA_BASE_URL`을 넣는다.
- **어느 쪽이든 `AiGateway`를 거친다**
  - 호출 제한, 월 상한 확인, 재시도, 사용량 기록이 같다.
  - Ollama 호출의 비용은 0으로 기록한다. 모르는 모델을 가장 비싼 단가로 계산하는 `ModelPricing` 규칙은 Claude에만 적용한다.
  - 재시도는 `AiGateway`만 한다(`spring.ai.retry.max-attempts: 0`).
  - Ollama 오류도 같은 고정 코드로 바꾼다:
    - 4xx, 예: 모델을 받지 않음 → `AI_REJECTED`
    - 5xx → `AI_SERVER_ERROR`
    - 연결 실패, 시간 초과 → `AI_TIMEOUT`
- **호출 옵션은 `AiProvider`가 만든다**
  - 영수증 인식은 같은 시스템 프롬프트와 JSON 스키마(구조화 출력)를 쓴다.
  - Ollama 쪽에서만 문맥을 8K로 늘린다. Ollama 기본 4K로는 긴 영수증의 응답이 잘리고, 16K는 메모리를 더 잡아 느려진다.
  - 모델을 30분 동안 메모리에 올려 둔다(`keep_alive`). 기본 5분이면 장을 보고 와서 올릴 때마다 모델을 다시 올리느라 수십 초가 더 든다.
  - Ollama 쪽에서만 온도를 0으로 둔다.
  - 로컬 모델은 한 장에 1분을 넘기기도 해서, Spring RestClient(Ollama만 씀)의 읽기 제한을 5분으로 둔다.
- **바꾸기는 설정만**
  - 로컬 모델 결과가 부족하면 `.env`에서 `AI_CHAT_PROVIDER`를 지우거나 `anthropic`으로 두고, `AI_RECEIPT_MODEL`을 Claude 모델로 바꾸면 된다. 코드는 고치지 않는다.
  - 한 장마다 실패하면 다른 쪽으로 넘기는 자동 전환은 두지 않는다. 사진이 어디로 가는지와 비용이 드는지를 사용자가 정한 대로 두기 위해서다.
- 정확도 비교 도구(`ReceiptRecognizerLlmTest`, tools/receipt-ocr)도 같은 설정으로 Ollama 모델을 채점한다.

## 검토한 대안
- **가짜 AI 모드(정해 둔 답 돌려주기)**: 흐름 확인에는 충분하지만 실제 사진을 읽지 못한다.
- **Gemini 등 무료 등급 API**: 무료 등급은 입력이 모델 개선에 쓰일 수 있어 영수증(개인 정보)에 맞지 않는다. 제공사가 하나 더 늘어난다.
- **PaddleOCR + 규칙**: 글자는 읽어도 품목 이름 정리, 분류, 식품 여부를 규칙으로 하기 어렵다.
- **Ollama 실패 시 Claude로 자동 전환**: 로컬에서 쓰려던 사람에게 모르는 비용이 생기고, 사진이 밖으로 나간다.

## 결과
- 의존성 `spring-ai-starter-model-ollama` 추가. 임베딩 자동 설정은 끈다(`spring.ai.model.embedding: none`). 11주차 임베딩에서 다시 정한다.
- `ai/AiProvider`(호출 옵션, 비용), `AiProperties.provider`, `AiGateway`의 Ollama 오류 분류.
- 영수증 화면: 품목마다 체크로 냉장고에 넣을지 고른다(처음엔 모두 체크). AI가 식품이 아니라고 본 품목은 "식품 아닐 수 있음"으로 표시만 한다. 작은 모델이 식재료를 자주 빼서, 고르는 일은 사람에게 둔다. 모두 풀면 지출로만 기록한다.
- 아직 확인하지 않은 것: 실제 영수증에서 로컬 모델의 정확도와 시간. 비교 도구로 재서 `docs/결과.md`에 남긴다.
