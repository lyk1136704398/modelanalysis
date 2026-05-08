package com.modelanalysis.runtime.induction;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.domain.entity.ClusterRecord;
import com.modelanalysis.domain.entity.GoldDataset;
import com.modelanalysis.domain.entity.InductionJob;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.mapper.ClusterRecordMapper;
import com.modelanalysis.mapper.GoldDatasetMapper;
import com.modelanalysis.mapper.InductionJobMapper;
import com.modelanalysis.mapper.ModelTemplateMapper;
import com.modelanalysis.runtime.l1.NormalizeContext;
import com.modelanalysis.runtime.l1.NormalizePipeline;
import com.modelanalysis.runtime.l1.NormalizeResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * W3 自动建模管道编排：S1 聚类 → S3 模板归纳 → 写入 cluster_record + model_template(draft) + induction_job。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InductionService {

    private final GoldDatasetMapper goldMapper;
    private final ClusterRecordMapper clusterMapper;
    private final InductionJobMapper jobMapper;
    private final ModelTemplateMapper templateMapper;
    private final ClusterEngine clusterEngine;
    private final TemplateInductor inductor;
    private final NormalizePipeline normalizePipeline;
    private final ObjectMapper json = new ObjectMapper().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /**
     * 进程内并发锁：W3 聚合任务很重，同一节点不允许并发多个，避免同批金标被多次重复建模
     * 产生一堆重复 draft 模板。跨节点再加 DB 层 running 检查（见 {@link #run}）。
     */
    private final AtomicBoolean running = new AtomicBoolean(false);

    /**
     * 一键跑：拉全量金标 → 聚类 → 模板归纳 → 落盘。
     *
     * @param onlyFailed true=只对未通过的金标行跑（更聚焦还没建模板的部分）
     * @param dryRun     true=不落盘（只产报告，便于先看效果）
     */
    @Transactional
    public RunReport run(boolean onlyFailed, boolean dryRun, String triggeredBy) {
        // ===== 并发保护 1：进程内 CAS 锁 =====
        if (!running.compareAndSet(false, true)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "已有一次 W3 自动建模任务正在进行，请等待其完成后再试");
        }
        try {
            // ===== 并发保护 2：DB 层 running 检查（跨节点） =====
            if (!dryRun) {
                Long runningInDb = jobMapper.selectCount(new LambdaQueryWrapper<InductionJob>()
                        .eq(InductionJob::getStatus, "running"));
                if (runningInDb != null && runningInDb > 0) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "另一节点正在执行 W3 自动建模（DB 中存在 status=running 作业），请稍后再试");
                }
            }
            return doRun(onlyFailed, dryRun, triggeredBy);
        } finally {
            running.set(false);
        }
    }

    /** 是否正在运行（供前端 GET 查询显示按钮 loading 状态）。 */
    public boolean isRunning() {
        return running.get();
    }

    private RunReport doRun(boolean onlyFailed, boolean dryRun, String triggeredBy) {
        long t0 = System.currentTimeMillis();
        String jobCode = "ind-" + UUID.randomUUID().toString().substring(0, 8);

        // 1) 创建 job 记录
        InductionJob job = new InductionJob();
        job.setJobCode(jobCode);
        job.setStage("s1+s3");
        job.setStatus("running");
        job.setTriggeredBy(triggeredBy);
        job.setStartedAt(LocalDateTime.now());
        job.setProgress(0);
        try {
            job.setParams(json.writeValueAsString(Map.of("onlyFailed", onlyFailed, "dryRun", dryRun)));
        } catch (Exception ignore) { /* */ }
        if (!dryRun) jobMapper.insert(job);

        try {
            // 2) 拉数据
            LambdaQueryWrapper<GoldDataset> q = new LambdaQueryWrapper<>();
            if (onlyFailed) {
                q.in(GoldDataset::getParseStatus, List.of("failed", "mismatch", "pending"));
            }
            List<GoldDataset> rows = goldMapper.selectList(q);
            job.setTotal(rows.size());
            log.info("[Induction {}] data loaded: {} rows (onlyFailed={})", jobCode, rows.size(), onlyFailed);

            // 2.5) 用与 ParseService 相同的 NormalizePipeline 把 modelCode 替换为 normalized 版本。
            //      这样 W3 学到的正则与运行时 ParseService 看到的字符串对齐，
            //      避免 raw 含 "(R)"/特殊符号但 normalize 后被去掉导致正则永远无法命中。
            int normalized = 0;
            for (GoldDataset row : rows) {
                if (row.getModelCode() == null || row.getModelCode().isBlank()) continue;
                try {
                    NormalizeResult nr = normalizePipeline.run(NormalizeContext.builder()
                            .raw(row.getModelCode())
                            .hintBrand(row.getBrandHint())
                            .hintSeries(row.getSeriesLabel())
                            .trace(false)
                            .build());
                    if (nr.getNormalized() != null && !nr.getNormalized().isBlank()
                            && !nr.getNormalized().equals(row.getModelCode())) {
                        row.setModelCode(nr.getNormalized());
                        normalized++;
                    }
                } catch (Exception ignore) { /* 单条失败不影响整体 */ }
            }
            if (normalized > 0) {
                log.info("[Induction {}] normalized {} raw model_codes to align with ParseService", jobCode, normalized);
            }

            // 3) S1 聚类
            List<ClusterView> clusters = clusterEngine.cluster(rows);
            log.info("[Induction {}] S1 done: {} clusters", jobCode, clusters.size());

            // 4) 持久化 cluster_record（只持久化 size>=2 的）；同时记录业务 ID -> DB PK 的映射，
            //    供 5) 给 draft 模板回填 source_cluster_id 用，模板审核抽屉才能反查到簇内样本。
            int persistedClusters = 0;
            Map<String, Long> clusterIdToPk = new LinkedHashMap<>();
            if (!dryRun) {
                for (ClusterView c : clusters) {
                    if (c.getSize() < 2) continue;
                    ClusterRecord cr = new ClusterRecord();
                    cr.setJobCode(jobCode);
                    cr.setClusterId(c.getClusterId());
                    cr.setSignature(c.getSignature());
                    cr.setSize(c.getSize());
                    cr.setBrandMajority(c.getBrandMajority());
                    cr.setSeriesMajority(c.getSeriesMajority());
                    cr.setDeviceMajority("mcb");
                    cr.setCentroidText(c.getCentroidText());
                    try {
                        cr.setSampleIds(json.writeValueAsString(c.getSampleIds()));
                        cr.setMetrics(json.writeValueAsString(Map.of(
                                "slotKeys", c.getSlotKeysMajority(),
                                "rawSamplesPreview", c.getRawSamples().stream().limit(5).toList())));
                    } catch (Exception ignore) { /* */ }
                    cr.setCreatedAt(LocalDateTime.now());
                    clusterMapper.insert(cr);
                    if (cr.getId() != null) {
                        clusterIdToPk.put(c.getClusterId(), cr.getId());
                    }
                    persistedClusters++;
                }
            }

            // 5) S3 模板归纳
            List<TemplateCandidate> candidates = new ArrayList<>();
            int draftedCount = 0;
            int alreadyExistsCount = 0;
            for (ClusterView c : clusters) {
                for (TemplateCandidate cand : inductor.induce(c)) {
                    // brand 缺失时用 series 兜底（gold_dataset 里很多长尾小品牌只填了 series_label）
                    if (cand.getBrandCode() == null || cand.getBrandCode().isBlank()) {
                        if (cand.getSeriesCode() != null && !cand.getSeriesCode().isBlank()) {
                            cand.setBrandCode(cand.getSeriesCode().toLowerCase().replaceAll("[^a-z0-9]+", "_"));
                        }
                    }
                    cand.setTemplateCode(buildTemplateCode(cand, jobCode));
                    candidates.add(cand);
                }
            }
            for (TemplateCandidate cand : candidates) {
                if (cand.getSkipReason() != null) continue;
                if (cand.getRegex() == null) continue;
                if (cand.getConfidence() < TemplateInductor.MIN_CONFIDENCE) continue;
                if (templateExists(cand.getTemplateCode())) {
                    cand.setSkipReason("template_code_exists");
                    alreadyExistsCount++;
                    continue;
                }
                if (!dryRun) {
                    Long clusterPk = clusterIdToPk.get(cand.getClusterId());
                    insertDraftTemplate(cand, clusterPk, jobCode);
                    cand.setDrafted(true);
                    draftedCount++;
                }
            }

            // 6) 报告
            Map<String, Integer> histogram = new LinkedHashMap<>();
            histogram.put("conf_1.0", 0);
            histogram.put("conf_0.8_to_1.0", 0);
            histogram.put("conf_0.6_to_0.8", 0);
            histogram.put("conf_0.4_to_0.6", 0);
            histogram.put("conf_below_0.4", 0);
            for (TemplateCandidate c : candidates) {
                if (c.getRegex() == null) continue;
                double cf = c.getConfidence();
                String key = cf >= 0.999 ? "conf_1.0"
                        : cf >= 0.8 ? "conf_0.8_to_1.0"
                        : cf >= 0.6 ? "conf_0.6_to_0.8"
                        : cf >= 0.4 ? "conf_0.4_to_0.6"
                        : "conf_below_0.4";
                histogram.merge(key, 1, Integer::sum);
            }
            RunReport report = RunReport.builder()
                    .jobCode(jobCode)
                    .totalRows(rows.size())
                    .clustersFound(clusters.size())
                    .clustersPersisted(persistedClusters)
                    .candidatesGenerated((int) candidates.stream().filter(c -> c.getRegex() != null).count())
                    .candidatesDrafted(draftedCount)
                    .candidatesSkipped(alreadyExistsCount)
                    .confidenceHistogram(histogram)
                    .topCandidates(candidates.stream()
                            .filter(c -> c.getRegex() != null && c.getConfidence() >= TemplateInductor.MIN_CONFIDENCE)
                            .sorted((a, b) -> Double.compare(b.getConfidence(), a.getConfidence()))
                            .limit(50)
                            .collect(Collectors.toList()))
                    .costMs(System.currentTimeMillis() - t0)
                    .build();

            if (!dryRun) {
                job.setStatus("success");
                job.setProcessed(rows.size());
                job.setProgress(100);
                job.setFinishedAt(LocalDateTime.now());
                try {
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("clustersFound", report.getClustersFound());
                    r.put("clustersPersisted", report.getClustersPersisted());
                    r.put("candidatesGenerated", report.getCandidatesGenerated());
                    r.put("candidatesDrafted", report.getCandidatesDrafted());
                    r.put("candidatesSkipped", report.getCandidatesSkipped());
                    r.put("costMs", report.getCostMs());
                    job.setReportJson(json.writeValueAsString(r));
                } catch (Exception ignore) { /* */ }
                jobMapper.updateById(job);
            }

            log.info("[Induction {}] done: clusters={}, candidates={}, drafted={}, costMs={}",
                    jobCode, clusters.size(), candidates.size(), draftedCount, System.currentTimeMillis() - t0);
            return report;
        } catch (Exception ex) {
            log.error("[Induction {}] failed", jobCode, ex);
            if (!dryRun) {
                job.setStatus("failed");
                job.setErrMessage(ex.getMessage());
                job.setFinishedAt(LocalDateTime.now());
                jobMapper.updateById(job);
            }
            throw ex;
        }
    }

    // ---------- helpers ----------

    private String buildTemplateCode(TemplateCandidate cand, String jobCode) {
        String safeBrand = (cand.getBrandCode() == null ? "x" : cand.getBrandCode()).toLowerCase().replaceAll("[^a-z0-9]+", "_");
        String safeSeries = (cand.getSeriesCode() == null ? "x" : cand.getSeriesCode()).toLowerCase().replaceAll("[^a-z0-9]+", "_");
        return safeBrand + "_" + safeSeries + "_msa_" + cand.getClusterId().replaceAll("[^A-Za-z0-9]+", "");
    }

    /** 为常见字段名映射到 slot_lookup 物理表名。返回 null 表示不指定 table，由 SegmentParser 直接用 raw 作 value。 */
    private static String lookupTableFor(String slotName) {
        if (slotName == null) return null;
        switch (slotName.toLowerCase()) {
            case "pole":
            case "pole_num":
                return "_POLE_NUM";
            case "current":
                return "_CURRENT_AMP";
            case "trip_curve":
            case "curve":
                return "_TRIP_CURVE_ABCD";
            default:
                return null;
        }
    }

    private boolean templateExists(String code) {
        if (code == null) return false;
        LambdaQueryWrapper<ModelTemplate> q = new LambdaQueryWrapper<>();
        q.eq(ModelTemplate::getTemplateCode, code).eq(ModelTemplate::getDeleted, 0);
        return templateMapper.selectCount(q) > 0;
    }

    private void insertDraftTemplate(TemplateCandidate cand, Long sourceClusterPk, String jobCode) {
        ModelTemplate t = new ModelTemplate();
        t.setTemplateCode(cand.getTemplateCode());
        t.setBrandCode(cand.getBrandCode());
        t.setSeriesCode(cand.getSeriesCode());
        t.setDeviceTypeCode(cand.getDeviceTypeCode());
        // 签名包含 jobCode 以便跨 job 去重（历史版本只含 clusterId，跨 job 重名导致误挂簇）
        t.setTemplateSignature("MSA " + jobCode + "/" + cand.getClusterId());
        t.setSourceClusterId(sourceClusterPk);

        // template_struct = {regex, segments}
        try {
            Map<String, Object> struct = new LinkedHashMap<>();
            struct.put("regex", cand.getRegex());
            List<Map<String, Object>> segs = new ArrayList<>();
            // 字面量段位
            cand.getLiterals().forEach((name, value) -> {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("name", name);
                s.put("value", value);
                segs.add(s);
            });
            // group 段位 — 对常见字段名自动附加 lookup table（如 pole→_POLE_NUM 把 "3" 标准化为 "3P"）
            //              phantom group（算法占位，无金标）不写入 segments
            for (TemplateCandidate.GroupSlot g : cand.getGroupSlots()) {
                if (g.isPhantom()) continue;
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("name", g.getName());
                s.put("groupName", g.getName());
                String table = lookupTableFor(g.getName());
                if (table != null) s.put("table", table);
                if ("current".equalsIgnoreCase(g.getName())) s.put("unit", "A");
                segs.add(s);
            }
            struct.put("segments", segs);
            t.setTemplateStruct(json.writeValueAsString(struct));

            // required_slots = group + literal 字段名（phantom 不算字段）
            List<String> required = new ArrayList<>();
            cand.getLiterals().keySet().forEach(required::add);
            cand.getGroupSlots().forEach(g -> { if (!g.isPhantom()) required.add(g.getName()); });
            t.setRequiredSlots(json.writeValueAsString(required));

            t.setExampleInputs(json.writeValueAsString(List.of(cand.getCentroidText())));
        } catch (Exception ex) {
            log.warn("[Induction] write struct failed for {}: {}", cand.getTemplateCode(), ex.getMessage());
            return;
        }

        t.setStatus("draft");
        t.setGrayRatio(BigDecimal.ZERO);
        t.setSource("msa");
        t.setSupport(cand.getClusterSize());
        t.setConfidence(BigDecimal.valueOf(cand.getConfidence()).setScale(3, java.math.RoundingMode.HALF_UP));
        t.setRemark(String.format("auto-generated by W3 induction; cluster=%s; validated=%d/%d",
                cand.getClusterId(), cand.getValidatedCount(), cand.getClusterSize()));
        t.setCreatedBy("induction");
        templateMapper.insert(t);
    }

    @lombok.Data
    @lombok.Builder
    public static class RunReport {
        private String jobCode;
        private int totalRows;
        private int clustersFound;
        private int clustersPersisted;
        private int candidatesGenerated;
        private int candidatesDrafted;
        private int candidatesSkipped;
        /** 候选 confidence 分布：1.0 / 0.8-1.0 / 0.6-0.8 / 0.4-0.6 / <0.4 */
        private Map<String, Integer> confidenceHistogram;
        private List<TemplateCandidate> topCandidates;
        private long costMs;
    }
}
