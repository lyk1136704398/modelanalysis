SET NAMES utf8mb4;

-- 修正 BK63N 模板正则：去掉与 L3 compact 阶段冲突的 3 个空格
UPDATE model_template
SET template_struct = JSON_SET(
        template_struct,
        '$.regex',
        '^BK63N(?<pole>\\d)P(?<curve>[A-Z])(?<current>\\d{1,3})A$'
    ),
    updated_at = CURRENT_TIMESTAMP(3)
WHERE template_code = 'wandao_BK63N_basic';

SELECT '== verify ==' AS info;
SELECT template_code, status,
       JSON_EXTRACT(template_struct, '$.regex') AS regex_now
FROM model_template
WHERE template_code = 'wandao_BK63N_basic';
