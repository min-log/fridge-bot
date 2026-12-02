# 영수증 인식 방식 비교용 OCR (PaddleOCR, 한국어). 운영 서버에는 넣지 않는다.
# 사용법은 README.md 참고
FROM python:3.12-slim

RUN apt-get update \
	&& apt-get install -y --no-install-recommends libgl1 libglib2.0-0 libgomp1 fonts-nanum \
	&& rm -rf /var/lib/apt/lists/*

RUN pip install --no-cache-dir paddlepaddle==3.2.2 paddleocr==3.6.0

# 모델 가중치는 첫 실행 때 내려받는다. 볼륨(/models)에 두어 다시 받지 않게 함
ENV PADDLE_PDX_CACHE_HOME=/models \
	PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK=True

COPY ocr.py sample_receipt.py /app/
WORKDIR /app
ENTRYPOINT ["python", "-I", "/app/ocr.py"]
