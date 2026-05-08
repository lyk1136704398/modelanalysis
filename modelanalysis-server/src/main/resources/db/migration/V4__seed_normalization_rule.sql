-- =============================================================================
-- V4 · 27 条规范化规则种子（按 6 phase 分类）
-- charset(4) + confusable(8) + separator(6) + noise(6) + segment(1) + did_you_mean(2)
-- =============================================================================

SET NAMES utf8mb4;

-- charset · 字符集归一化
INSERT IGNORE INTO normalization_rule (rule_category, rule_code, pattern, replacement, scope, priority, is_regex, status, remark, source) VALUES
('charset','charset_nfkc','__NFKC__','',     'all',10,0,'active','Unicode NFKC 归一化（全角→半角）','manual'),
('charset','charset_full_space','　',' ',     'all',11,0,'active','全角空格→半角空格','manual'),
('charset','charset_zero_width','[\\u200B-\\u200D\\uFEFF]','','all',12,1,'active','零宽字符删除','manual'),
('charset','charset_trim','^\\s+|\\s+$','',  'all',13,1,'active','首尾空白去除','manual'),

-- confusable · 易混字符（数字位上下文中）
('confusable','conf_O_to_0','(?<=\\d)O(?=\\d|$)','0','all',20,1,'active','数字串中 O→0','manual'),
('confusable','conf_o_to_0','(?<=\\d)o(?=\\d|$)','0','all',21,1,'active','数字串中 o→0','manual'),
('confusable','conf_l_to_1','(?<=\\d)[lI](?=\\d|$)','1','all',22,1,'active','数字串中 l/I→1','manual'),
('confusable','conf_cyr_C','С','C','all',23,1,'active','西里尔 С→拉丁 C','manual'),
('confusable','conf_cyr_A','А','A','all',24,1,'active','西里尔 А→拉丁 A','manual'),
('confusable','conf_cyr_O','О','O','all',25,1,'active','西里尔 О→拉丁 O','manual'),
('confusable','conf_roman_I','Ⅰ','I','all',26,1,'active','罗马数字 Ⅰ→I','manual'),
('confusable','conf_dash_to_minus','[—–−]','-','all',27,1,'active','长破折/连字号→减号','manual'),

-- separator · 分隔符
('separator','sep_underscore','_','-','all',30,1,'active','下划线→连字符','manual'),
('separator','sep_full_slash','／','/','all',31,1,'active','全角斜杠→半角斜杠（保留斜杠的结构化语义）','manual'),
('separator','sep_multi_space','\\s{2,}',' ','all',32,1,'active','多空格合一','manual'),
('separator','sep_cn_comma','[，、]',',','all',33,1,'active','中文逗号→半角逗号','manual'),
('separator','sep_cn_colon','：',':','all',34,1,'active','中文冒号→半角冒号','manual'),
('separator','sep_dot_repeat','\\.\\.+','.','all',35,1,'active','多个点合一','manual'),

-- noise · 噪声词
('noise','noise_prefix_xinghao','^(型号|规格)\\s*[:：]?\\s*','','all',40,1,'active','开头"型号:/规格:"剥离','manual'),
('noise','noise_prefix_chanpin','^产品\\s*[:：]?\\s*','','all',41,1,'active','开头"产品:"剥离','manual'),
('noise','noise_paren_zh','（[^）]*）','','all',42,1,'active','中文括号说明丢弃','manual'),
('noise','noise_paren_en','\\([^)]*\\)','','all',43,1,'active','英文括号说明丢弃','manual'),
('noise','noise_trailing_period','[。.]+$','','all',44,1,'active','尾随标点剥离','manual'),
('noise','noise_zh_unit_lemma','[只|个|台|套|件]$','','all',45,1,'active','尾随中文计量单位剥离','manual'),

-- segment · 仅做空白合并；具体段位切分下沉到 L3（基于模板正则）以避免破坏 iC65 等原子代号
('segment','seg_collapse_space','\\s+',' ','all',59,1,'active','合并多余空格','manual'),

-- did_you_mean · 显式纠错（典型 case-sensitive 场景例外）
('did_you_mean','dym_iC65n','(?<![A-Za-z])iC65[nN](?![A-Za-z])','iC65N','brand:schneider',60,1,'active','iC65n→iC65N（保留大小写敏感）','manual'),
('did_you_mean','dym_NXM_space','NXM\\s+([A-Z])','NXM$1','brand:chint',61,1,'active','"NXM B"→"NXMB"','manual');

-- 标记 case_sensitive 系列规则需要保护：通过 preserve_case 字段表达（V4 简单版本：did_you_mean 不修正大小写敏感字段）
UPDATE normalization_rule SET preserve_case = 1 WHERE rule_category = 'did_you_mean';
