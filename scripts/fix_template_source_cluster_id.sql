-- ===============================================================
-- 一次性修复：把 W3 之前已入库的 draft 模板回填 source_cluster_id
--
-- 背景：之前 InductionService.insertDraftTemplate() 没有 setSourceClusterId(...)，
-- 导致 model_template.source_cluster_id 为 NULL，
-- AdminTemplateController.samples() 接口拿不到簇内样本，前端审核抽屉样本表为空。
--
-- 关联键：model_template.template_signature 形如 "MSA <clusterId>"，
-- 与 cluster_record.cluster_id 一一对应。
--
-- 用法（MySQL）：
--   USE modelanalysis;
--   SOURCE scripts/fix_template_source_cluster_id.sql;
-- ===============================================================

-- 先预览将要修复多少条
SELECT
    t.id  AS template_id,
    t.template_code,
    t.template_signature,
    cr.id AS cluster_pk,
    cr.cluster_id
FROM model_template t
JOIN cluster_record cr
  ON t.template_signature = CONCAT('MSA ', cr.cluster_id)
WHERE t.deleted = 0
  AND t.source_cluster_id IS NULL
ORDER BY t.id;

-- 执行修复
UPDATE model_template t
JOIN cluster_record cr
  ON t.template_signature = CONCAT('MSA ', cr.cluster_id)
SET t.source_cluster_id = cr.id,
    t.updated_at = NOW()
WHERE t.deleted = 0
  AND t.source_cluster_id IS NULL;

-- 校验
SELECT COUNT(*) AS still_missing
FROM model_template
WHERE deleted = 0
  AND source = 'msa'
  AND source_cluster_id IS NULL;
