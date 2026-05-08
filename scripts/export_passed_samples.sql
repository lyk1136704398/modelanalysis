SET NAMES utf8mb4;

-- 把全部 parse_status='parsed' 的金标行导出成单个 JSON 数组。
-- 设计上不固定系列白名单：未来跑批新通过的系列会自动并入。
SELECT JSON_PRETTY(
    JSON_ARRAYAGG(
        JSON_OBJECT(
            'rowNo',        row_no,
            'modelCode',    model_code,
            'materialName', material_name,
            'brandHint',    brand_hint,
            'seriesLabel',  series_label,
            'goldSlots',    CAST(gold_slots_json AS JSON)
        )
    )
) AS payload
FROM (
    SELECT * FROM gold_dataset
    WHERE parse_status = 'parsed'
    ORDER BY series_label, row_no
) AS sorted;
