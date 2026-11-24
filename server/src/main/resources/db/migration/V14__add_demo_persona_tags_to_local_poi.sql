-- Personal / parents demo candidates in BOTH Jeongeup and Muju.
-- CSV and evidence: docs/db/demo_20261124/local_poi_demo_tags.csv
-- Only tags is assigned; search_vector follows the existing generated-column definition.
-- Flyway manages the transaction. Standalone use requires psql --single-transaction.
CREATE TEMP TABLE demo_poi_tags_v14 (
    provider TEXT NOT NULL,
    external_id TEXT NOT NULL,
    name TEXT NOT NULL,
    region TEXT NOT NULL,
    category TEXT NOT NULL,
    tags TEXT NOT NULL,
    previous_demo_tags TEXT NOT NULL,
    PRIMARY KEY (provider, external_id)
) ON COMMIT DROP;

INSERT INTO demo_poi_tags_v14 (provider, external_id, name, region, category, tags, previous_demo_tags)
VALUES
    ('TOURAPI', '2715684', '내장산 단풍생태공원', '정읍', '관광', '개인', '시연_개인, 자연감상, 공원'),
    ('TOURAPI', '1626138', '내장산조각공원', '정읍', '관광', '개인', '시연_개인, 조각감상, 자연감상'),
    ('TOURAPI', '2859150', '제이포렛', '정읍', '식음', '개인, 부모님', '시연_개인, 카페, 정원, 휴식, 시연_부모님'),
    ('TOURAPI', '133572', '한국관', '정읍', '식음', '개인, 부모님', '시연_개인, 한식, 산채정식, 시연_부모님'),
    ('TOURAPI', '4071803', '정읍시립박물관', '정읍', '관광', '개인, 부모님', '시연_개인, 박물관, 역사문화, 전시, 시연_부모님'),
    ('TOURAPI', '2758165', '국화회관', '정읍', '식음', '부모님', '시연_부모님, 한식, 쌈밥'),
    ('TOURAPI', '130234', '내장산 탐방안내소', '정읍', '관광', '부모님', '시연_부모님, 탐방정보, 전시'),
    ('TOURAPI', '125416', '국립 덕유산자연휴양림', '무주', '관광', '개인', ''),
    ('TOURAPI', '2606139', '김환태문학관&최북미술관', '무주', '관광', '개인, 부모님', ''),
    ('TOURAPI', '4090399', '나무와그릇', '무주', '식음', '개인, 부모님', ''),
    ('TOURAPI', '2905139', '카페 브라운', '무주', '식음', '개인, 부모님', ''),
    ('TOURAPI', '135889', '한국관', '무주', '식음', '개인', ''),
    ('TOURAPI', '135563', '가족마당', '무주', '식음', '부모님', ''),
    ('TOURAPI', '129562', '무주향교', '무주', '관광', '부모님', '');

LOCK TABLE public.local_poi IN SHARE ROW EXCLUSIVE MODE;
DO $$
BEGIN
    IF (SELECT count(*) FROM demo_poi_tags_v14) <> 14 OR (
        SELECT count(*) FROM public.local_poi p
        JOIN demo_poi_tags_v14 s ON p.provider=s.provider AND p.external_id=s.external_id
        AND p.name=s.name AND p.region=s.region AND p.category=s.category
    ) <> 14 THEN
        RAISE EXCEPTION 'V14 expected 14 matching places in both regions; nothing saved';
    END IF;
    IF EXISTS (
        SELECT 1 FROM public.local_poi p
        JOIN demo_poi_tags_v14 s ON p.provider=s.provider AND p.external_id=s.external_id
        CROSS JOIN LATERAL regexp_split_to_table(coalesce(p.tags, ''), ',') t(value)
        WHERE btrim(value) <> ''
          AND NOT (btrim(value) = ANY(regexp_split_to_array(
              concat_ws(',', s.previous_demo_tags, s.tags), ',\s*')))
    ) THEN
        RAISE EXCEPTION 'V14 found unrelated existing tags; review before replacing';
    END IF;
END $$;

CREATE TEMP TABLE demo_poi_before_v14 ON COMMIT DROP AS
SELECT poi_id, to_jsonb(p) AS row_data FROM public.local_poi p;

UPDATE public.local_poi p SET tags=s.tags
FROM demo_poi_tags_v14 s
WHERE p.provider=s.provider AND p.external_id=s.external_id
  AND p.tags IS DISTINCT FROM s.tags;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM demo_poi_before_v14 b
        FULL JOIN public.local_poi p ON p.poi_id=b.poi_id
        WHERE b.poi_id IS NULL OR p.poi_id IS NULL
           OR (b.row_data-'tags'-'search_vector')
              IS DISTINCT FROM (to_jsonb(p)-'tags'-'search_vector')
    ) THEN RAISE EXCEPTION 'Unexpected change outside tags; rolled back'; END IF;
    IF EXISTS (
        SELECT 1 FROM public.local_poi p JOIN demo_poi_before_v14 b USING(poi_id)
        WHERE NOT EXISTS (SELECT 1 FROM demo_poi_tags_v14 s
                          WHERE p.provider=s.provider AND p.external_id=s.external_id)
          AND to_jsonb(p) IS DISTINCT FROM b.row_data
    ) THEN RAISE EXCEPTION 'Non-target row changed; rolled back'; END IF;
    IF EXISTS (
        SELECT 1 FROM public.local_poi p JOIN demo_poi_tags_v14 s
        ON p.provider=s.provider AND p.external_id=s.external_id
        WHERE p.tags IS DISTINCT FROM s.tags
    ) THEN RAISE EXCEPTION 'Requested labels missing; rolled back'; END IF;
END $$;
