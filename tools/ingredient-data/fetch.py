"""공공데이터포털 '전국통합식품영양성분정보(원재료성식품)표준데이터' Open API에서 전체 목록을 받는다.

인증키는 환경변수 DATA_GO_KR_SERVICE_KEY(.env)에서만 읽고, 출력하지 않는다.
받은 원본은 raw.json(커밋하지 않음)에 저장하고, build_seed.py가 앱에 쓸 재료 목록으로 정리한다.

    set -a && source .env && set +a && python3 -I tools/ingredient-data/fetch.py
"""
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ENDPOINT = "https://api.data.go.kr/openapi/tn_pubr_public_nutri_material_info_api"
PAGE_SIZE = 1000
OUT = Path(__file__).with_name("raw.json")


def fetch_page(key: str, page: int) -> dict:
    query = urllib.parse.urlencode({"serviceKey": key, "pageNo": page, "numOfRows": PAGE_SIZE, "type": "json"})
    request = urllib.request.Request(f"{ENDPOINT}?{query}", headers={"User-Agent": "fridge-bot-ingredient-import"})
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            body = response.read().decode("utf-8")
    except urllib.error.HTTPError as ex:
        # 예외 메시지에는 요청 주소(인증키 포함)가 들어갈 수 있어 상태 코드와 응답 본문만 남긴다
        detail = ex.read().decode("utf-8", "replace")[:300].replace(key, "***")
        sys.exit(f"{page}쪽 요청 실패: HTTP {ex.code} {detail}")
    try:
        return json.loads(body)
    except json.JSONDecodeError:
        # 인증키 오류 등은 XML로 온다. 키는 본문에 없으므로 앞부분만 보여 준다
        sys.exit(f"{page}쪽 응답이 JSON이 아님: {body[:300]}")


def main() -> None:
    key = os.environ.get("DATA_GO_KR_SERVICE_KEY")
    if not key:
        sys.exit("DATA_GO_KR_SERVICE_KEY가 없습니다 (.env)")
    # 포털은 Encoding·Decoding 키를 둘 다 준다. Encoding 키를 그대로 다시 인코딩하면 다른 키가 되므로 되돌린다
    if "%" in key:
        key = urllib.parse.unquote(key)

    items, page, total = [], 1, None
    while total is None or len(items) < total:
        data = fetch_page(key, page)
        # 응답 모양: {"header": {...}, "body": {"items": {"item": [...]}, "totalCount": N}}
        root = data.get("response", data)
        header = root["header"]
        if header.get("resultCode") not in ("00", "0"):
            sys.exit(f"API 오류: {header}")
        body = root["body"]
        total = int(body["totalCount"])
        batch = (body.get("items") or {}).get("item") or []
        if not batch:
            break
        items.extend(batch)
        print(f"{page}쪽: {len(items)}/{total}", flush=True)
        page += 1
        time.sleep(0.3)

    OUT.write_text(json.dumps(items, ensure_ascii=False), encoding="utf-8")
    print(f"{len(items)}건 저장: {OUT}")


if __name__ == "__main__":
    main()
