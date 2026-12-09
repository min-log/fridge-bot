-- 찜한 레시피 (설계 2.9). 가구 단위: 같은 가구 사람이 찜한 것은 같이 본다
CREATE TABLE saved_recipes (
    household_id bigint      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    recipe_id    bigint      NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    saved_by     bigint      REFERENCES users (id) ON DELETE SET NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (household_id, recipe_id)
);

CREATE INDEX ix_saved_recipes_household_created ON saved_recipes (household_id, created_at DESC);
