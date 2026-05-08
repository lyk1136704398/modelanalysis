-- ===============================================================
-- 诊断：检查 model_template.source_cluster_id 被错挂的情况
--   背景：template_signature='MSA C003' 等不含 jobCode，跨 job 会重名，
--   上一次 fix SQL 的 JOIN 会把模板挂到错误 job 的同名簇（品牌/系列不一致）。
-- ===============================================================

-- 1) 多少 draft/active 模板挂到了 brand 不一致的簇？（这些就是被错挂的）
SELECT
    t.id              AS template_id,
    t.template_code,
    t.template_signature,
    t.brand_code      AS tpl_brand,
    t.series_code     AS tpl_series,
    t.source_cluster_id,
    cr.cluster_id     AS cluster_biz_id,
    cr.job_code,
    cr.brand_majority AS cr_brand,
    cr.series_majority AS cr_series,
    cr.size           AS cr_sample_size
FROM model_template t
JOIN cluster_record cr ON t.source_cluster_id = cr.id
WHERE t.deleted = 0
  AND t.source = 'msa'
  AND (
        LOWER(IFNULL(cr.brand_majority, '')) <> LOWER(IFNULL(t.brand_code, ''))
     OR LOWER(IFNULL(cr.series_majority, '')) <> LOWER(IFNULL(t.series_code, ''))
  )
ORDER BY t.id;

-- 2) 同一 template_signature 在 cluster_record 里有几份（> 1 说明跨 job 重名）
SELECT
    t.template_signature,
    COUNT(*) AS candidate_clusters
FROM model_template t
JOIN cluster_record cr ON t.template_signature = CONCAT('MSA ', cr.cluster_id)
WHERE t.deleted = 0 AND t.source = 'msa'
GROUP BY t.template_signature
HAVING COUNT(*) > 1
ORDER BY candidate_clusters DESC;
