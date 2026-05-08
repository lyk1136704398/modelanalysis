-- =============================================================================
-- 补 3 个子模板，消化 10 行 mismatch/failed
--   1) abb_S200P_K32plus       : K 曲线 ≥32A breaking=15kA
--   2) abb_SN201M_basic        : SN201M-xxx 变种型号
--   3) schneider_NG125_inverted: NG125 极数顺序倒置型 (CxxA xP)
-- =============================================================================
SET NAMES utf8mb4;

-- 2.1 S200P · K32+ 大电流子模板（与 basic 正则双命中，靠 support DESC 优先选中）
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_S200P_K32plus', 'abb', 'S200P', 'mcb',
 'S20{P}P-K{N>=32}',
 JSON_OBJECT(
   'regex', '^S20(?<pole>\\d)P-K(?<current>3[2-9]|[4-9]\\d|1\\d\\d)A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','S200P'),
     JSON_OBJECT('name','breaking','value','15'),
     JSON_OBJECT('name','trip_curve','value','K'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('S201P-K32','S203P-K40','S203P-K50','S204P-K50'),
 'active', 1.000, 'manual', 99, 1.000,
 '与 abb_S200P_basic 双命中，support=99 强制优先；breaking 15kA、trip_curve=K 字面量',
 'admin');

-- 2.2 SN201M 变种型号子模板（与 abb_SN201_basic 正则互斥）
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('abb_SN201M_basic', 'abb', 'SN201', 'mcb',
 'SN201M-{C}{N}',
 JSON_OBJECT(
   'regex', '^SN201M-(?<curve>[A-Z])(?<current>\\d{1,3})$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','SN201'),
     JSON_OBJECT('name','pole','value','1P'),
     JSON_OBJECT('name','breaking','value','M'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('SN201M-C10','SN201M-C16'),
 'active', 1.000, 'manual', 2, 1.000,
 'SN201M 变种型号，breaking 字面量 M，与 abb_SN201_basic 正则互斥',
 'admin');

-- 2.3 NG125 极数倒置子模板（与 schneider_NG125_basic 正则互斥）
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code,
   template_signature, template_struct, required_slots, example_inputs,
   status, gray_ratio, source, support, confidence, remark, created_by)
VALUES
('schneider_NG125_inverted', 'schneider', 'NG125', 'mcb',
 'NG125{B}{C}{N}A{P}P',
 JSON_OBJECT(
   'regex', '^NG125(?<bk>[NHL])(?<curve>[A-Z])(?<current>\\d{1,3})A(?<pole>\\d)P$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NG125'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NG125L C20A 3P','NG125L C20A 4P','NG125L D80A 4P'),
 'active', 1.000, 'manual', 3, 1.000,
 '极数与电流字段顺序与 basic 模板倒置；与 basic 正则互斥',
 'admin');

-- ---------- 验证 ----------
SELECT '== 全部 active 模板 ==' AS info;
SELECT id, template_code, brand_code, series_code, status, support
FROM model_template
WHERE status='active'
ORDER BY brand_code, series_code, support DESC;
