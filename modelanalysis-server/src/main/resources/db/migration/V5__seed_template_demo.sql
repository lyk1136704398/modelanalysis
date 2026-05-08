-- =============================================================================
-- V5 · 示例模板 + slot_lookup 演示数据（W2 阶段）
--   1) schneider iC65（小型断路器，case-sensitive 系列代号）
--      支持解析：iC65N C16 1P / iC65H D32 3P / iC65L B6 2P 等
--   2) chint NM1（塑壳断路器）
--      支持解析：NM1-630S/3300 / NM1-100H/3300 / NM1-250L/4300 等
-- =============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------
-- 模板 1：schneider_iC65_C_NHL  （iC65{breaking}{curve}{current}{pole}P）
-- ----------------------------------------------------------------------
INSERT IGNORE INTO model_template
(template_code, brand_code, series_code, device_type_code, template_signature,
 template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark)
VALUES (
 'schneider_iC65_NHL',
 'schneider',
 'iC65',
 'mcb',
 'iC65[NHL][BCDKZ]\\d+[1-4]P',
 '{
   "regex":"^iC65(?<breaking>[NHL])(?<curve>[BCDKZ])(?<current>\\\\d{1,3})(?<pole>[1-4])P$",
   "segments":[
     {"name":"series","value":"iC65"},
     {"name":"breaking","groupName":"breaking","table":"iC65_BREAKING"},
     {"name":"trip_curve","groupName":"curve","table":"iC65_TRIP_CURVE"},
     {"name":"current","groupName":"current","table":"iC65_CURRENT","unit":"A"},
     {"name":"pole","groupName":"pole","table":"iC65_POLE"}
   ]
 }',
 JSON_ARRAY('breaking','trip_curve','current','pole'),
 JSON_ARRAY('iC65N C16 1P','iC65H D32 3P','iC65L B6 2P','iC65N C40 4P'),
 'active',
 1.000,
 'manual',
 100,
 1.000,
 'W2 demo template');

-- ----------------------------------------------------------------------
-- 模板 2：chint_NM1_SHL  （NM1-{frame}{class}/{pole}{trip_code}）
-- ----------------------------------------------------------------------
INSERT IGNORE INTO model_template
(template_code, brand_code, series_code, device_type_code, template_signature,
 template_struct, required_slots, example_inputs, status, gray_ratio, source, support, confidence, remark)
VALUES (
 'chint_NM1_SHL',
 'chint',
 'NM1',
 'mccb',
 'NM1-\\d+[SHL]/[1-4]\\d{3}',
 '{
   "regex":"^NM1-(?<frame>63|100|160|225|250|400|630|800)(?<class>[SHL])/(?<pole>[1-4])(?<trip>\\\\d{3})$",
   "segments":[
     {"name":"series","value":"NM1"},
     {"name":"frame","groupName":"frame","table":"NM1_FRAME","unit":"A"},
     {"name":"class","groupName":"class","table":"NM1_CLASS"},
     {"name":"pole","groupName":"pole","table":"NM1_POLE"},
     {"name":"trip_code","groupName":"trip","table":"NM1_TRIP"}
   ]
 }',
 JSON_ARRAY('frame','class','pole','trip_code'),
 JSON_ARRAY('NM1-630S/3300','NM1-100H/3300','NM1-250L/4300'),
 'active',
 1.000,
 'manual',
 80,
 1.000,
 'W2 demo template');

-- =============================================================================
-- slot_lookup · iC65 系列段位映射
-- =============================================================================
INSERT IGNORE INTO slot_lookup (table_name, context_key, raw_char, parsed_value, numeric_value, unit, confidence, source, remark, status) VALUES
-- iC65_BREAKING  分断能力等级（context = "*" 表示无上下文限定）
('iC65_BREAKING','*','N','6kA',6,'kA',1.000,'manual','iC65N',1),
('iC65_BREAKING','*','H','10kA',10,'kA',1.000,'manual','iC65H',1),
('iC65_BREAKING','*','L','25kA',25,'kA',1.000,'manual','iC65L',1),

