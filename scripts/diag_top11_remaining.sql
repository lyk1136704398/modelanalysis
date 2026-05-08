SET NAMES utf8mb4;

SELECT '== 1. \u54c1\u724c\u5b58\u5728\u68c0\u67e5 ==' AS info;
SELECT brand_code, brand_name_cn FROM dict_brand
WHERE brand_code IN ('abb','schneider','wandao','obo');

SELECT '== 2. \u5df2\u6709\u7684\u7cfb\u5217\u68c0\u67e5 ==' AS info;
SELECT series_code, brand_code, device_type_code FROM dict_series
WHERE series_code IN ('SJ200','SE200','S200M','S200P','S800','BK63N','C9N','M200M-K','SN201','NG125','OSMC65H');

SELECT '== 3. slot_lookup \u8868\u68c0\u67e5 ==' AS info;
SELECT lookup_table, COUNT(*) AS rows_cnt
FROM slot_lookup
WHERE lookup_table IN ('_POLE_NUM','_TRIP_CURVE_ABCD','_CURRENT_AMP','_BREAKING_KA','S800_BREAKING','NG125_BREAKING')
GROUP BY lookup_table
ORDER BY lookup_table;

SELECT '== 4. \u6a21\u677f\u8868\u73b0\u72b6 ==' AS info;
SELECT id, template_code, brand_code, series_code, status FROM model_template
ORDER BY id;

SELECT '== 5. \u8fd9 7 \u4e2a\u7cfb\u5217\u91d1\u6807\u91cc\u7684 slot \u952e\u96c6\u5408\uff08\u51b3\u5b9a\u8981\u4e0d\u8981\u52a0\u5b57\u9762\u91cf\u6bb5\u4f4d\uff09==' AS info;
SELECT series_label, JSON_KEYS(gold_slots_json) AS slot_keys, COUNT(*) AS cnt
FROM gold_dataset
WHERE series_label IN ('S200M','S200P','S800','C9N','M200M-K','SN201','NG125','OSMC65H')
GROUP BY series_label, JSON_KEYS(gold_slots_json);

SELECT '== 6. \u91d1\u6807\u91cc\u8fd9 7 \u4e2a\u7cfb\u5217\u7684 model_code \u6837\u4f8b ==' AS info;
SELECT series_label, GROUP_CONCAT(DISTINCT model_code ORDER BY model_code SEPARATOR ' | ') AS samples
FROM (
  SELECT series_label, model_code FROM gold_dataset
  WHERE series_label IN ('S200M','S200P','S800','C9N','M200M-K','SN201','NG125','OSMC65H')
  ORDER BY series_label, row_no LIMIT 100
) t
GROUP BY series_label;
