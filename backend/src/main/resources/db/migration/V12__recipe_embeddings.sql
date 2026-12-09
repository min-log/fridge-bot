-- 레시피 임베딩 (설계 2.6, ADR 0027). 레시피 하나 = 벡터 하나. 로컬 Ollama bge-m3(1024차원)
-- 모델이 바뀌면 다시 만들 수 있게 어떤 모델로 만들었는지 남긴다 (다른 모델의 벡터와는 비교하지 않는다)
CREATE TABLE recipe_embeddings (
    recipe_id  bigint       PRIMARY KEY REFERENCES recipes (id) ON DELETE CASCADE,
    model      varchar(100) NOT NULL,
    embedding  vector(1024) NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now()
);

CREATE INDEX ix_recipe_embeddings_hnsw ON recipe_embeddings USING hnsw (embedding vector_cosine_ops);

-- 임베딩 실패 횟수. 3번 실패하면 FAILED로 두고 다시 시도하지 않는다 (앱을 다시 켜면 다시 시도)
ALTER TABLE recipes ADD COLUMN embedding_failures int NOT NULL DEFAULT 0;
CREATE INDEX ix_recipes_embedding_pending ON recipes (id) WHERE embedding_status = 'PENDING';
