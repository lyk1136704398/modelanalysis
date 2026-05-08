package com.modelanalysis.runtime.fallback;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.config.LlmProperties;
import com.modelanalysis.domain.dto.parse.Segment;
import com.modelanalysis.domain.entity.LlmCallLog;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.domain.entity.OutlierRecord;
import com.modelanalysis.llm.LlmClient;
import com.modelanalysis.llm.LlmException;
import com.modelanalysis.llm.LlmRequest;
import com.modelanalysis.llm.LlmResponse;
import com.modelanalysis.mapper.LlmCallLogMapper;
import com.modelanalysis.mapper.OutlierRecordMapper;
import com.modelanalysis.runtime.l2.TemplateRegistry;
import com.modelanalysis.runtime.l3.TemplateStruct;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * W7 · L2 通道 D —— LLM 兜底解析服务。
 *
 * <p>当字典 / 关键字 / 向量召回均失败（或 L3 正则不命中），由 {@link com.modelanalysis.runtime.l0.ParseService}
 * 调用本服务，把原始/归一化字符串 + 候选模板片段送给 Qwen，约束输出 JSON 后再投射成
 * {@link Segment} 列表返回。</p>
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>提供 <b>候选模板上下文</b>（按 brand/series hint 过滤后取头部 N 条），帮助 LLM 学习字段语义；</li>
 *   <li>使用 <b>JSON Schema</b> 强约束输出结构（{@code action / brand / series / segments / confidence}）；</li>
 *   <li>每次调用 <b>同步落 llm_call_log</b>（亦支持异步），便于成本核算与故障回放；</li>
 *   <li>识别失败（{@code action=unknown} 或 {@code confidence < threshold}）时按配置写 outlier_record。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmFallbackService {

    private static final String PURPOSE = "fallback_parse";

    private final LlmClient llmClient;
    private final LlmProperties props;
    private final TemplateRegistry templateRegistry;
    private final LlmCallLogMapper llmCallLogMapper;
    private final OutlierRecordMapper outlierRecordMapper;
    private final ObjectMapper json = new ObjectMapper();

    // ============================ public API ============================

    /**
     * 兜底入口。若配置 {@code modelanalysis.llm.fallback.enabled=false} 或缺 api-key，
     * 直接返回 {@code disabled} 状态的结果，调用方应回到原有抛错路径。
     */
    public FallbackResult fallback(FallbackInput input) {
        if (!props.getFallback().isEnabled()) {
            return FallbackResult.builder()
                    .action(Action.DISABLED)
                    .errMessage("llm fallback disabled by config")
                    .build();
        }
        if (props.getApiKey() == null || props.getApiKey().isBlank()) {
            log.warn("[LlmFallback] api-key missing, skip; raw='{}'", input.getRaw());
            return FallbackResult.builder()
                    .action(Action.DISABLED)
                    .errMessage("llm api-key missing")
                    .build();
        }

        long t0 = System.currentTimeMillis();
        List<ModelTemplate> candidates = pickCandidateTemplates(
                input.getHintBrand(), input.getHintSeries(),
                props.getFallback().getMaxCandidateTemplates());

        String system = buildSystemPrompt();
        String user = buildUserPrompt(input, candidates);
        String schema = buildJsonSchema();

        LlmRequest req = LlmRequest.builder()
                .system(system)
                .user(user)
                .jsonSchema(schema)
                .purpose(PURPOSE)
                .traceId(input.getTraceId())
                .temperature(0.0)
                .build();

        LlmResponse resp;
        String errCode = null;
        String errMessage = null;
        String status = "ok";
        try {
            resp = llmClient.call(req);
        } catch (LlmException ex) {
            errCode = "llm_error";
            errMessage = ex.getMessage();
            status = "fail";
            resp = null;
            log.warn("[LlmFallback] call failed for raw='{}': {}", input.getRaw(), ex.getMessage());
        } catch (Exception ex) {
            errCode = "unexpected";
            errMessage = ex.getMessage();
            status = "fail";
            resp = null;
            log.error("[LlmFallback] unexpected error for raw='{}'", input.getRaw(), ex);
        }

        LlmCallLog callLog = recordCallLog(input, system, user, resp, status, errCode, errMessage);

        if (resp == null) {
            FallbackResult fr = FallbackResult.builder()
                    .action(Action.UNKNOWN)
                    .errMessage(errMessage == null ? "llm call failed" : errMessage)
                    .llmCallLogId(callLog == null ? null : callLog.getId())
                    .totalMs((int) (System.currentTimeMillis() - t0))
                    .build();
            recordOutlier(input, fr);
            return fr;
        }

        FallbackResult parsed = parseLlmResponse(resp, input);
        parsed.setLlmCallLogId(callLog == null ? null : callLog.getId());
        parsed.setLlmLatencyMs(resp.getLatencyMs());
        parsed.setLlmRawText(resp.getRawText());
        parsed.setTotalMs((int) (System.currentTimeMillis() - t0));

        if (parsed.getAction() != Action.SUCCESS) {
            recordOutlier(input, parsed);
        }
        return parsed;
    }

    // ============================ prompt / schema ============================

    private String buildSystemPrompt() {
        return """
                你是一名工业电气产品（断路器、接触器、继电器、PLC 等）型号解析助手。
                给定客户输入的产品型号字符串、归一化结果、品牌/系列提示，以及若干候选模板的字段集合，
                请抽取出标准化字段（brand、series、device_type、breaking、curve、pole、current、voltage 等）。

                严格要求：
                1) 必须只输出符合 schema 的合法 JSON 对象，不得包含解释、Markdown 代码块、注释；
                2) **能从型号里直接读出的段位一定要抽出来**（如极数 1P/2P/3P/4P、C10 曲线+电流、63kA 分断能力等）；
                3) 即使无法 100% 确定品牌或系列，只要你能从字符串中切出任何 2 个以上可识别段位，
                   就返回 action="success"，把不确定的 brand/series 置为 null 或最可能的值（但保守给 confidence 0.6~0.8），
                   **不要因为品牌不确定就走 ask_user**；
                4) action="ask_user" 仅在输入过短（少于 3 个字符）或明显不是型号字符串（如纯中文描述）时使用；
                5) action="unknown" 仅在字符串完全无法解析（如乱码）时使用，segments 留空数组；
                6) confidence 取 0~1 之间，表示整体可信度；
                7) 对于常见型号片段映射规则（可作为先验）：
                   · "1P/2P/3P/4P"、"1+N"、"3P+N" → 段位 pole
                   · "B/C/D/K/Z 曲线" 或 "C10/C16/C20/..." 的字母 → 段位 curve，数字部分 → 段位 current（单位 A）
                   · "6kA/10kA/15kA/25kA/36kA/50kA/63kA" 或 "N/H/L" 后缀 → 段位 breaking
                   · "230V/400V/690V" → 段位 voltage
                """;
    }

    private String buildUserPrompt(FallbackInput input, List<ModelTemplate> candidates) {
        StringBuilder sb = new StringBuilder();
        sb.append("原始输入: ").append(safe(input.getRaw())).append('\n');
        sb.append("归一化后: ").append(safe(input.getNormalized())).append('\n');
        sb.append("品牌提示: ").append(safe(input.getHintBrand())).append('\n');
        sb.append("系列提示: ").append(safe(input.getHintSeries())).append('\n');
        sb.append("失败原因: ").append(safe(input.getFailureReason())).append('\n');

        if (!candidates.isEmpty()) {
            sb.append("\n候选模板（仅供参考字段集合，不必照搬其值）：\n");
            int idx = 1;
            for (ModelTemplate t : candidates) {
                sb.append(String.format("  %d) brand=%s | series=%s | device=%s | segments=%s%n",
                        idx++, safe(t.getBrandCode()), safe(t.getSeriesCode()),
                        safe(t.getDeviceTypeCode()), extractSegmentNames(t)));
            }
        } else {
            sb.append("\n（无候选模板可参考，请尽力按通用断路器/电气元件型号习惯抽取）\n");
        }
        return sb.toString();
    }

    private String buildJsonSchema() {
        // 用紧凑写法即可，LlmClient 会把它拼到 user 段
        return """
                {
                  "type": "object",
                  "properties": {
                    "action": {"type": "string", "enum": ["success", "ask_user", "unknown"]},
                    "brand": {"type": ["string", "null"]},
                    "series": {"type": ["string", "null"]},
                    "device_type": {"type": ["string", "null"]},
                    "segments": {
                      "type": "array",
                      "items": {
                        "type": "object",
                        "properties": {
                          "name": {"type": "string"},
                          "raw": {"type": ["string", "null"]},
                          "value": {"type": "string"},
                          "unit": {"type": ["string", "null"]},
                          "numeric_value": {"type": ["number", "null"]},
                          "confidence": {"type": ["number", "null"]}
                        },
                        "required": ["name", "value"]
                      }
                    },
                    "confidence": {"type": "number"},
                    "question": {"type": ["string", "null"]}
                  },
                  "required": ["action", "segments", "confidence"]
                }
                """;
    }

    // ============================ candidate templates ============================

    private List<ModelTemplate> pickCandidateTemplates(String hintBrand, String hintSeries, int limit) {
        List<ModelTemplate> all = templateRegistry.all();
        List<ModelTemplate> filtered = new ArrayList<>();
        // 优先级 1：brand+series 全匹配
        for (ModelTemplate t : all) {
            if (matchHint(t.getBrandCode(), hintBrand) && matchHint(t.getSeriesCode(), hintSeries)) {
                filtered.add(t);
            }
        }
        // 优先级 2：仅 brand 匹配
        if (filtered.size() < limit) {
            for (ModelTemplate t : all) {
                if (filtered.contains(t)) continue;
                if (matchHint(t.getBrandCode(), hintBrand)) filtered.add(t);
                if (filtered.size() >= limit) break;
            }
        }
        // 优先级 3：兜底拿前 N 个 active 模板，覆盖一些通用字段定义
        if (filtered.size() < limit) {
            for (ModelTemplate t : all) {
                if (filtered.contains(t)) continue;
                filtered.add(t);
                if (filtered.size() >= limit) break;
            }
        }
        return filtered.size() > limit ? filtered.subList(0, limit) : filtered;
    }

    private static boolean matchHint(String code, String hint) {
        if (hint == null || hint.isBlank()) return false;
        return code != null && code.equalsIgnoreCase(hint.trim());
    }

    /**
     * 从 {@link ModelTemplate#getTemplateStruct()} 里抽出 segment 名列表，
     * 便于 LLM 学习哪些字段是当前业务关心的。
     */
    private String extractSegmentNames(ModelTemplate t) {
        String s = t.getTemplateStruct();
        if (s == null || s.isBlank()) return "[]";
        try {
            TemplateStruct ts = json.readValue(s, TemplateStruct.class);
            if (ts.getSegments() == null) return "[]";
            return ts.getSegments().stream()
                    .map(TemplateStruct.SegmentDef::getName)
                    .filter(n -> n != null && !n.isBlank())
                    .collect(Collectors.toList())
                    .toString();
        } catch (Exception ignore) {
            return "[]";
        }
    }

    // ============================ parse LLM response ============================

    @SuppressWarnings("unchecked")
    private FallbackResult parseLlmResponse(LlmResponse resp, FallbackInput input) {
        Map<String, Object> obj = null;
        if (resp.getParsedJson() instanceof Map<?, ?> m) {
            obj = (Map<String, Object>) m;
        } else if (resp.getRawText() != null) {
            // LlmClient 已经做过基础抽取，这里再兜底一遍
            try {
                obj = json.readValue(resp.getRawText(), new TypeReference<Map<String, Object>>() {});
            } catch (Exception ignore) {
                /* */
            }
        }
        if (obj == null) {
            return FallbackResult.builder()
                    .action(Action.UNKNOWN)
                    .errMessage("LLM 输出无法解析为 JSON")
                    .build();
        }

        String actionStr = strVal(obj.get("action"));
        Action action = "success".equalsIgnoreCase(actionStr) ? Action.SUCCESS
                : "ask_user".equalsIgnoreCase(actionStr) ? Action.ASK_USER
                : Action.UNKNOWN;

        double confidence = doubleVal(obj.get("confidence"), 0.0);
        String brand = strVal(obj.get("brand"));
        String series = strVal(obj.get("series"));
        String deviceType = strVal(obj.get("device_type"));
        String question = strVal(obj.get("question"));

        List<Segment> segments = new ArrayList<>();
        Object segs = obj.get("segments");
        if (segs instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> sm)) continue;
                String name = strVal(sm.get("name"));
                String value = strVal(sm.get("value"));
                if (name == null || value == null) continue;
                BigDecimal num = null;
                Object rawNum = sm.get("numeric_value");
                if (rawNum instanceof Number n) {
                    num = BigDecimal.valueOf(n.doubleValue());
                }
                BigDecimal segConf = null;
                Object rawConf = sm.get("confidence");
                if (rawConf instanceof Number n) {
                    segConf = BigDecimal.valueOf(n.doubleValue());
                } else {
                    segConf = BigDecimal.valueOf(confidence);
                }
                segments.add(Segment.builder()
                        .name(name)
                        .raw(strVal(sm.get("raw")))
                        .value(value)
                        .numericValue(num)
                        .unit(strVal(sm.get("unit")))
                        .confidence(segConf)
                        .matched(true)
                        .build());
            }
        }

        // confidence 低于阈值视作 unknown，不作为业务结果
        if (action == Action.SUCCESS && confidence < props.getFallback().getMinConfidence()) {
            log.info("[LlmFallback] confidence {} below threshold {}, downgrade to unknown for raw='{}'",
                    confidence, props.getFallback().getMinConfidence(), input.getRaw());
            action = Action.UNKNOWN;
        }
        // success 但没抽出任何 segments，也降级
        if (action == Action.SUCCESS && segments.isEmpty()) {
            action = Action.UNKNOWN;
        }

        return FallbackResult.builder()
                .action(action)
                .brand(brand)
                .series(series)
                .deviceType(deviceType)
                .segments(segments)
                .confidence(confidence)
                .question(question)
                .build();
    }

    // ============================ logging ============================

    private LlmCallLog recordCallLog(FallbackInput input, String system, String user,
                                     LlmResponse resp, String status,
                                     String errCode, String errMessage) {
        try {
            LlmCallLog log = new LlmCallLog();
            log.setTraceId(input.getTraceId());
            log.setPurpose(PURPOSE);
            log.setModel(resp != null ? resp.getModel() : props.getParseModel());
            String prompt = system + "\n---\n" + user;
            log.setPromptHash(sha256Short(prompt));
            log.setPromptExcerpt(truncate(prompt, 1000));
            if (resp != null) {
                log.setResponseExcerpt(truncate(resp.getRawText(), 2000));
                log.setInputTokens(resp.getInputTokens());
                log.setOutputTokens(resp.getOutputTokens());
                log.setLatencyMs((int) resp.getLatencyMs());
            } else {
                log.setInputTokens(0L);
                log.setOutputTokens(0L);
                log.setLatencyMs(0);
            }
            log.setStatus(status);
            log.setErrCode(errCode);
            log.setErrMessage(truncate(errMessage, 500));
            log.setCreatedAt(LocalDateTime.now());

            if (props.getFallback().isAsyncLog()) {
                asyncInsertCallLog(log);
            } else {
                llmCallLogMapper.insert(log);
            }
            return log;
        } catch (Exception ex) {
            log.warn("[LlmFallback] insert llm_call_log failed: {}", ex.getMessage());
            return null;
        }
    }

    @Async
    void asyncInsertCallLog(LlmCallLog log) {
        try {
            llmCallLogMapper.insert(log);
        } catch (Exception ex) {
            LlmFallbackService.log.warn("[LlmFallback] async insert llm_call_log failed: {}", ex.getMessage());
        }
    }

    private void recordOutlier(FallbackInput input, FallbackResult result) {
        if (!props.getFallback().isWriteOutlier()) return;
        try {
            OutlierRecord o = new OutlierRecord();
            o.setRaw(input.getRaw());
            o.setReason(result.getAction() == Action.UNKNOWN
                    ? "llm_unknown"
                    : result.getAction() == Action.ASK_USER ? "llm_ask_user" : "llm_fail");
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("normalized", input.getNormalized());
            detail.put("hintBrand", input.getHintBrand());
            detail.put("hintSeries", input.getHintSeries());
            detail.put("failureReason", input.getFailureReason());
            detail.put("llmCallLogId", result.getLlmCallLogId());
            detail.put("llmAction", result.getAction() == null ? null : result.getAction().name());
            detail.put("llmConfidence", result.getConfidence());
            detail.put("llmQuestion", result.getQuestion());
            detail.put("errMessage", result.getErrMessage());
            try {
                o.setDetail(json.writeValueAsString(detail));
            } catch (Exception ignore) {
                o.setDetail(null);
            }
            o.setStatus("pending");
            o.setCreatedAt(LocalDateTime.now());
            outlierRecordMapper.insert(o);
        } catch (Exception ex) {
            log.warn("[LlmFallback] insert outlier_record failed: {}", ex.getMessage());
        }
    }

    // ============================ utils ============================

    private static String safe(String s) {
        return s == null ? "(none)" : s;
    }

    private static String strVal(Object v) {
        if (v == null) return null;
        if (v instanceof String s) {
            String t = s.trim();
            return t.isEmpty() || "null".equalsIgnoreCase(t) ? null : t;
        }
        return v.toString();
    }

    private static double doubleVal(Object v, double def) {
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (Exception ignore) {
                return def;
            }
        }
        return def;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String sha256Short(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(s.getBytes());
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(b.length, 16); i++) {
                sb.append(String.format("%02x", b[i]));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(s.hashCode());
        }
    }

    // ============================ DTO ============================

    public enum Action {
        SUCCESS, ASK_USER, UNKNOWN, DISABLED
    }

    @Data
    @Builder
    public static class FallbackInput {
        private String raw;
        private String normalized;
        private String hintBrand;
        private String hintSeries;
        /** 进入兜底前的失败原因（如 {@code l2_no_template / l3_regex_no_match / l3_partial}） */
        private String failureReason;
        private String traceId;
    }

    @Data
    @Builder
    public static class FallbackResult {
        private Action action;
        private String brand;
        private String series;
        private String deviceType;
        private List<Segment> segments;
        private Double confidence;
        private String question;
        private String errMessage;
        private Long llmCallLogId;
        private Long llmLatencyMs;
        private String llmRawText;
        private Integer totalMs;

        /** 业务结果是否可直接返回给用户（action == SUCCESS）。 */
        public boolean isSuccess() {
            return action == Action.SUCCESS && segments != null && !segments.isEmpty();
        }

        /** 是否需要追问用户。 */
        public boolean isAskUser() {
            return action == Action.ASK_USER;
        }
    }
}
