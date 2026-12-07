-- 유통기한 알림 (설계 2.4, ADR 0021)

-- 브라우저(기기)마다 하나. 같은 브라우저에서 다른 계정으로 로그인하면 그 사용자로 옮긴다
CREATE TABLE push_subscriptions (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    endpoint   varchar(1000) NOT NULL,
    p256dh     varchar(100) NOT NULL,
    auth       varchar(50)  NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_push_subscriptions_endpoint UNIQUE (endpoint)
);

CREATE INDEX ix_push_subscriptions_user ON push_subscriptions (user_id);

-- 같은 재료·같은 사람·같은 단계 알림은 한 번만. 보내기 전에 먼저 기록해 두 번 돌아도 다시 보내지 않는다
CREATE TABLE notification_logs (
    id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    item_id bigint      NOT NULL REFERENCES inventory_items (id) ON DELETE CASCADE,
    user_id bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    stage   varchar(2)  NOT NULL CHECK (stage IN ('D3', 'D1', 'D0')),
    sent_at timestamptz NOT NULL,
    success boolean     NOT NULL DEFAULT false,
    CONSTRAINT uk_notification_logs UNIQUE (item_id, user_id, stage)
);

CREATE INDEX ix_notification_logs_user ON notification_logs (user_id);

-- 알림 대상 찾기: 보관 중이고 유통기한이 오늘~3일 뒤인 재고
CREATE INDEX ix_inventory_items_active_expiry ON inventory_items (expires_on) WHERE status = 'ACTIVE';
