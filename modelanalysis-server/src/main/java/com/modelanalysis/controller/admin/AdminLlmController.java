package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.config.LlmProperties;
import com.modelanalysis.domain.entity.LlmCallLog;
import com.modelanalysis.domain.entity.OutlierRecord;
import com.modelanalysis.mapper.LlmCallLogMapper;
import com.modelanalysis.mapper.OutlierRecordMapper;
import com.modelanalysis.runtime.fallback.LlmFallbackService;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * W7 · LLM 兜底相关运营接口：调用日志、异常样本（outlier_record）、配置查看与在线试调。
 *
 * <ul>
 *   <li>{@code GET /calls} 分页查 {@code llm_call_log}，过滤 status / purpose / keyword</li>
 *   <li>{@code GET /calls/{id}} 单条调用日志详情</li>
 *   <li>{@code GET /calls/stats} 按 status 聚合统计</li>
 *   <li>{@code GET /outlier} 分页查 {@code outlier_record}（默认 status=pending）</li>
 *   <li>{@code GET /outlier/stats} 按 reason 聚合（仅 pending）</li>
 *   <li>{@code GET /config} 当前 LLM Fallback 配置 + apiKey 是否可用</li>
 *   <li>{@code POST /dry-run} 在线触发一次兜底（不影响 ParseService 主链路），便于排错调试</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/admin/llm")
@RequiredArgsConstructor
public class AdminLlmController {

    private final LlmCallLogMapper callLogMapper;
    private final OutlierRecordMapper outlierMapper;
    private final LlmProperties props;
    private final LlmFallbackService fallbackService;

    // ---------------------------------------------------------------- llm_call_log

    @GetMapping("/calls")
    public Result<PageResult<LlmCallLog>> calls(PageQuery q,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(required = false) String purpose,
                                                @RequestParam(required = false) String traceId) {
        LambdaQueryWrapper<LlmCallLog> w = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) w.eq(LlmCallLog::getStatus, status.trim());
        if (purpose != null && !purpose.isBlank()) w.eq(LlmCallLog::getPurpose, purpose.trim());
        if (traceId != null && !traceId.isBlank()) w.eq(LlmCallLog::getTraceId, traceId.trim());
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(LlmCallLog::getPromptExcerpt, k)
                    .or().like(LlmCallLog::getResponseExcerpt, k));
        }
        w.orderByDesc(LlmCallLog::getId);
        Page<LlmCallLog> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(callLogMapper.selectPage(p, w)));
    }

    @GetMapping("/calls/{id}")
    public Result<LlmCallLog> call(@PathVariable Long id) {
        return Result.ok(callLogMapper.selectById(id));
    }

    @GetMapping("/calls/stats")
    public Result<Map<String, Object>> callStats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("byStatus", callLogMapper.statsByStatus());
        return Result.ok(out);
    }

    // ---------------------------------------------------------------- outlier_record

    @GetMapping("/outlier")
    public Result<PageResult<OutlierRecord>> outlier(PageQuery q,
                                                     @RequestParam(required = false, defaultValue = "pending") String status,
                                                     @RequestParam(required = false) String reason) {
        LambdaQueryWrapper<OutlierRecord> w = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)) {
            w.eq(OutlierRecord::getStatus, status.trim());
        }
        if (reason != null && !reason.isBlank()) w.eq(OutlierRecord::getReason, reason.trim());
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.like(OutlierRecord::getRaw, k);
        }
        w.orderByDesc(OutlierRecord::getId);
        Page<OutlierRecord> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(outlierMapper.selectPage(p, w)));
    }

    @GetMapping("/outlier/stats")
    public Result<Map<String, Object>> outlierStats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("byReason", outlierMapper.statsByReason());
        return Result.ok(out);
    }

    // ---------------------------------------------------------------- config / dry-run

    @GetMapping("/config")
    public Result<Map<String, Object>> config() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", props.getProvider());
        out.put("apiKeyAvailable", props.getApiKey() != null && !props.getApiKey().isBlank());
        out.put("parseModel", props.getParseModel());
        out.put("embeddingModel", props.getEmbeddingModel());
        out.put("timeoutMs", props.getTimeoutMs());
        out.put("maxRetries", props.getMaxRetries());
        out.put("fallback", props.getFallback());
        return Result.ok(out);
    }

    /**
     * 在线触发一次 LLM 兜底（不会影响 ParseService 主链路，仅用于排错）。
     * Body 形如：{@code {"raw":"...", "normalized":"...", "hintBrand":"...", "hintSeries":"..."}}
     */
    @PostMapping("/dry-run")
    public Result<LlmFallbackService.FallbackResult> dryRun(@RequestBody Map<String, String> body) {
        String traceId = MDC.get("traceId");
        if (traceId == null) traceId = "dryrun-" + UUID.randomUUID().toString().substring(0, 8);
        LlmFallbackService.FallbackInput in = LlmFallbackService.FallbackInput.builder()
                .raw(body.getOrDefault("raw", ""))
                .normalized(body.getOrDefault("normalized", body.getOrDefault("raw", "")))
                .hintBrand(body.get("hintBrand"))
                .hintSeries(body.get("hintSeries"))
                .failureReason("admin_dry_run")
                .traceId(traceId)
                .build();
        return Result.ok(fallbackService.fallback(in));
    }
}
