-- =============================================================================
-- 一次性补齐 Top-11 剩余 8 个模板：
--   S200M / S200P / S800 / C9N / M200M-K / SN201 / NG125 / OSMC65H
--
-- 已应用 README §9 所有踩坑规避：
--   1) 正则全部去空格（L3 会先 replaceAll("\\s+",""))
--   2) 金标里有但型号字面量锁死的 slot（如 breaking）补字面量段位
--   3) status='active' + gray_ratio=1.000 直接上线
-- =============================================================================
SET NAMES utf8mb4;

-- ---------- 1) 补品牌 obo ----------
INSERT IGNORE INTO dict_brand (brand_code, brand_name_cn, brand_name_en, aliases, country)
VALUES ('obo', 'OBO', 'OBO Bettermann',
        JSON_ARRAY('obo','OBO','obo bettermann','OBO Bettermann'),
        'Germany');

-- ---------- 2) 补 7 个系列 ----------
INSERT IGNORE INTO dict_series
  (series_code, brand_code, device_type_code, series_name_cn, series_name_en, case_sensitive, aliases)
VALUES
  ('S200P',   'abb',       'mcb', 'S200P 系列微型断路器',   'S200P',   1, JSON_ARRAY('S201P','S202P','S203P','S204P')),
  ('S800',    'abb',       'mcb', 'S800 系列微型断路器',    'S800',    1, JSON_ARRAY('S801','S802','S803','S804')),
  ('C9N',     'schneider', 'mcb', 'C9N 系列微型断路器（Easy9）', 'C9N', 1, JSON_ARRAY('C9','C9N','Easy9')),
  ('M200M-K', 'abb',       'mcb', 'M200M-K 电动机保护断路器', 'M200M-K', 1, JSON_ARRAY('M201M-K','M202M-K','M203M-K','M204M-K')),
  ('SN201',   'abb',       'mcb', 'SN201 系列微型断路器',   'SN201',   1, JSON_ARRAY('SN201','SN201M')),
  ('NG125',   'schneider', 'mcb', 'NG125 系列微型断路器',   'NG125',   1, JSON_ARRAY('NG125N','NG125H','NG125L')),
  ('OSMC65H', 'obo',       'mcb', 'OSMC65H 系列微型断路器', 'OSMC65H', 1, JSON_ARRAY('OSMC65H'));

-- ---------- 3) 8 个模板（含 S200M）逐一插入 ----------

-- 3.1 S200M（abb）23 条 · breaking 全部=10（10kA），用字面量段位
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_S200M_basic', 'abb', 'S200M', 'mcb',
 'S20{P}M-{C}{N}',
 JSON_OBJECT(
   'regex', '^S20(?<pole>\\d)M-(?<curve>[A-Z])(?<current>\\d{1,3})$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','S200M'),
     JSON_OBJECT('name','breaking','value','10'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('S201M-B6','S203M-B16','S204M-C16','S204M-D63'),
 'active', 1.000, 'manual', 23, 1.000, 'Top11 batch', 'admin');

-- 3.2 S200P（abb）19 条 · 主流 breaking=25kA，少数 K32+ 是 15kA（接受 5 条 mismatch）
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_S200P_basic', 'abb', 'S200P', 'mcb',
 'S20{P}P-{C}{N}A?',
 JSON_OBJECT(
   'regex', '^S20(?<pole>\\d)P-(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','S200P'),
     JSON_OBJECT('name','breaking','value','25'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('S201P-D10','S201P-K10','S203P-D20A','S204P-C25'),
 'active', 1.000, 'manual', 19, 0.700,
 '主流 breaking=25kA；K32A 及以上型号金标记为 15kA，会有 ~5 行 mismatch',
 'admin');

-- 3.3 S800（abb）14 条 · breaking 走 named group（[SCLN] 字母直接作为值）
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_S800_basic', 'abb', 'S800', 'mcb',
 'S80{P}{B}-{C}{N}',
 JSON_OBJECT(
   'regex', '^S80(?<pole>\\d)(?<bk>[SCLN])-(?<curve>[A-Z])(?<current>\\d{1,3})$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','S800'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('S801S-C16','S803C-D80','S804C-C125','S801N-C32'),
 'active', 1.000, 'manual', 14, 1.000,
 'breaking 字母 S/C/L/N 直接作为值（无 lookup 表）',
 'admin');

