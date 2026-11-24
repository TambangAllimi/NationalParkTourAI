-- Demonstration membership only, not general accessibility/suitability ratings.
-- Source and evidence: docs/db/demo_20261124/local_poi_demo_tags.csv
-- Flyway executes this migration in one transaction. Existing V1-V13 and V8 seeds are unchanged.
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
    ('TOURAPI', '130234', '내장산 탐방안내소', '정읍', '관광', '부모님', '시연_부모님, 탐방정보, 전시');

DO $$
BEGIN
    IF (SELECT count(*) FROM demo_poi_tags_v14) <> 7 OR (
        SELECT count(*) FROM public.local_poi p
        JOIN demo_poi_tags_v14 s ON p.provider=s.provider AND p.external_id=s.external_id
        AND p.name=s.name AND p.region=s.region AND p.category=s.category
    ) <> 7 THEN
        RAISE EXCEPTION 'V14 expected 7 matching demo places; no tags were saved';
    END IF;
    -- Replace only blank, previously supplied demo tags, or the final persona labels.
    -- Stop instead of erasing a teammate's unrelated custom tags.
    IF EXISTS (
        SELECT 1 FROM public.local_poi p
        JOIN demo_poi_tags_v14 s ON p.provider=s.provider AND p.external_id=s.external_id
        CROSS JOIN LATERAL regexp_split_to_table(coalesce(p.tags, ''), ',') t(value)
        WHERE btrim(value) <> ''
          AND NOT (btrim(value) = ANY(regexp_split_to_array(
              concat_ws(',', s.previous_demo_tags, s.tags), ',\s*')))
    ) THEN
        RAISE EXCEPTION 'V14 found unrelated existing tags; review them before replacing';
    END IF;
END $$;

UPDATE public.local_poi p SET tags=s.tags
FROM demo_poi_tags_v14 s
WHERE p.provider=s.provider AND p.external_id=s.external_id
  AND p.tags IS DISTINCT FROM s.tags;
