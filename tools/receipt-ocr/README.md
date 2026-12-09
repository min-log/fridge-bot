# 영수증 인식 방식 비교

영수증을 어떤 방식으로 읽을지 정하기 위한 도구다. 같은 사진으로 아래 방식을 나란히 돌려 정확도·비용·시간을 비교한다.

| 방식 | 설명 |
|---|---|
| `image:모델` | 사진을 Claude에 그대로 보낸다 (지금 앱이 쓰는 방식) |
| `ocr:모델` | 서버에서 PaddleOCR로 글자만 뽑고, 품목 정리·분류는 Claude가 글자를 보고 한다. 사진은 외부로 나가지 않는다 |

PaddleOCR는 비교용으로만 로컬 Docker에서 돌린다. 운영 서버에 넣을지는 비교 결과를 보고 ADR로 정한다.

## 1. 사진 준비 (저장소 밖)

영수증 사진은 개인 정보라 저장소에 두지 않는다. 예: `~/receipts/`에 JPG·PNG·WebP로 넣는다.

정확도를 채점하려면 사진마다 정답 파일 `<사진 이름>.expected.json`을 같은 폴더에 둔다. 없으면 결과만 출력하고 채점은 건너뛴다.

```json
{
  "totalAmount": 11990,
  "items": [
    { "name": "두부", "category": "TOFU_BEAN", "amount": 2500, "food": true },
    { "name": "종량제봉투", "category": null, "amount": 490, "food": false }
  ]
}
```

- `amount`는 그 줄의 최종 금액(할인 반영). 품목은 금액이 같은 줄끼리 짝지어 채점한다
- `name`은 재고에 쓸 짧은 이름. 띄어쓰기를 무시하고 한쪽이 다른 쪽을 포함하면 맞은 것으로 본다
- `category`·`food`를 `null`로 두면 그 항목은 채점하지 않는다
- 정답을 처음부터 쓰기 번거로우면 한 번 돌린 결과(`backend/build/receipt-compare/*.json`)를 복사해 영수증을 보며 고친다. 이때 특정 방식의 답을 그대로 두면 그 방식에 유리해지므로 한 줄씩 사진과 맞춰 본다

## 2. OCR 글자 만들기 (무료, 로컬)

```bash
docker build -t fridge-bot-receipt-ocr tools/receipt-ocr
```

```bash
docker run --rm -v ~/receipts:/receipts -v ~/.cache/fridge-bot-ocr:/models fridge-bot-receipt-ocr /receipts
```

- 사진마다 `<이름>.ocr.txt`가 생기고, 걸린 시간과 최대 메모리는 `ocr-stats.json`에 남는다
- 첫 실행 때 모델 가중치(약 100MB)를 `~/.cache/fridge-bot-ocr`에 내려받는다
- 검출 모델은 기본이 `mobile`(가벼움). `-e OCR_DET=server`로 정확도가 높은 모델을 쓸 수 있지만 메모리를 2GB 넘게 쓴다
- 도구 확인용 가짜 영수증: `docker run --rm -v ~/receipts:/receipts --entrypoint python fridge-bot-receipt-ocr -I /app/sample_receipt.py /receipts`

## 3. 비교 실행 (Claude API 비용이 든다)

`.env`에 `ANTHROPIC_API_KEY`를 넣고 실행한다. 호출 비용은 월 상한(`AI_MONTHLY_BUDGET_USD`, 테스트 기본 5달러) 안에서만 쓰인다.

```bash
cd backend && set -a && source ../.env && set +a && RECEIPT_SAMPLES_DIR=~/receipts RECEIPT_COMPARE="image:claude-opus-5-5,image:claude-sonnet-5-5,image:claude-haiku-5-5,ocr:claude-haiku-5-5" ./gradlew llmTest
```

- `RECEIPT_COMPARE`가 없으면 `image:<AI_RECEIPT_MODEL>` 하나만 돈다
- 결과: `backend/build/receipt-compare/report.md`(방식별 표)와 영수증·방식별 JSON. 영수증 내용이 들어 있어 커밋하지 않는다
- 표의 숫자(정확도·장당 비용·시간)만 `docs/결과.md`에 옮긴다

로컬 Ollama 모델도 같은 방식으로 채점한다(비용 없음, ADR 0023). 한 번 실행에는 한 제공사만 쓰므로, Claude와 비교하려면 두 번 돌리고 각 `report.md`를 따로 보관한다.

```bash
cd backend && set -a && source ../.env && set +a && AI_CHAT_PROVIDER=ollama RECEIPT_SAMPLES_DIR=~/receipts RECEIPT_COMPARE="image:qwen2.5vl:7b" ./gradlew llmTest
```
