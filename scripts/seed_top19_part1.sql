-- =============================================================================
-- Top-19 模板 · 第 1 批（10 个）
-- 5SN6 / 5SY6 / BB1-63 / BB2A-63 / C120 / C65 / C65-DC / C9 / CDB6i / CH3N-63
-- =============================================================================
SET NAMES utf8mb4;

-- ============== 5SN6 (siemens) ==============
-- 紧凑形态：5SN6 + pole + current(2位) + 一位7|8 + CC|CN|CV
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('siemens_5SN6_compact', 'siemens', '5SN6', 'mcb',
 '5SN6{P}{N}\\d{C}{C}',
 JSON_OBJECT(
   'regex', '^5SN6(?<pole>\\d)(?<current>\\d{2})[78]C[CNV]$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','5SN6'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','trip_curve','value','C'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('5SN61108CN','5SN64257CN','5SN61637CN'),
 'active', 1.000, 'manual', 9, 0.900, '紧凑型主流；带空格的子模板单独处理', 'admin');

-- 5SN6 带空格变形：5SN6116-7CC 1P C16
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('siemens_5SN6_spaced', 'siemens', '5SN6', 'mcb',
 '5SN6{N}-7CC {P}P {C}{N}',
 JSON_OBJECT(
   'regex', '^5SN6\\d{3,4}-?[78]C[CNV](?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','5SN6'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('5SN6116-7CC 1P C16','5SN6132-7CN 1P C32A'),
 'active', 1.000, 'manual', 4, 0.800, '5SN6 带空格扩展形态', 'admin');

-- ============== 5SY6 (siemens) ==============
-- 主流：5SY6 \dP CxxA
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('siemens_5SY6_basic', 'siemens', '5SY6', 'mcb',
 '5SY6 {P}P {C}{N}A',
 JSON_OBJECT(
   'regex', '^5SY6(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','5SY6'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('5SY6 2P C2A','5SY6 3P C2A','5SY6220-7CC 2P C20A'),
 'active', 1.000, 'manual', 7, 0.800, '主流带空格形态', 'admin');

-- 5SY6 紧凑变形：5SY61067CC
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('siemens_5SY6_compact', 'siemens', '5SY6', 'mcb',
 '5SY6{P}{N}{N}{C}{C}',
 JSON_OBJECT(
   'regex', '^5SY6(?<pole>\\d)(?<current>\\d{2,3})[78]C[CV]$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','5SY6'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','trip_curve','value','C'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('5SY61067CC','5SY63327CC','5SY63407CC'),
 'active', 1.000, 'manual', 9, 0.800, '紧凑形态', 'admin');

-- ============== BB1-63 (beiyuan) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('beiyuan_BB1_63_basic', 'beiyuan', 'BB1-63', 'mcb',
 'BB1-63/{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^BB1-63/(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','BB1-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('BB1-63/1P C10','BB1-63/3P D16','BB1-63/4P C32'),
 'active', 1.000, 'manual', 14, 0.860, 'breaking 主流 6kA；2 行 4P 大电流 4.5kA mismatch', 'admin');

-- ============== BB2A-63 (beiyuan) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('beiyuan_BB2A_63_basic', 'beiyuan', 'BB2A-63', 'mcb',
 'BB2A-63/?{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^BB2A-63/?(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','BB2A-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('BB2A-63 3P C16','BB2A-63/3P C40A','BB2A-63/4P D63A'),
 'active', 1.000, 'manual', 10, 0.900, '容忍尾部附件文本（.* 收尾）', 'admin');

-- ============== C120 (schneider) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('schneider_C120_basic', 'schneider', 'C120', 'mcb',
 'C120{B}{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^C120(?<bk>[NHL])(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','C120'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('C120H 3P D 100A','C120L 3P C 125A','C120H 4P C80'),
 'active', 1.000, 'manual', 12, 0.900, 'breaking 字母 N/H/L 走 group；容忍尾缀附件', 'admin');

-- ============== C65 (schneider) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('schneider_C65_basic', 'schneider', 'C65', 'mcb',
 'C65{B}{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^C65(?<bk>[NHL])(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','C65'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('C65N 1P C20','C65H 1P C16A','C65L 3P D40A'),
 'active', 1.000, 'manual', 15, 1.000, '主流形态稳定', 'admin');

-- ============== C65-DC (schneider) ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('schneider_C65_DC_basic', 'schneider', 'C65-DC', 'mcb',
 'C65{B}-DC {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^C65(?<bk>[NHL])-DC(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','C65-DC'),
     JSON_OBJECT('name','breaking','groupName','bk'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('C65H-DC 1P C20A','C65N-DC 2P C40A','C65N-DC2P C63A'),
 'active', 1.000, 'manual', 15, 0.930, '容忍尾缀；C65H-DC C3A 2P+OF-1 顺序倒置那行不命中', 'admin');

-- ============== C9 (schneider) ==============
-- 注意 C9 与 C9N 是不同 series_label！且金标 series=C9 字面值
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('schneider_C9_basic', 'schneider', 'C9', 'mcb',
 'C9 {P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^C9(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','C9'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('C9 1P C10A','C9 2P D63A','C9 3P D6A'),
 'active', 1.000, 'manual', 5, 0.880,
 '与 schneider_C9N_basic 区别：C9_basic 不要求尾部 kA。1 行 DPNA VIGI 不命中。注意支持值 5 < C9N 的 16，避免抢 C9N 数据',
 'admin');

-- ============== CDB6i (delixi) 主流：CDB6i-63 /\dP CxxA ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('delixi_CDB6i_63', 'delixi', 'CDB6i', 'mcb',
 'CDB6i-63/{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^CDB6i-63/(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','CDB6i'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('CDB6i-63 /3P C16A','CDB6i-63 /3P C25A','CDB6i-63 /3P C32A'),
 'active', 1.000, 'manual', 5, 0.900, 'CDB6i-63 子型号', 'admin');

-- CDB6i 紧凑：CDB6i1D20 / CDB6Pi 1P D型 25A
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('delixi_CDB6i_compact', 'delixi', 'CDB6i', 'mcb',
 'CDB6Pi?{P}{C}{N}',
 JSON_OBJECT(
   'regex', '^CDB6Pi?(?<pole>\\d)P?(?<curve>[A-Z])(?:型)?(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','CDB6i'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('CDB6i1D20','CDB6i2C16','CDB6Pi 1P D型 20A'),
 'active', 1.000, 'manual', 7, 0.800, '紧凑型 + 中文"型"字型号', 'admin');

-- ============== CH3N-63 (oem) 主流：/curve current/pole ==============
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('oem_CH3N_63_main', 'oem', 'CH3N-63', 'mcb',
 'CH3N-63 {C}{N}/{P}',
 JSON_OBJECT(
   'regex', '^CH3N-63(?<curve>[A-Z])(?<current>\\d{1,3})/(?<pole>\\d)$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','CH3N-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('CH3N-63 C1/3','CH3N-63 D16/1','CH3N-63 D63/3'),
 'active', 1.000, 'manual', 7, 0.900, '主流形态：曲线在前 极数在后', 'admin');

-- CH3N-63 倒序：CH3N-63 1P C10 / CH3N-63/4P C63A
INSERT IGNORE INTO model_template
  (template_code, brand_code, series_code, device_type_code, template_signature, template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark, created_by) VALUES
('oem_CH3N_63_inverted', 'oem', 'CH3N-63', 'mcb',
 'CH3N-63/?{P}P {C}{N}A?',
 JSON_OBJECT(
   'regex', '^(?:[\\(（]禁用[\\)）])?CH3N-63/?(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A?.*$',
   'segments', JSON_ARRAY(
     JSON_OBJECT('name','series','value','CH3N-63'),
     JSON_OBJECT('name','breaking','value','6'),
     JSON_OBJECT('name','frame_current','value','63'),
     JSON_OBJECT('name','pole','table','_POLE_NUM','groupName','pole'),
     JSON_OBJECT('name','trip_curve','table','_TRIP_CURVE_ABCD','groupName','curve'),
     JSON_OBJECT('name','current','table','_CURRENT_AMP','groupName','current','unit','A')
   )
 ),
 JSON_ARRAY('series','pole','current','breaking'),
 JSON_ARRAY('CH3N-63 1P C10','CH3N-63/4P C63A','CH3N-63 3P C32A'),
 'active', 1.000, 'manual', 6, 0.900, '倒序变种 + 容忍 (禁用) 前缀', 'admin');
