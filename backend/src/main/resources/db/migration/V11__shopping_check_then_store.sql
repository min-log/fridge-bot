-- 장보기 체크는 "샀음" 표시만 하고, "냉장고에 넣기"로 확정할 때 재고를 만들고 목록에서 지운다 (ADR 0026).
-- 체크한 항목과 재고를 잇지 않으므로 연결 컬럼을 지운다. bought_at은 체크한 때로 쓴다
ALTER TABLE shopping_items DROP COLUMN inventory_item_id;
