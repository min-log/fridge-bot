-- 재료 이름별 기본 보관 일수. 카테고리 기본값(category_shelf_life)과 크게 다른 재료만 둔다
-- (예: 라면은 가공식품이지만 실온에서 수개월, 양파·감자는 채소지만 실온에서 한 달).
-- 이름은 띄어쓰기를 뺀 값으로 비교한다. 일반적인 보관 기간 안내를 참고한 초안이고 쓰면서 고친다
CREATE TABLE item_shelf_life (
    name         varchar(100) NOT NULL,
    location     varchar(10)  NOT NULL CHECK (location IN ('FRIDGE', 'FREEZER', 'PANTRY')),
    default_days int          NOT NULL CHECK (default_days >= 0),
    PRIMARY KEY (name, location)
);

INSERT INTO item_shelf_life (name, location, default_days) VALUES
    ('양파', 'PANTRY', 30), ('양파', 'FRIDGE', 30),
    ('감자', 'PANTRY', 30),
    ('고구마', 'PANTRY', 21),
    ('당근', 'FRIDGE', 14),
    ('대파', 'FRIDGE', 7), ('대파', 'FREEZER', 60),
    ('마늘', 'FRIDGE', 14), ('마늘', 'FREEZER', 90),
    ('콩나물', 'FRIDGE', 3),
    ('숙주', 'FRIDGE', 2),
    ('시금치', 'FRIDGE', 3),
    ('상추', 'FRIDGE', 4),
    ('고추', 'FRIDGE', 10),
    ('애호박', 'FRIDGE', 7),
    ('오이', 'FRIDGE', 7),
    ('양배추', 'FRIDGE', 14),
    ('무', 'FRIDGE', 14),
    ('토마토', 'FRIDGE', 7),
    ('사과', 'FRIDGE', 30), ('사과', 'PANTRY', 7),
    ('바나나', 'PANTRY', 5),
    ('닭고기', 'FRIDGE', 2),
    ('김치', 'FRIDGE', 30),
    ('순두부', 'FRIDGE', 3),
    ('요거트', 'FRIDGE', 14),
    ('치즈', 'FRIDGE', 30),
    ('버터', 'FRIDGE', 60), ('버터', 'FREEZER', 180),
    ('떡', 'FRIDGE', 3), ('떡', 'FREEZER', 90), ('떡', 'PANTRY', 2),
    ('라면', 'PANTRY', 180),
    ('고추장', 'FRIDGE', 180),
    ('된장', 'FRIDGE', 180);
