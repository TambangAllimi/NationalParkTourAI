SELECT version, description, success
FROM public.flyway_schema_history ORDER BY installed_rank;

SELECT park_name, count(*) AS course_rows,
 count(*) FILTER(WHERE lat IS NOT NULL AND lng IS NOT NULL) AS with_coordinates,
 count(*) FILTER(WHERE lat NOT BETWEEN -90 AND 90 OR lng NOT BETWEEN -180 AND 180) AS out_of_range
FROM public.national_park_course GROUP BY park_name ORDER BY park_name;

SELECT provider, count(*) AS poi_rows,
 count(*) FILTER(WHERE NULLIF(btrim(description),'') IS NOT NULL) AS with_description
FROM public.local_poi GROUP BY provider ORDER BY provider;

SELECT column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_schema='public' AND table_name='national_park_course' AND column_name IN ('lat','lng');
