-- 레시피 (설계 2.6~2.8, 4장, ADR 0022)
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- household_id가 없으면 모든 가구가 보는 공용 레시피 (공공 레시피 DB, 이후 AI가 정리한 레시피)
CREATE TABLE recipes (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id     bigint       REFERENCES households (id) ON DELETE CASCADE,
    title            varchar(100) NOT NULL,
    normalized_title varchar(100) NOT NULL,
    category         varchar(30),
    steps            text         NOT NULL,
    source           varchar(20)  NOT NULL CHECK (source IN ('PUBLIC_DB', 'GENERATED', 'USER')),
    external_id      varchar(50),
    source_urls      jsonb,
    hidden           boolean      NOT NULL DEFAULT false,
    created_by       bigint       REFERENCES users (id) ON DELETE SET NULL,
    embedding_status varchar(10)  NOT NULL DEFAULT 'PENDING' CHECK (embedding_status IN ('PENDING', 'DONE', 'FAILED')),
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    -- 공공 DB는 원본 번호로 다시 적재해도 한 줄
    CONSTRAINT uk_recipes_source_external UNIQUE (source, external_id)
);

CREATE INDEX ix_recipes_title_trgm ON recipes USING gin (normalized_title gin_trgm_ops);
CREATE INDEX ix_recipes_household ON recipes (household_id);

-- 재고·장보기와 비교할 수 있게 나눈 재료. 나누지 못한 줄은 raw_text만 남는다
CREATE TABLE recipe_ingredients (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipe_id       bigint        NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    position        int           NOT NULL,
    section         varchar(30),
    raw_text        varchar(200)  NOT NULL,
    name            varchar(50),
    normalized_name varchar(50),
    amount_text     varchar(50),
    quantity        numeric(10, 2),
    unit            varchar(10)
);

CREATE INDEX ix_recipe_ingredients_recipe ON recipe_ingredients (recipe_id, position);
CREATE INDEX ix_recipe_ingredients_name ON recipe_ingredients (normalized_name);
