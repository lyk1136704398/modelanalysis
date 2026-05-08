SET NAMES utf8mb4;

SELECT '== 1. BK63N 模板状态 ==' AS info;
SELECT id, template_code, brand_code, series_code, status, gray_ratio,
       LEFT(template_struct, 200) AS struct_head,
       updated_at
FROM model_template
WHERE series_code = 'BK63N' OR template_code LIKE '%BK63N%' OR template_code LIKE '%wandao%';

SELECT '== 2. 完整 template_struct ==' AS info;
SELECT id, template_code, status, template_struct
FROM model_template
WHERE series_code = 'BK63N' OR template_code LIKE '%BK63N%';

SELECT '== 3. 金标里 BK63N 行的 brand_hint ==' AS info;
SELECT brand_hint, series_label, COUNT(*) AS cnt,
       MIN(model_code) AS sample_min, MAX(model_code) AS sample_max
FROM gold_dataset
WHERE series_label='BK63N' OR model_code LIKE 'BK63N%'
GROUP BY brand_hint, series_label
ORDER BY cnt DESC;

SELECT '== 4. BK63N 样例 5 行 ==' AS info;
SELECT id, row_no, model_code, material_name, brand_hint, series_label,
       parse_status, parse_template_code
FROM gold_dataset
WHERE series_label='BK63N' OR model_code LIKE 'BK63N%'
LIMIT 5;

SELECT '== 5. 全部 active 模板（看模板注册表） ==' AS info;
SELECT id, template_code, brand_code, series_code, status, gray_ratio
FROM model_template
WHERE status='active'
ORDER BY brand_code, series_code;
