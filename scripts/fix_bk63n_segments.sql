SET NAMES utf8mb4;

-- 给 BK63N 模板补两个字面量段位：breaking=N, frame_current=63
-- 原因：BK63N 系列下所有产品 breaking 永远=N，frame_current 永远=63（型号字面量锁死）
UPDATE model_template
SET template_struct = JSON_SET(
        template_struct,
        '$.segments',
        JSON_ARRAY(
            JSON_OBJECT('name', 'series',         'value', 'BK63N'),
            JSON_OBJECT('name', 'breaking',       'value', 'N'),
            JSON_OBJECT('name', 'frame_current',  'value', '63'),
            JSON_OBJECT('name', 'pole',           'table', '_POLE_NUM',         'groupName', 'pole'),
            JSON_OBJECT('name', 'trip_curve',     'table', '_TRIP_CURVE_ABCD',  'groupName', 'curve'),
            JSON_OBJECT('name', 'current',        'table', '_CURRENT_AMP',     'groupName', 'current', 'unit', 'A')
        )
    ),
    updated_at = CURRENT_TIMESTAMP(3)
WHERE template_code = 'wandao_BK63N_basic';

SELECT '== verify ==' AS info;
SELECT JSON_PRETTY(template_struct) FROM model_template WHERE template_code='wandao_BK63N_basic'\G
