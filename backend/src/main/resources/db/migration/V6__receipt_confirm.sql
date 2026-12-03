-- 영수증 확정: 확인한 영수증을 재고와 지출에 반영한다 (ADR 0019)
ALTER TABLE receipts
    ADD COLUMN confirmed_at timestamptz,
    ADD COLUMN confirmed_by bigint REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_receipts_confirmed CHECK ((status = 'CONFIRMED') = (confirmed_at IS NOT NULL));

-- 확정으로 담은 재고 기록. 같은 재료와 합쳐져 새 재고가 생기지 않아도 어느 영수증에서 담았는지 남는다
ALTER TABLE inventory_events
    ADD COLUMN receipt_id bigint REFERENCES receipts (id) ON DELETE SET NULL;

CREATE INDEX ix_inventory_events_receipt ON inventory_events (receipt_id) WHERE receipt_id IS NOT NULL;

-- 식비 통계: 가구의 확정된 영수증을 구매일 기준으로
CREATE INDEX ix_receipts_household_confirmed ON receipts (household_id, purchased_on) WHERE status = 'CONFIRMED';