-- iC65_TRIP_CURVE  脱扣曲线
('iC65_TRIP_CURVE','*','B','B',NULL,NULL,1.000,'manual','3-5 In',1),
('iC65_TRIP_CURVE','*','C','C',NULL,NULL,1.000,'manual','5-10 In',1),
('iC65_TRIP_CURVE','*','D','D',NULL,NULL,1.000,'manual','10-14 In',1),
('iC65_TRIP_CURVE','*','K','K',NULL,NULL,1.000,'manual','8-14 In',1),
('iC65_TRIP_CURVE','*','Z','Z',NULL,NULL,1.000,'manual','2-3 In',1),

-- iC65_CURRENT  额定电流（标准电流系列）
('iC65_CURRENT','*','1','1A',1,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','2','2A',2,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','3','3A',3,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','4','4A',4,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','6','6A',6,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','10','10A',10,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','13','13A',13,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','16','16A',16,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','20','20A',20,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','25','25A',25,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','32','32A',32,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','40','40A',40,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','50','50A',50,'A',1.000,'manual',NULL,1),
('iC65_CURRENT','*','63','63A',63,'A',1.000,'manual',NULL,1),

-- iC65_POLE  极数
('iC65_POLE','*','1','1P',1,'P',1.000,'manual',NULL,1),
('iC65_POLE','*','2','2P',2,'P',1.000,'manual',NULL,1),
('iC65_POLE','*','3','3P',3,'P',1.000,'manual',NULL,1),
('iC65_POLE','*','4','4P',4,'P',1.000,'manual',NULL,1);

-- =============================================================================
-- slot_lookup · NM1 系列段位映射
-- =============================================================================
INSERT IGNORE INTO slot_lookup (table_name, context_key, raw_char, parsed_value, numeric_value, unit, confidence, source, remark, status) VALUES
-- NM1_FRAME 壳架等级
('NM1_FRAME','*','63','63A',63,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','100','100A',100,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','160','160A',160,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','225','225A',225,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','250','250A',250,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','400','400A',400,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','630','630A',630,'A',1.000,'manual',NULL,1),
('NM1_FRAME','*','800','800A',800,'A',1.000,'manual',NULL,1),

-- NM1_CLASS 同字符多值演示：S 在不同 frame 下分断能力不同 →
-- 此处为简化保持单值；W6 演示同字符多值时再扩展 context_key
('NM1_CLASS','*','S','Standard (Icu=35kA)',35,'kA',1.000,'manual','标准型',1),
('NM1_CLASS','*','H','High (Icu=70kA)',70,'kA',1.000,'manual','高分断',1),
('NM1_CLASS','*','L','Low (Icu=20kA)',20,'kA',1.000,'manual','经济型',1),

-- NM1_POLE
('NM1_POLE','*','1','1P',1,'P',1.000,'manual',NULL,1),
('NM1_POLE','*','2','2P',2,'P',1.000,'manual',NULL,1),
('NM1_POLE','*','3','3P',3,'P',1.000,'manual',NULL,1),
('NM1_POLE','*','4','4P',4,'P',1.000,'manual',NULL,1),

-- NM1_TRIP 三位脱扣编码
('NM1_TRIP','*','100','热磁式',NULL,NULL,1.000,'manual','TM',1),
('NM1_TRIP','*','200','磁式',NULL,NULL,1.000,'manual','MA',1),
('NM1_TRIP','*','300','电子式',NULL,NULL,1.000,'manual','LSI',1),
('NM1_TRIP','*','310','电子式LSI+漏电',NULL,NULL,1.000,'manual','LSI+R',1),
('NM1_TRIP','*','330','电子式LSIG',NULL,NULL,1.000,'manual','LSIG',1);
