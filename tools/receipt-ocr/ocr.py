"""영수증 사진 폴더를 PaddleOCR로 읽어 사진마다 <이름>.ocr.txt를 만든다.

글자 상자를 위→아래로 줄을 묶고, 같은 줄은 왼쪽→오른쪽으로 이어 붙인다.
영수증은 품목·수량·금액이 칸으로 맞춰져 있어 줄을 다시 맞추지 않으면 금액이 다른 품목에 붙는다.
걸린 시간과 최대 메모리는 ocr-stats.json에 남긴다 (서버에 올릴 수 있는지 판단용).
"""
import json
import os
import resource
import sys
import time
from pathlib import Path
from statistics import median

IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".webp"}


def group_lines(boxes, texts):
    """boxes: [x1, y1, x2, y2] 목록. 세로 중심이 가까운 상자끼리 한 줄로 묶는다."""
    items = sorted(zip(boxes, texts), key=lambda bt: (bt[0][1] + bt[0][3]) / 2)
    if not items:
        return []
    tolerance = median(b[3] - b[1] for b, _ in items) * 0.5
    lines = []
    for box, text in items:
        center = (box[1] + box[3]) / 2
        if lines and abs(center - lines[-1]["center"]) <= tolerance:
            line = lines[-1]
            line["parts"].append((box[0], text))
            line["center"] = (line["center"] * (len(line["parts"]) - 1) + center) / len(line["parts"])
        else:
            lines.append({"center": center, "parts": [(box[0], text)]})
    return ["  ".join(t for _, t in sorted(line["parts"])) for line in lines]


def main(folder: Path) -> None:
    from paddleocr import PaddleOCR

    started = time.perf_counter()
    # 검출 모델: mobile(가벼움, 기본) 또는 server(정확하지만 메모리를 많이 씀)
    det_model = f"PP-OCRv5_{os.environ.get('OCR_DET', 'mobile')}_det"
    # 모델 이름을 하나라도 직접 정하면 lang 설정이 무시되므로 한국어 인식 모델도 직접 정한다
    ocr = PaddleOCR(
        text_detection_model_name=det_model,
        text_recognition_model_name="korean_PP-OCRv5_mobile_rec",
        use_doc_orientation_classify=False,
        use_doc_unwarping=False,
        use_textline_orientation=False,
    )
    load_seconds = time.perf_counter() - started

    files = sorted(p for p in folder.iterdir() if p.suffix.lower() in IMAGE_SUFFIXES)
    per_file = {}
    for path in files:
        t0 = time.perf_counter()
        result = ocr.predict(str(path))[0]
        boxes = [list(map(float, b)) for b in result["rec_boxes"]]
        lines = group_lines(boxes, list(result["rec_texts"]))
        seconds = round(time.perf_counter() - t0, 2)
        path.with_name(path.stem + ".ocr.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
        per_file[path.name] = {"seconds": seconds, "lines": len(lines)}
        print(f"{path.name}: {len(lines)}줄, {seconds}초", flush=True)

    # 리눅스의 ru_maxrss 단위는 KB
    peak_mb = round(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / 1024)
    stats = {"detModel": det_model, "modelLoadSeconds": round(load_seconds, 2), "peakMemoryMb": peak_mb, "files": per_file}
    (folder / "ocr-stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"{det_model}: 모델 로드 {stats['modelLoadSeconds']}초, 최대 메모리 {peak_mb}MB, {len(files)}장")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("사용법: ocr.py <영수증 사진 폴더>")
    main(Path(sys.argv[1]))
