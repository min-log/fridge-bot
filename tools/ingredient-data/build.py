"""raw.json(원재료성식품 표준데이터)을 재료 담기 검색에 쓸 목록으로 정리한다.

    python3 -I tools/ingredient-data/build.py

결과: frontend/src/items/ingredients.json (커밋한다). 항목은 {n: 이름, c: 카테고리, u: 단위, l: 보관 위치, a?: 별칭, w?: 원본 행 수}.
원본 행 수(품종·부위별로 조사된 수)는 흔한 재료일수록 많아서, 검색 결과를 늘어놓는 순서에 쓴다 (1이면 생략).
정리 규칙
- 이름은 대표식품명(foodLv4Nm). 수산물·해조류의 '류'는 뗀다 (고등어류 → 고등어)
- 'A(B)'는 A를 이름, B를 별칭으로 둔다. 흔히 부르는 쪽이 B인 것은 바꾼다 (새송이버섯, 곤드레)
- 품종명이 대표명으로 끝나면 따로 넣는다 (청양고추, 꽈리고추). 채소의 잎(깻잎, 호박잎), 고기 부위(돼지 삼겹살)도 넣는다
- 냉장고에 담을 일이 거의 없는 것(모유, 곤충, 부산물, 국물, 밥, 즙)은 뺀다
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RAW = Path(__file__).with_name("raw.json")
OUT = ROOT / "frontend/src/items/ingredients.json"
MIN_ITEMS = 500

# 대분류 → (카테고리, 단위, 보관 위치)
GROUPS = {
    "곡류": ("GRAIN", "BAG", "PANTRY"),
    "견과 및 종실류": ("GRAIN", "BAG", "PANTRY"),
    "어패류 및 기타 수산물": ("SEAFOOD", "PIECE", "FRIDGE"),
    "해조류": ("SEAFOOD", "BAG", "FRIDGE"),
    "채소류": ("VEGETABLE", "PIECE", "FRIDGE"),
    "육류": ("MEAT", "G", "FRIDGE"),
    "감자 및 전분류": ("VEGETABLE", "PIECE", "PANTRY"),
    "과일류": ("FRUIT", "PIECE", "FRIDGE"),
    "버섯류": ("VEGETABLE", "PACK", "FRIDGE"),
    "두류": ("TOFU_BEAN", "BAG", "PANTRY"),
    "조미료류": ("SAUCE", "PIECE", "PANTRY"),
    "차류": ("BEVERAGE", "PACK", "PANTRY"),
    "난류": ("EGG", "PIECE", "FRIDGE"),
    "유지류": ("SAUCE", "PIECE", "PANTRY"),
    "당류": ("SAUCE", "PIECE", "PANTRY"),
    "우유류": ("DAIRY", "PIECE", "FRIDGE"),
    "기타": None,  # 곤충·약초 등. 아래 KEEP_OTHER만 남긴다
}
# 같은 이름이 여러 대분류에 있으면 앞쪽을 쓴다 (마늘: 채소 > 조미료)
PRIORITY = ["채소류", "과일류", "육류", "어패류 및 기타 수산물", "난류", "우유류", "두류", "버섯류",
            "감자 및 전분류", "곡류", "해조류", "견과 및 종실류", "조미료류", "유지류", "당류", "차류", "기타"]
KEEP_OTHER = {"인삼": ("VEGETABLE", "PIECE", "FRIDGE")}

STRIP_RYU = {"어패류 및 기타 수산물", "해조류"}
# 괄호 안이 더 흔한 이름인 것
PREFER_ALIAS = {"큰느타리버섯", "고려엉겅퀴", "꽃양배추", "렌즈콩", "개암", "백향과", "산마늘", "큰구슬우렁이",
                "열대비름", "완전결구상추", "퉁퉁마디", "토스카노", "오렴자", "히카마", "삼씨", "잇꽃"}
EXCLUDE = {"모유", "맵쌀 국수", "고래고기", "자라고기", "팽창제", "보리밥 열매", "옥수수 샐러드", "해면류", "산호류",
           "갯강구", "크릴", "퉁퉁마디환", "양지국물", "우족국물", "잡뼈국물", "닭 육수", "닭발 육수", "무청잎", "무시래기잎"}
EXCLUDE_PATTERN = re.compile(r"(부산물|국물|육수|밥$|즙$|주스$|과즙$)")
# 위치·카테고리를 대분류 기본값과 다르게 둘 것
OVERRIDES = {
    "김": ("SEAFOOD", "BAG", "PANTRY"), "미역": ("SEAFOOD", "BAG", "PANTRY"), "다시마": ("SEAFOOD", "BAG", "PANTRY"),
    "멸치": ("SEAFOOD", "BAG", "FREEZER"), "새우": ("SEAFOOD", "BAG", "FREEZER"),
    "감자": ("VEGETABLE", "PIECE", "PANTRY"), "고구마": ("VEGETABLE", "PIECE", "PANTRY"),
    "당면": ("GRAIN", "BAG", "PANTRY"), "전분": ("GRAIN", "BAG", "PANTRY"), "곤약": ("PROCESSED", "PACK", "FRIDGE"),
    "도토리묵": ("PROCESSED", "PACK", "FRIDGE"), "메밀묵": ("PROCESSED", "PACK", "FRIDGE"),
    "옥수수묵": ("PROCESSED", "PACK", "FRIDGE"), "녹두묵": ("PROCESSED", "PACK", "FRIDGE"),
    "단무지": ("SIDE_DISH", "PACK", "FRIDGE"), "쌈무": ("SIDE_DISH", "PACK", "FRIDGE"),
    "무 절임": ("SIDE_DISH", "PACK", "FRIDGE"), "매실 절임": ("SIDE_DISH", "PACK", "FRIDGE"),
    "올리브 피클": ("SIDE_DISH", "PIECE", "FRIDGE"), "간장": ("SAUCE", "PIECE", "PANTRY"),
    "된장": ("SAUCE", "PIECE", "FRIDGE"), "우유": ("DAIRY", "PIECE", "FRIDGE"), "분유": ("DAIRY", "PIECE", "PANTRY"),
    "바나나": ("FRUIT", "PIECE", "PANTRY"), "양파": ("VEGETABLE", "PIECE", "PANTRY"),
    "파": ("VEGETABLE", "BUNCH", "FRIDGE"), "시금치": ("VEGETABLE", "BUNCH", "FRIDGE"),
    "부추": ("VEGETABLE", "BUNCH", "FRIDGE"), "콩나물": ("VEGETABLE", "BAG", "FRIDGE"),
    "숙주나물": ("VEGETABLE", "BAG", "FRIDGE"), "깻잎": ("VEGETABLE", "BAG", "FRIDGE"), "마늘": ("VEGETABLE", "G", "FRIDGE"),
}
# 잎 이름이 따로 굳은 것: (이름, 별칭)
LEAF_NAMES = {"들깨잎": ("깻잎", "들깨잎")}
MEAT_CUTS = {"돼지고기": "돼지", "소고기": "소", "닭고기": "닭", "오리고기": "오리"}
SKIP_LEVEL = {"해당없음", "전체", "살코기", "육", "껍질", "내장"}
SKIP_VARIETY = re.compile(r"(수입산|한우|등급|재배|재래종|유기|해당없음)")


def split_alias(name: str) -> tuple[str, str | None]:
    m = re.fullmatch(r"(.+?)\((.+)\)", name.strip())
    if not m:
        return name.strip(), None
    main, alias = m.group(1).strip(), m.group(2).strip()
    return (alias, main) if main in PREFER_ALIAS else (main, alias)


def clean(name: str, group: str) -> tuple[str, str | None]:
    main, alias = split_alias(name)
    if group in STRIP_RYU and main.endswith("류") and len(main) > 2:
        main = main[:-1]
    return main, alias


def main() -> None:
    if not RAW.exists():
        sys.exit(f"{RAW.name}가 없습니다. fetch.py를 먼저 실행하세요")
    rows = json.loads(RAW.read_text(encoding="utf-8"))
    rows.sort(key=lambda r: PRIORITY.index(r["foodLv3Nm"]) if r["foodLv3Nm"] in PRIORITY else len(PRIORITY))

    found: dict[str, dict] = {}

    def add(name: str, alias: str | None, look: tuple[str, str, str]) -> None:
        name = re.sub(r"\s+", " ", name).strip()
        if not name or name in EXCLUDE or EXCLUDE_PATTERN.search(name):
            return
        key = name.replace(" ", "")
        if key in found:
            found[key]["w"] = found[key].get("w", 1) + 1
            return
        c, u, l = OVERRIDES.get(name, look)
        item = {"n": name, "c": c, "u": u, "l": l, "w": 1}
        if alias and alias.replace(" ", "") != key:
            item["a"] = alias
        found[key] = item

    for r in rows:
        group, rep = r["foodLv3Nm"], r["foodLv4Nm"]
        look = GROUPS.get(group)
        if look is None:
            if rep in KEEP_OTHER:
                add(rep, None, KEEP_OTHER[rep])
            continue
        name, alias = clean(rep, group)
        add(name, alias, look)

        variety = r.get("foodLv5Nm") or ""
        if not SKIP_VARIETY.search(variety):
            v_name, v_alias = split_alias(variety)
            if v_name != name and v_name.endswith(name) and len(name) >= 2:
                add(v_name, v_alias, look)

        # 채소의 잎은 따로 사는 경우가 많다 (호박잎, 고구마잎, 깻잎)
        if group == "채소류" and r.get("foodLv6Nm") == "잎" and not name.endswith("잎"):
            leaf = f"{name}잎"
            add(*LEAF_NAMES.get(leaf, (leaf, None)), look)

        if rep in MEAT_CUTS:
            cut = split_alias(r.get("foodLv6Nm") or "")[0]
            if cut and cut not in SKIP_LEVEL and "껍질" not in cut and not SKIP_VARIETY.search(cut):
                add(f"{MEAT_CUTS[rep]} {cut}", None, look)

    for item in found.values():
        if item.get("w") == 1:
            del item["w"]
    items = sorted(found.values(), key=lambda i: i["n"])
    # 원본 형식이 바뀌어 대부분이 빠지면 덮어쓰지 않는다 (연 1회 자동 갱신에서 빈 목록이 PR로 올라가지 않게)
    if len(items) < MIN_ITEMS:
        sys.exit(f"재료가 {len(items)}개뿐입니다 (최소 {MIN_ITEMS}). 원본 형식이 바뀌었는지 확인하세요")
    OUT.write_text(json.dumps(items, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print(f"{len(rows)}행 → 재료 {len(items)}개: {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