-- 3.4 C9N（schneider）16 条 · 实际型号字面量是 "C9 ..." 不是 "C9N ..."；breaking 主流 N
--      5 行金标 breaking=6 会 mismatch；带 +OF+MX 附件那行不命中正则
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('schneider_C9N_basic', 'schneider', 'C9N', 'mcb',
 'C9{P}P{C}{N}A{B}kA',
 JSON_OBJECT(
   'regex', '^C9(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A(?<bk>\\d{1,2})kA$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','C9N'),
     JSON_OBJECT('name','breaking','value','N'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('C9 1P C16A 6kA','C9 3P D32A 6kA'),
 'active', 1.000, 'manual', 16, 0.700,
 '主流 breaking=N；少量金标 breaking=6 会 mismatch；带附件 +OF+MX 的 1 条不命中',
 'admin');

-- 3.5 M200M-K（abb）10 条 · 全部 breaking=M、trip_curve=K
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_M200M_K_basic', 'abb', 'M200M-K', 'mcb',
 'M20{P}M-K{N}',
 JSON_OBJECT(
   'regex', '^M20(?<pole>\\d)M-K(?<current>\\d{1,3})$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','M200M-K'),
     JSON_OBJECT('name','breaking','value','M'),
     JSON_OBJECT('name','trip_curve','value','K'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('M201M-K16','M203M-K40','M203M-K6'),
 'active', 1.000, 'manual', 10, 1.000,
 '电动机保护型，trip_curve 固定 K，breaking 字面量 M',
 'admin');

-- 3.6 SN201（abb）10 条 · SN201 永远 1 极；主流 breaking=6kA
--      2 行 SN201M-... 不命中正则（后续可拆子模板）
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_SN201_basic', 'abb', 'SN201', 'mcb',
 'SN201-{C}{N}',
 JSON_OBJECT(
   'regex', '^SN201-(?<curve>[A-Z])(?<current>\\d{1,3})$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','SN201'),
     JSON_OBJECT('name','pole','value','1P'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('SN201-C16','SN201-D32','SN201-C6'),
 'active', 1.000, 'manual', 8, 0.800,
 'SN201 系列固定 1 极、6kA；2 行 SN201M-... 不命中（待新增子模板）',
 'admin');

-- 3.7 NG125（schneider）10 条 · 主流 NG125H/L 3P/4P，3 行 L 型号顺序颠倒不命中
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('schneider_NG125_basic', 'schneider', 'NG125', 'mcb',
 'NG125{B}{P}P{C}{N}A',
 JSON_OBJECT(
   'regex', '^NG125(?<bk>[NHL])(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NG125'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NG125H 3P C16A','NG125H 1P C16A','NG125H 3P D10A'),
 'active', 1.000, 'manual', 7, 0.700,
 'breaking 字母 N/H/L 走 group；3 行 NG125L XX 极 顺序颠倒不命中',
 'admin');

-- 3.8 OSMC65H（obo）10 条 · 全部 H
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('obo_OSMC65H_basic', 'obo', 'OSMC65H', 'mcb',
 'OSMC65H{P}P{C}{N}A',
 JSON_OBJECT(
   'regex', '^OSMC65H(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','OSMC65H'),
     JSON_OBJECT('name','breaking','value','H'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('OSMC65H 3P D63A','OSMC65H 4P C16A'),
 'active', 1.000, 'manual', 10, 1.000,
 '型号末尾 H 锁死 breaking=H',
 'admin');

-- ---------- 4) 验证 ----------
SELECT '== brand =='  AS info;
SELECT brand_code, brand_name_cn FROM dict_brand WHERE brand_code IN ('abb','schneider','wandao','obo');

SELECT '== series ==' AS info;
SELECT series_code, brand_code FROM dict_series
WHERE series_code IN ('SJ200','SE200','S200M','S200P','S800','BK63N','C9N','M200M-K','SN201','NG125','OSMC65H')
ORDER BY series_code;

SELECT '== templates =='  AS info;
SELECT id, template_code, brand_code, series_code, status, gray_ratio
FROM model_template ORDER BY id;
