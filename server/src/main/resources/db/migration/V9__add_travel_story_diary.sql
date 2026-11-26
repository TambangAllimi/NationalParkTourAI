-- Keep existing AI stories and reference/weather data unchanged.
-- An independently written diary can exist before an AI draft has been generated.
ALTER TABLE public.travel_story ADD COLUMN diary_content TEXT;
ALTER TABLE public.travel_story ALTER COLUMN content DROP NOT NULL;
COMMENT ON COLUMN public.travel_story.diary_content IS '사용자가 직접 작성한 일기. AI 생성 본문(content)과 별도로 보존';
COMMENT ON COLUMN public.travel_story.content IS 'AI 여행기 본문. 아직 생성하지 않았으면 NULL';
