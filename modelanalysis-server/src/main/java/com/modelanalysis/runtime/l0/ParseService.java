package com.modelanalysis.runtime.l0;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.domain.dto.parse.NormalizeTrace;
import com.modelanalysis.domain.dto.parse.ParseRequest;
import com.modelanalysis.domain.dto.parse.ParseResponse;
import com.modelanalysis.domain.dto.parse.Segment;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.domain.entity.GoldDataset;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.domain.entity.ParseRequestLog;
import com.modelanalysis.domain.entity.ParseStepLog;
import com.modelanalysis.mapper.GoldDatasetMapper;
import com.modelanalysis.mapper.ParseRequestLogMapper;
import com.modelanalysis.mapper.ParseStepLogMapper;
import com.modelanalysis.runtime.fallback.LlmFallbackService;
import com.modelanalysis.runtime.l1.NormalizeContext;
import com.modelanalysis.runtime.l1.NormalizePipeline;
import com.modelanalysis.runtime.l1.NormalizeResult;
import com.modelanalysis.runtime.l2.KeywordRecall;
import com.modelanalysis.runtime.l3.SegmentParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * L0 解析门面：串联 L1（规范化）→ L2（W2 简易召回）→ L3（段位解析）→ 日志落库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ParseService {

    private final NormalizePipeline normalizePipeline;
    private final KeywordRecall keywordRecall;
    private final SegmentParser segmentParser;
    private final LlmFallbackService llmFallbackService;
    private final ParseRequestLogMapper requestLogMapper;
    private final ParseStepLogMapper stepLogMapper;
    private final GoldDatasetMapper goldDatasetMapper;
    private final ObjectMapper mapper = new ObjectMapper();

    public ParseResponse parse(ParseRequest req, String clientIp) {
        long t0 = System.currentTimeMillis();
        String traceId = MDC.get(Result.TRACE_ID_KEY);

        // L1
        NormalizeResult norm = normalizePipeline.run(NormalizeContext.builder()
                .raw(req.getRaw())
                .hintBrand(req.getHintBrand())
                .hintSeries(req.getHintSeries())
                .trace(Boolean.TRUE.equals(req.getTrace()))
                .build());

        // L2 (W2 简化版)
        ModelTemplate template = keywordRecall.match(norm.getNormalized(), req.getHintBrand(), req.getHintSeries());
        if (template == null) {
            // W7：尝试 LLM 兜底
            ParseResponse llmResp = tryLlmFallback(traceId, req, norm, "l2_no_template", t0, clientIp);
            if (llmResp != null) return llmResp;

            ParseResponse fail = ParseResponse.builder()
                    .raw(req.getRaw())
                    .normalized(norm.getNormalized())
                    .channel("dict")
                    .traces(Boolean.TRUE.equals(req.getTrace()) ? norm.getTraces() : null)
                    .totalMs((int) (System.currentTimeMillis() - t0))
                    .build();
            asyncLog(traceId, req, norm, null, fail, ErrorCode.PARSE_NO_TEMPLATE.getCode(),
                    ErrorCode.PARSE_NO_TEMPLATE.getMessage(), "dict", clientIp);
            throw new BizException(ErrorCode.PARSE_NO_TEMPLATE,
                    "no template matched normalized='" + norm.getNormalized() + "'");
        }

        // L3
        SegmentParser.Result l3 = segmentParser.parse(template, norm.getNormalized());
        if (!l3.isMatched()) {
            String detail = l3.getError() != null ? l3.getError() : "regex not match";

            // W7：L3 不命中也走 LLM 兜底
            ParseResponse llmResp = tryLlmFallback(traceId, req, norm, "l3_regex_no_match:" + detail, t0, clientIp);
            if (llmResp != null) return llmResp;

            asyncLog(traceId, req, norm, template, null, ErrorCode.PARSE_NO_TEMPLATE.getCode(), detail, "dict", clientIp);
            throw new BizException(ErrorCode.PARSE_NO_TEMPLATE,
                    "template " + template.getTemplateCode() + " regex did not match: " + detail);
        }

        // partial 模式：必填段缺失
        if (l3.getMissingSlots() != null && !l3.getMissingSlots().isEmpty()) {
            ParseResponse partial = ParseResponse.builder()
                    .raw(req.getRaw())
                    .normalized(norm.getNormalized())
                    .templateId(template.getId())
                    .templateCode(template.getTemplateCode())
                    .brandCode(template.getBrandCode())
                    .seriesCode(template.getSeriesCode())
                    .deviceTypeCode(template.getDeviceTypeCode())
                    .channel("dict")
                    .segments(l3.getSegments())
                    .missingSlots(l3.getMissingSlots())
                    .suggestedQuestions(buildQuestions(l3.getMissingSlots()))
                    .traces(Boolean.TRUE.equals(req.getTrace()) ? norm.getTraces() : null)
                    .totalMs((int) (System.currentTimeMillis() - t0))
                    .goldReference(lookupGoldReference(req.getRaw()))
                    .build();
            asyncLog(traceId, req, norm, template, partial, ErrorCode.PARSE_PARTIAL_MISSING.getCode(),
                    "missing: " + l3.getMissingSlots(), "dict", clientIp);
            return partial;
        }

        ParseResponse resp = ParseResponse.builder()
                .raw(req.getRaw())
                .normalized(norm.getNormalized())
                .templateId(template.getId())
                .templateCode(template.getTemplateCode())
                .brandCode(template.getBrandCode())
                .seriesCode(template.getSeriesCode())
                .deviceTypeCode(template.getDeviceTypeCode())
                .channel("dict")
                .segments(l3.getSegments())
                .traces(Boolean.TRUE.equals(req.getTrace()) ? norm.getTraces() : null)
                .totalMs((int) (System.currentTimeMillis() - t0))
                .goldReference(lookupGoldReference(req.getRaw()))
                .build();
        asyncLog(traceId, req, norm, template, resp, 0, "ok", "dict", clientIp);
        return resp;
    }

    /**
     * 调用 LLM 兜底；成功返回 channel=llm 的 {@link ParseResponse}，失败返回 null（让调用方继续走原 fail 流程）。
     */
    private ParseResponse tryLlmFallback(String traceId, ParseRequest req, NormalizeResult norm,
                                         String reason, long t0, String clientIp) {
        try {
            LlmFallbackService.FallbackResult fr = llmFallbackService.fallback(
                    LlmFallbackService.FallbackInput.builder()
                            .raw(req.getRaw())
                            .normalized(norm.getNormalized())
                            .hintBrand(req.getHintBrand())
                            .hintSeries(req.getHintSeries())
                            .failureReason(reason)
                            .traceId(traceId)
                            .build());

            if (fr.isSuccess()) {
                ParseResponse llm = ParseResponse.builder()
                        .raw(req.getRaw())
                        .normalized(norm.getNormalized())
                        .brandCode(fr.getBrand())
                        .seriesCode(fr.getSeries())
                        .deviceTypeCode(fr.getDeviceType())
                        .channel("llm")
                        .segments(fr.getSegments())
                        .traces(Boolean.TRUE.equals(req.getTrace()) ? norm.getTraces() : null)
                        .totalMs((int) (System.currentTimeMillis() - t0))
                        .goldReference(lookupGoldReference(req.getRaw()))
                        .build();
                asyncLog(traceId, req, norm, null, llm, 0,
                        "llm_fallback_ok confidence=" + fr.getConfidence(), "llm", clientIp);
                log.info("[ParseService] LLM fallback success raw='{}' confidence={} reason={}",
                        req.getRaw(), fr.getConfidence(), reason);
                return llm;
            }
            if (fr.isAskUser() && fr.getQuestion() != null && !fr.getQuestion().isBlank()) {
                ParseResponse partial = ParseResponse.builder()
                        .raw(req.getRaw())
                        .normalized(norm.getNormalized())
                        .brandCode(fr.getBrand())
                        .seriesCode(fr.getSeries())
                        .deviceTypeCode(fr.getDeviceType())
                        .channel("llm")
                        .segments(fr.getSegments())
                        .suggestedQuestions(List.of(fr.getQuestion()))
                        .traces(Boolean.TRUE.equals(req.getTrace()) ? norm.getTraces() : null)
                        .totalMs((int) (System.currentTimeMillis() - t0))
                        .goldReference(lookupGoldReference(req.getRaw()))
                        .build();
                asyncLog(traceId, req, norm, null, partial, ErrorCode.PARSE_PARTIAL_MISSING.getCode(),
                        "llm_ask_user: " + fr.getQuestion(), "llm", clientIp);
                log.info("[ParseService] LLM fallback ask_user raw='{}' question='{}'",
                        req.getRaw(), fr.getQuestion());
                return partial;
            }
            // DISABLED / UNKNOWN / fail：返回 null，调用方继续抛错
            log.info("[ParseService] LLM fallback miss raw='{}' action={} reason={}",
                    req.getRaw(), fr.getAction(), reason);
            return null;
        } catch (Exception ex) {
            log.warn("[ParseService] LLM fallback unexpected error raw='{}': {}", req.getRaw(), ex.getMessage());
            return null;
        }
    }

    private List<String> buildQuestions(List<String> missing) {
        if (missing == null) return List.of();
        return missing.stream().map(name -> "请补充字段：" + name).collect(Collectors.toList());
    }

    /**
     * 如果 {@code raw} 在金标数据集中存在，返回平坦化的金标参考 map；
     * 否则返回 null。主要用于 LLM 兜底路径的可视化校验。
     */
    private Map<String, Object> lookupGoldReference(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            GoldDataset g = goldDatasetMapper.selectOne(new LambdaQueryWrapper<GoldDataset>()
                    .eq(GoldDataset::getModelCode, raw.trim())
                    .last("LIMIT 1"));
            if (g == null) return null;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", g.getId());
            out.put("rowNo", g.getRowNo());
            out.put("sourceFile", g.getSourceFile());
            out.put("brandHint", g.getBrandHint());
            out.put("parseStatus", g.getParseStatus());

            Map<String, String> slots = new LinkedHashMap<>();
            putIfNotBlank(slots, "series", g.getSeriesLabel());
            putIfNotBlank(slots, "breaking", g.getBreakingLabel());
            putIfNotBlank(slots, "frame_current", g.getFrameCurrentLabel());
            putIfNotBlank(slots, "pole", g.getPolesLabel());
            putIfNotBlank(slots, "current", g.getCurrentLabel());
            putIfNotBlank(slots, "voltage", g.getVoltageLabel());
            putIfNotBlank(slots, "curve", g.getCurveLabel());
            putIfNotBlank(slots, "rcd_poles", g.getRcdPolesLabel());
            out.put("slots", slots);
            return out;
        } catch (Exception ex) {
            log.warn("[ParseService] lookup gold reference failed raw='{}': {}", raw, ex.getMessage());
            return null;
        }
    }

    private static void putIfNotBlank(Map<String, String> m, String k, String v) {
        if (v != null && !v.isBlank()) m.put(k, v);
    }

    @Async
    void asyncLog(String traceId, ParseRequest req, NormalizeResult norm, ModelTemplate template,
                  ParseResponse resp, int code, String msg, String channel, String clientIp) {
        try {
            ParseRequestLog rec = new ParseRequestLog();
            rec.setTraceId(traceId);
            rec.setRaw(req.getRaw());
            rec.setNormalized(norm == null ? null : norm.getNormalized());
            if (template != null) {
                rec.setTemplateId(template.getId());
                rec.setTemplateCode(template.getTemplateCode());
            }
            rec.setResultCode(code);
            rec.setResultMessage(msg);
            rec.setChannel(channel == null ? "dict" : channel);
            rec.setTotalMs(resp == null ? null : resp.getTotalMs());
            rec.setClientIp(clientIp);
            rec.setCreatedAt(LocalDateTime.now());
            try {
                if (resp != null && resp.getSegments() != null) {
                    rec.setSegmentsJson(mapper.writeValueAsString(resp.getSegments()));
                }
            } catch (Exception ignore) {
                /* */
            }
            requestLogMapper.insert(rec);

            if (norm != null && norm.getTraces() != null) {
                List<ParseStepLog> steps = new ArrayList<>(norm.getTraces().size());
                for (NormalizeTrace tr : norm.getTraces()) {
                    ParseStepLog sl = new ParseStepLog();
                    sl.setTraceId(traceId);
                    sl.setStep("L1." + tr.getPhase());
                    sl.setBeforeText(tr.getBefore());
                    sl.setAfterText(tr.getAfter());
                    try {
                        sl.setHitRules(mapper.writeValueAsString(tr.getHitRules()));
                    } catch (Exception ignore) {
                        /* */
                    }
                    sl.setCostMs(tr.getCostMs() == null ? null : tr.getCostMs().intValue());
                    sl.setCreatedAt(LocalDateTime.now());
                    steps.add(sl);
                }
                for (ParseStepLog s : steps) {
                    stepLogMapper.insert(s);
                }
            }
        } catch (Exception ex) {
            log.warn("[ParseService] async log failed: {}", ex.getMessage());
        }
    }
}
