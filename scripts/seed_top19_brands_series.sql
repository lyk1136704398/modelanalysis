-- =============================================================================
-- Top-19 (Tier 1+2) 系列模板批量入库
--   1) 补 5 个品牌：beiyuan / minyou / nader / people / oem(无品牌兜底)
--   2) 补 21 个系列字典
--   3) 插入 25 个模板（多数 1 个主模板 + 6 个系列拆子模板）
--
-- 严格遵守 README §9：正则不含空格，金标固定字段用字面量段位
-- =============================================================================
SET NAMES utf8mb4;

-- ============== 1) 新品牌 ==============
INSERT IGNORE INTO dict_brand (brand_code, brand_name_cn, brand_name_en, aliases, country) VALUES
('beiyuan', '北元',    'Beiyuan',  JSON_ARRAY('beiyuan','北元','BEIYUAN'),                  'China'),
('minyou',  '民友',    'Minyou',   JSON_ARRAY('minyou','民友','MINYOU'),                    'China'),
('nader',   '南德',    'Nader',    JSON_ARRAY('nader','上海南德','NADER'),                  'China'),
('people',  '人民电器','People',   JSON_ARRAY('people','人民','人民电器','PEOPLE'),         'China'),
('oem',     'OEM贴牌', 'OEM',      JSON_ARRAY('oem','OEM','贴牌','无品牌','generic'),       'China');

-- ============== 2) 新系列 ==============
INSERT IGNORE INTO dict_series
  (series_code, brand_code, device_type_code, series_name_cn, series_name_en, case_sensitive, aliases) VALUES
('5SN6',     'siemens',   'mcb', '5SN6 西门子微型断路器',   '5SN6',     1, JSON_ARRAY('5SN6')),
('5SY6',     'siemens',   'mcb', '5SY6 西门子微型断路器',   '5SY6',     1, JSON_ARRAY('5SY6')),
('BB1-63',   'beiyuan',   'mcb', 'BB1-63 北元微型断路器',   'BB1-63',   1, JSON_ARRAY('BB1-63','BB163')),
('BB2A-63',  'beiyuan',   'mcb', 'BB2A-63 北元微型断路器',  'BB2A-63',  1, JSON_ARRAY('BB2A-63','BB2A')),
('C120',     'schneider', 'mcb', 'C120 施耐德塑壳断路器',   'C120',     1, JSON_ARRAY('C120','C120N','C120H','C120L')),
('C65',      'schneider', 'mcb', 'C65 施耐德微型断路器',    'C65',      1, JSON_ARRAY('C65','C65N','C65H','C65L')),
('C65-DC',   'schneider', 'mcb', 'C65-DC 施耐德直流断路器', 'C65-DC',   1, JSON_ARRAY('C65-DC')),
('C9',       'schneider', 'mcb', 'C9 施耐德 Easy9',         'C9',       1, JSON_ARRAY('C9','Easy9')),
('CDB6i',    'delixi',    'mcb', 'CDB6i 德力西微型断路器',  'CDB6i',    1, JSON_ARRAY('CDB6i','CDB6Pi','CDB6i-63')),
('CH3N-63',  'oem',       'mcb', 'CH3N-63 OEM 微型断路器',  'CH3N-63',  1, JSON_ARRAY('CH3N-63','CH3N')),
('DZ47-60',  'chint',     'mcb', 'DZ47-60 正泰微型断路器',  'DZ47-60',  1, JSON_ARRAY('DZ47-60','DZ4760')),
('HSM8-63',  'huatong',   'mcb', 'HSM8-63 华通微型断路器',  'HSM8-63',  1, JSON_ARRAY('HSM8-63','HSM8')),
('MB1Q-63',  'minyou',    'mcb', 'MB1Q-63 民友微型断路器',  'MB1Q-63',  1, JSON_ARRAY('MB1Q-63','MB1Q')),
('MB2-63',   'minyou',    'mcb', 'MB2-63 民友微型断路器',   'MB2-63',   1, JSON_ARRAY('MB2-63','MB2H-63')),
('NB1Z-63',  'chint',     'mcb', 'NB1Z-63 正泰微型断路器',  'NB1Z-63',  1, JSON_ARRAY('NB1Z-63','NB1Z')),
('NBH-63',   'oem',       'mcb', 'NBH-63 OEM 微型断路器',   'NBH-63',   1, JSON_ARRAY('NBH-63','NBH')),
('NDB2-63',  'nader',     'mcb', 'NDB2-63 南德微型断路器',  'NDB2-63',  1, JSON_ARRAY('NDB2-63','NDB2')),
('NXB-63',   'chint',     'mcb', 'NXB-63 正泰微型断路器',   'NXB-63',   1, JSON_ARRAY('NXB-63','NXB','NBX-63')),
('RMC3-63',  'people',    'mcb', 'RMC3-63 人民微型断路器',  'RMC3-63',  1, JSON_ARRAY('RMC3-63','RMC3')),
('S200',     'abb',       'mcb', 'S200 ABB 微型断路器',     'S200',     1, JSON_ARRAY('S200','S201','S202','S203')),
('TGB1N-63', 'tengen',    'mcb', 'TGB1N-63 天正微型断路器', 'TGB1N-63', 1, JSON_ARRAY('TGB1N-63','TGB1N'));
