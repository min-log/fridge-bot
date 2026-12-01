-- 유통기한을 입력하지 않았을 때 쓰는 기본 보관 일수 (구매일 + default_days)
-- 포장지 날짜를 모를 때의 보수적인 추정값이다. 정확한 날짜는 사용자가 입력하는 것이 우선이다.
CREATE TABLE category_shelf_life (
    category     varchar(20) NOT NULL,
    location     varchar(10) NOT NULL CHECK (location IN ('FRIDGE', 'FREEZER', 'PANTRY')),
    default_days int         NOT NULL CHECK (default_days >= 0),
    PRIMARY KEY (category, location)
);

INSERT INTO category_shelf_life (category, location, default_days) VALUES
    ('VEGETABLE',   'FRIDGE',   5), ('VEGETABLE',   'FREEZER',  30), ('VEGETABLE',   'PANTRY',   3),
    ('FRUIT',       'FRIDGE',   7), ('FRUIT',       'FREEZER',  60), ('FRUIT',       'PANTRY',   3),
    ('MEAT',        'FRIDGE',   3), ('MEAT',        'FREEZER',  90), ('MEAT',        'PANTRY',   0),
    ('SEAFOOD',     'FRIDGE',   2), ('SEAFOOD',     'FREEZER',  60), ('SEAFOOD',     'PANTRY',   0),
    ('EGG',         'FRIDGE',  21), ('EGG',         'FREEZER',  30), ('EGG',         'PANTRY',   7),
    ('DAIRY',       'FRIDGE',   7), ('DAIRY',       'FREEZER',  30), ('DAIRY',       'PANTRY',   1),
    ('TOFU_BEAN',   'FRIDGE',   5), ('TOFU_BEAN',   'FREEZER',  30), ('TOFU_BEAN',   'PANTRY',   1),
    ('PROCESSED',   'FRIDGE',   7), ('PROCESSED',   'FREEZER',  60), ('PROCESSED',   'PANTRY',   3),
    ('SIDE_DISH',   'FRIDGE',   5), ('SIDE_DISH',   'FREEZER',  30), ('SIDE_DISH',   'PANTRY',   1),
    ('SAUCE',       'FRIDGE',  90), ('SAUCE',       'FREEZER', 180), ('SAUCE',       'PANTRY', 180),
    ('GRAIN',       'FRIDGE',  90), ('GRAIN',       'FREEZER', 180), ('GRAIN',       'PANTRY', 180),
    ('BEVERAGE',    'FRIDGE',  14), ('BEVERAGE',    'FREEZER',  90), ('BEVERAGE',    'PANTRY',  90),
    ('FROZEN_FOOD', 'FRIDGE',   2), ('FROZEN_FOOD', 'FREEZER',  90), ('FROZEN_FOOD', 'PANTRY',   1),
    ('ETC',         'FRIDGE',   7), ('ETC',         'FREEZER',  30), ('ETC',         'PANTRY',  14);

CREATE TABLE inventory_items (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id         bigint        NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    name                 varchar(100)  NOT NULL,
    category             varchar(20)   NOT NULL,
    quantity             numeric(10, 2) NOT NULL CHECK (quantity >= 0),
    unit                 varchar(10)   NOT NULL,
    location             varchar(10)   NOT NULL CHECK (location IN ('FRIDGE', 'FREEZER', 'PANTRY')),
    purchased_on         date          NOT NULL,
    expires_on           date          NOT NULL,
    -- true: 사용자가 입력하지 않아 기본 일수로 계산한 값
    expires_on_estimated boolean       NOT NULL,
    status               varchar(10)   NOT NULL CHECK (status IN ('ACTIVE', 'CONSUMED', 'DISCARDED', 'DELETED')),
    version              bigint        NOT NULL DEFAULT 0,
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now()
);

-- 목록·알림 조회: 가구의 사용 중인 재고를 유통기한 순으로
CREATE INDEX ix_inventory_items_household_status_expires
    ON inventory_items (household_id, status, expires_on);

CREATE TABLE inventory_events (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    item_id        bigint         NOT NULL REFERENCES inventory_items (id) ON DELETE CASCADE,
    user_id        bigint         REFERENCES users (id) ON DELETE SET NULL,
    type           varchar(10)    NOT NULL CHECK (type IN ('ADD', 'CONSUME', 'DISCARD', 'ADJUST', 'DELETE')),
    quantity_delta numeric(10, 2) NOT NULL,
    -- 폐기 사유 (type = DISCARD 일 때만)
    reason         varchar(10)    CHECK (reason IN ('EXPIRED', 'SPOILED', 'OTHER')),
    created_at     timestamptz    NOT NULL DEFAULT now(),
    CHECK ((type = 'DISCARD') = (reason IS NOT NULL))
);

CREATE INDEX ix_inventory_events_item ON inventory_events (item_id, id);
