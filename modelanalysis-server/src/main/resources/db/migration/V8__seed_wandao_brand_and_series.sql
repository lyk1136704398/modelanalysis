-- =============================================================================
-- V8: 补充字典 —— 万高品牌 + Top10 草稿模板对应的系列
--
-- 背景：docs/templates-top11-drafts.md 列出的 BK63N（万高）/SJ200/SE200/S200M
-- 系列在 V3 字典里未覆盖。万高 wandao 缺失会导致模板编辑器品牌下拉选不到。
-- 这里只做 INSERT IGNORE 安全补齐，不改动已有数据。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- dict_brand · 补 1 条
-- -----------------------------------------------------------------------------
INSERT IGNORE INTO dict_brand
  (brand_code, brand_name_cn, brand_name_en, aliases, country)
VALUES
  ('wandao', '万高', 'Wandao',
   JSON_ARRAY('wandao', '万高电气', '浙江万高', 'WANDAO'),
   'China');

-- -----------------------------------------------------------------------------
-- dict_series · 补 4 条（Top10 草稿模板对应的系列）
-- -----------------------------------------------------------------------------
INSERT IGNORE INTO dict_series
  (series_code, brand_code, device_type_code, series_name_cn, series_name_en,
   case_sensitive, aliases)
VALUES
  ('SJ200',  'abb',    'mcb', 'SJ200 系列微型断路器', 'SJ200', 1,
    JSON_ARRAY('SJ200N','SJ200H','SJ200L')),
  ('SE200',  'abb',    'mcb', 'SE200 系列微型断路器', 'SE200', 1,
    JSON_ARRAY('SE200N','SE201','SE202','SE203','SE204')),
  ('S200M',  'abb',    'mcb', 'S200M 系列微型断路器', 'S200M', 1,
    JSON_ARRAY('S201M','S202M','S203M','S204M')),
  ('BK63N',  'wandao', 'mcb', 'BK63N 系列微型断路器', 'BK63N', 1,
    JSON_ARRAY('BK-63N','BK63'));
