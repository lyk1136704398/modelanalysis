SET NAMES utf8mb4;
INSERT IGNORE INTO dict_brand (brand_code, brand_name_cn, brand_name_en, aliases, country)
VALUES ('wandao','万高','Wandao',JSON_ARRAY('wandao','万高电气','浙江万高','WANDAO'),'China');

INSERT IGNORE INTO dict_series (series_code, brand_code, device_type_code, series_name_cn, series_name_en, case_sensitive, aliases) VALUES
 ('SJ200','abb','mcb','SJ200 系列微型断路器','SJ200',1,JSON_ARRAY('SJ200N','SJ200H','SJ200L')),
 ('SE200','abb','mcb','SE200 系列微型断路器','SE200',1,JSON_ARRAY('SE200N','SE201','SE202','SE203','SE204')),
 ('S200M','abb','mcb','S200M 系列微型断路器','S200M',1,JSON_ARRAY('S201M','S202M','S203M','S204M')),
 ('BK63N','wandao','mcb','BK63N 系列微型断路器','BK63N',1,JSON_ARRAY('BK-63N','BK63'));

SELECT '== brand check ==' AS info;
SELECT brand_code, brand_name_cn, brand_name_en FROM dict_brand WHERE brand_code='wandao';
SELECT '== series check ==' AS info;
SELECT series_code, brand_code, series_name_cn FROM dict_series WHERE series_code IN ('SJ200','SE200','S200M','BK63N');
