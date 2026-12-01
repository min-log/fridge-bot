-- 영수증 한 장. 이미지는 서버 볼륨에 저장하고 경로만 둔다 (90일 뒤 파일을 지우고 image_path를 비움)
CREATE TABLE receipts (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id   bigint        NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    uploaded_by    bigint        REFERENCES users (id) ON DELETE SET NULL,
    image_path     varchar(255),
    image_sha256   varchar(64)   NOT NULL,
    store_name     varchar(100),
    purchased_on   date,
    total_amount   numeric(12, 2) CHECK (total_amount >= 0),
    status         varchar(10)   NOT NULL CHECK (status IN ('UPLOADED', 'PARSING', 'PARSED', 'FAILED', 'CONFIRMED')),
    -- status = FAILED 일 때의 고정 코드 (예: AI_UNAVAILABLE, PARSE_FAILED)
    failure_reason varchar(30),
    -- 사용자가 인식 결과를 고친 시각. 비어 있으면 AI 결과 그대로 (모델 정확도 비교에 씀)
    edited_at      timestamptz,
    version        bigint        NOT NULL DEFAULT 0,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    -- 같은 가구에 같은 이미지를 두 번 올리지 못하게 함
    CONSTRAINT uk_receipts_household_image UNIQUE (household_id, image_sha256),
    CHECK ((status = 'FAILED') = (failure_reason IS NOT NULL))
);

CREATE INDEX ix_receipts_household_created ON receipts (household_id, created_at DESC);

-- 인식 결과. 사용자가 고친 최종값을 저장한다. raw_name은 영수증에 적힌 그대로
CREATE TABLE receipt_items (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receipt_id bigint         NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    line_no    int            NOT NULL,
    raw_name   varchar(100)   NOT NULL,
    name       varchar(100)   NOT NULL,
    category   varchar(20)    NOT NULL,
    quantity   numeric(10, 2) NOT NULL CHECK (quantity > 0),
    unit       varchar(10)    NOT NULL,
    unit_price numeric(12, 2) CHECK (unit_price > 0),
    amount     numeric(12, 2) NOT NULL CHECK (amount > 0),
    -- true: 재고에 넣지 않을 품목 (봉투, 생활용품 등)
    excluded   boolean        NOT NULL,
    -- 품목을 통째로 바꿀 때 JPA가 새 줄을 먼저 넣고 옛 줄을 나중에 지우므로 커밋 시점에 검사함
    CONSTRAINT uk_receipt_items_line UNIQUE (receipt_id, line_no) DEFERRABLE INITIALLY DEFERRED
);

-- 모든 AI 호출 기록. 월 비용 상한과 실패율 집계에 쓴다
CREATE TABLE ai_usage_logs (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id  bigint        REFERENCES households (id) ON DELETE SET NULL,
    user_id       bigint        REFERENCES users (id) ON DELETE SET NULL,
    feature       varchar(12)   NOT NULL CHECK (feature IN ('RECEIPT', 'CHAT', 'RECOMMEND', 'EMBED', 'MENU', 'RECIPE_GEN')),
    model         varchar(60)   NOT NULL,
    input_tokens  int           NOT NULL CHECK (input_tokens >= 0),
    output_tokens int           NOT NULL CHECK (output_tokens >= 0),
    cost_usd      numeric(10, 6) NOT NULL CHECK (cost_usd >= 0),
    latency_ms    int           NOT NULL CHECK (latency_ms >= 0),
    success       boolean       NOT NULL,
    error_code    varchar(30),
    created_at    timestamptz   NOT NULL DEFAULT now(),
    CHECK (success = (error_code IS NULL))
);

-- 월 비용 합계: created_at 범위로 전체 합산
CREATE INDEX ix_ai_usage_logs_created ON ai_usage_logs (created_at);
CREATE INDEX ix_ai_usage_logs_household_created ON ai_usage_logs (household_id, created_at);
