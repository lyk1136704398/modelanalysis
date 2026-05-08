SET NAMES utf8mb4;

-- 把 Top-21 (Tier 1+2) 未覆盖系列的全部金标导出（model_code + goldSlots + brand_hint）
SELECT series_label, brand_hint, model_code, gold_slots_json
FROM gold_dataset
WHERE parse_status='failed'
  AND series_label IN (
    'S200','5SY6','C9','CDB6i','RMC3-63','NBH-63','C65-DC','C65',
    '5SN6','BB1-63','MB1Q-63','TGB1N-63','NDB2-63','HSM8-63','NXB-63','CH3N-63',
    'DZ47-60','C120','MB2-63','NB1Z-63','BB2A-63'
  )
ORDER BY series_label, row_no;
