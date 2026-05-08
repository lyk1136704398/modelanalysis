-- =============================================================================
-- Top-19 模板 · 第 2 批（11 个）
-- DZ47-60 / HSM8-63 / MB1Q-63 / MB2-63 / NB1Z-63 / NBH-63 / NDB2-63 / NXB-63
-- RMC3-63 / S200 / TGB1N-63
-- =============================================================================
SET NAMES utf8mb4;

-- ============== DZ47-60 (chint) 主流 ==============
-- DZ47-60 2P C20 / DZ47-60/2P D40A / DZ47-60 1P C16 6kA 透明外壳
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('chint_DZ47_60_basic', 'chint', 'DZ47-60', 'mcb',
 'DZ47-60/?{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^DZ47-60/?(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','DZ47-60'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','60'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('DZ47-60 2P C20 6kA 透明外壳','DZ47-60  1P  C20','DZ47-60/2P D40A'),
 'active', 1.000, 'manual', 6, 0.500, '主流极数在前；breaking 主流 6kA 部分 4kA mismatch', 'admin');

-- DZ47-60 倒序：DZ47-60 C16 1P 透明外壳
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('chint_DZ47_60_inverted', 'chint', 'DZ47-60', 'mcb',
 'DZ47-60 {C}{N}A? {P}P',
 JSON_OBJECT(
   'regex', '^DZ47-60(?<curve>[A-Z])(?<current>\\d{1,3})A?(?<pole>\\d)P.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','DZ47-60'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','60'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('DZ47-60 C16 1P 透明外壳','DZ47-60 C50 2P 透明外壳'),
 'active', 1.000, 'manual', 6, 0.500, '倒序：曲线电流在前 极数在后', 'admin');

-- ============== HSM8-63 (huatong) ==============
-- 主流：HSM8-63 C16/1 / HSM8-63/C16A/1P
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('huatong_HSM8_63_main', 'huatong', 'HSM8-63', 'mcb',
 'HSM8-63/?{C}{N}A?/{P}P?',
 JSON_OBJECT(
   'regex', '^HSM8-63/?(?<curve>[A-Z])(?<current>\\d{1,3})A?/(?<pole>\\d)P?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','HSM8-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('HSM8-63 C16/1','HSM8-63/C16A/1P','HSM8-63 C40/3'),
 'active', 1.000, 'manual', 9, 0.700, '主流：曲线电流/极数；少数 4kA mismatch', 'admin');

-- HSM8-63 倒序：HSM8-63 1P C10A / HSM8-631PC16A
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('huatong_HSM8_63_inverted', 'huatong', 'HSM8-63', 'mcb',
 'HSM8-63 {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^HSM8-63(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','HSM8-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('HSM8-63 1P C10A','HSM8-631PC16A','HSM8-63 3P D40A'),
 'active', 1.000, 'manual', 4, 0.900, '倒序：极数在前', 'admin');

-- ============== MB1Q-63 (minyou) ==============
-- 注意：金标里 MB1Q-63 没有 breaking 字段！
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('minyou_MB1Q_63_basic', 'minyou', 'MB1Q-63', 'mcb',
 'MB1Q-63 {C}{N}/{P}',
 JSON_OBJECT(
   'regex', '^MB1Q-63(?<curve>[A-Z])(?<current>\\d{1,3})/(?<pole>\\d).*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','MB1Q-63'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','frame_current'),
 JSON_ARRAY('MB1Q-63 C25/3','MB1Q-63 D32/3 单磁','MB1Q-63 C25/3+MX AC230V/380V'),
 'active', 1.000, 'manual', 14, 0.930, '金标无 breaking 字段；容忍尾部"单磁"/"+MX..."等附件', 'admin');

-- ============== MB2-63 (minyou) ==============
-- 主流：MB2-63 C25/3
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('minyou_MB2_63_main', 'minyou', 'MB2-63', 'mcb',
 'MB2-63 {C}{N}A?/{P}P?',
 JSON_OBJECT(
   'regex', '^MB2-63/?(?<curve>[A-Z])(?<current>\\d{1,3})A?/(?<pole>\\d)P?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','MB2-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('MB2-63 C25/3','MB2-63 C32/3','MB2-63/C10/1P'),
 'active', 1.000, 'manual', 5, 0.800, '主流形态', 'admin');

-- MB2-63 H 变种：MB2H-63/D32A/3P (breaking=H)
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('minyou_MB2H_63', 'minyou', 'MB2-63', 'mcb',
 'MB2H-63/{C}{N}A/{P}P',
 JSON_OBJECT(
   'regex', '^MB2H-63/?(?<curve>[A-Z])(?<current>\\d{1,3})A?/?(?<pole>\\d)P?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','MB2-63'),
     JSON_OBJECT('name','breaking','value','H'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('MB2H-63/D32A/3P','MB2H-63/D63A/3P'),
 'active', 1.000, 'manual', 5, 0.900, 'H 高分断变种 breaking=H', 'admin');

-- MB2-63 倒序变种：MB2-63 1P C16A / MB2H-63 3P D40A
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('minyou_MB2_63_inverted', 'minyou', 'MB2-63', 'mcb',
 'MB2H?-63 {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^MB2(?<bk>H?)-63(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','MB2-63'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('MB2-63 1P C16A','MB2H-63 3P D40A'),
 'active', 1.000, 'manual', 2, 0.800,
 '倒序：极数在前；breaking 走 bk group（H 或空）。注意 bk 为空时 SegmentParser 会跳过，须知 MB2-63 1P 行 breaking 是 6kA 但 group=空 → mismatch',
 'admin');

-- ============== NB1Z-63 (chint) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('chint_NB1Z_63_basic', 'chint', 'NB1Z-63', 'mcb',
 'NB1Z-63 {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^NB1Z-63(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NB1Z-63'),
     JSON_OBJECT('name','breaking','value','10'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NB1Z-63 2P C10 AC400V DC220V(R)','NB1Z-63 2P C16 AC400V DC220V(R)'),
 'active', 1.000, 'manual', 10, 1.000, '容忍尾部 AC400V DC220V(R) 等电压标', 'admin');

-- ============== NBH-63 (oem) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('oem_NBH_63_basic', 'oem', 'NBH-63', 'mcb',
 'NBH-63 {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^NBH-63(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NBH-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NBH-63 1P C10','NBH-63 1P C10 专供','NBH-63  3P  D32'),
 'active', 1.000, 'manual', 16, 1.000, '容忍尾部"专供"等中文标', 'admin');

-- ============== NDB2-63 (nader) 主流 ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('nader_NDB2_63_main', 'nader', 'NDB2-63', 'mcb',
 'NDB2-63 {C}{N}A?/{P}',
 JSON_OBJECT(
   'regex', '^NDB2-63/?(?<curve>[A-Z])(?<current>\\d{1,3})A?/(?<pole>\\d)$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NDB2-63'),
     JSON_OBJECT('name','breaking','value','10'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NDB2-63 B16/1','NDB2-63 D32/2','NDB2-63C16/3'),
 'active', 1.000, 'manual', 9, 0.900, '主流：曲线电流/极数', 'admin');

-- NDB2-63 倒序：NDB2-63 C16 3P / NDB2-63/3P D10A
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('nader_NDB2_63_inverted', 'nader', 'NDB2-63', 'mcb',
 'NDB2-63/?{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^NDB2-63/?(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NDB2-63'),
     JSON_OBJECT('name','breaking','value','10'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NDB2-63 C16 3P','NDB2-63/3P D10A'),
 'active', 1.000, 'manual', 4, 0.900, '倒序：极数在前', 'admin');

-- ============== NXB-63 (chint) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('chint_NXB_63_basic', 'chint', 'NXB-63', 'mcb',
 'NXB-63/?{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^N[XB]B-63/?(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','NXB-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('NXB-63 4P D63','NXB-63/3P C20A+AX-X1+SHT-X1','NBX-63  2P  C40'),
 'active', 1.000, 'manual', 13, 1.000, '兼容 NBX-63 typo（OCR 误识）；容忍尾部附件', 'admin');

-- ============== RMC3-63 (people) 倒序主流 ==============
-- 主流：RMC3-63 D16A/2P 或 RMC3-63 C16A/1
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('people_RMC3_63_main', 'people', 'RMC3-63', 'mcb',
 'RMC3-63 {C}{N}A/{P}P?',
 JSON_OBJECT(
   'regex', '^RMC3-63/?(?<curve>[A-Z])(?<current>\\d{1,3})A?/(?<pole>\\d)P?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','RMC3-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('RMC3-63 D16A/2P','RMC3-63 C16A/1','RMC3-63 C32A/3P+MX(DC24V)+OF'),
 'active', 1.000, 'manual', 14, 0.940, '主流：电流在前 极数在后；容忍尾缀', 'admin');

-- RMC3-63 正序：RMC3-63/2P C16A
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('people_RMC3_63_normal', 'people', 'RMC3-63', 'mcb',
 'RMC3-63/{P}P {C}{N}A',
 JSON_OBJECT(
   'regex', '^RMC3-63/(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','RMC3-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('RMC3-63/2P C16A'),
 'active', 1.000, 'manual', 1, 0.900, '正序变种', 'admin');

-- ============== S200 (abb) ==============
-- S201-B10 / S202-K6 / S203-D80 (与 S200M/P 区别：无 M/P 后缀)
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('abb_S200_basic', 'abb', 'S200', 'mcb',
 'S20{P}-{C}{N}',
 JSON_OBJECT(
   'regex', '^S20(?<pole>\\d)-(?<curve>[A-Z])(?<current>\\d{1,3})$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','S200'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('S201-B10','S202-K6','S203-D80'),
 'active', 1.000, 'manual', 16, 0.800,
 '基础形态；6 行 1+NA 极数（S201-C16 NA 等）正则不匹配 → 后续可拆 NA 子模板',
 'admin');

-- ============== TGB1N-63 (tengen) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('tengen_TGB1N_63_basic', 'tengen', 'TGB1N-63', 'mcb',
 'TGB1N-63 {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^TGB1N-63(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','TGB1N-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('TGB1N-63 1P C10','TGB1N-63 1P C16A(祥云3.0)','TGB1N-63 2P C16A'),
 'active', 1.000, 'manual', 14, 1.000, '容忍尾部 (祥云3.0) 等中文标', 'admin');
