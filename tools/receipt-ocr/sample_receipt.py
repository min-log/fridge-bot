"""도구가 돌아가는지 확인하는 가짜 영수증 한 장과 정답 파일을 만든다. 실제 영수증이 아니다."""
import json
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

FONT = "/usr/share/fonts/truetype/nanum/NanumGothic.ttf"
ITEMS = [  # (영수증 품목명, 재고 이름, 카테고리, 수량, 금액, 먹는 것)
    ("풀무원 국산콩두부 300g", "두부", "TOFU_BEAN", 1, 2500, True),
    ("서울우유 1L", "우유", "DAIRY", 2, 5800, True),
    ("깐마늘 200g", "마늘", "VEGETABLE", 1, 3200, True),
    ("종량제봉투 20L", "종량제봉투", "ETC", 1, 490, False),
]


def main(folder: Path) -> None:
    folder.mkdir(parents=True, exist_ok=True)
    font = ImageFont.truetype(FONT, 26)
    image = Image.new("RGB", (560, 520), "white")
    draw = ImageDraw.Draw(image)
    rows = ["가짜마트 테스트점", "2026-11-30 18:42", "-" * 32, "품명                 수량      금액"]
    rows += [f"{name:<16} {qty:>3} {amount:>9,}" for name, _, _, qty, amount, _ in ITEMS]
    total = sum(item[4] for item in ITEMS)
    rows += ["-" * 32, f"합계 {total:>27,}"]
    for i, row in enumerate(rows):
        draw.text((24, 24 + i * 46), row, fill="black", font=font)
    image.save(folder / "sample-fake.png")

    expected = {
        "totalAmount": total,
        "items": [
            {"name": name, "category": category, "amount": amount, "food": food}
            for _, name, category, _, amount, food in ITEMS
        ],
    }
    (folder / "sample-fake.expected.json").write_text(
        json.dumps(expected, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"{folder}/sample-fake.png, sample-fake.expected.json")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
