package com.modelanalysis.controller.admin;

import cn.hutool.core.util.StrUtil;
import com.modelanalysis.cache.CacheService;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.config.LlmProperties;
import com.modelanalysis.llm.EmbeddingClient;
import com.modelanalysis.llm.LlmClient;
import com.modelanalysis.llm.LlmRequest;
import com.modelanalysis.llm.LlmResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * W1 阶段的健康自检接口集合：
 * <ul>
 *   <li>GET /admin/llm/ping     —— Qwen 最小调用，验证 DashScope 可用</li>
 *   <li>GET /admin/llm/embed    —— text-embedding-v3 最小调用，验证 embedding 可用</li>
 *   <li>GET /admin/cache/ping   —— Redis 写入读出探活</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminHealthController {

    private final LlmClient llmClient;
    private final EmbeddingClient embeddingClient;
    private final CacheService cacheService;
    private final LlmProperties llmProperties;

    @GetMapping("/llm/ping")
    public Result<Map<String, Object>> llmPing() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", llmProperties.getParseModel());
        body.put("apiKeyConfigured", StrUtil.isNotBlank(llmProperties.getApiKey()));
        if (StrUtil.isBlank(llmProperties.getApiKey())) {
            body.put("status", "skipped");
            body.put("hint", "set DASHSCOPE_API_KEY env var to enable real call");
            return Result.ok(body);
        }
        LlmRequest req = LlmRequest.builder()
                .system("You are a healthcheck bot. Reply with the single word: pong.")
                .user("ping")
                .purpose("healthcheck")
                .build();
        LlmResponse resp = llmClient.call(req);
        body.put("status", "ok");
        body.put("rawText", resp.getRawText());
        body.put("latencyMs", resp.getLatencyMs());
        body.put("inputTokens", resp.getInputTokens());
        body.put("outputTokens", resp.getOutputTokens());
        body.put("requestId", resp.getRequestId());
        return Result.ok(body);
    }

    @GetMapping("/llm/embed")
    public Result<Map<String, Object>> llmEmbed() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", llmProperties.getEmbeddingModel());
        body.put("dim", llmProperties.getEmbeddingDim());
        if (StrUtil.isBlank(llmProperties.getApiKey())) {
            body.put("status", "skipped");
            return Result.ok(body);
        }
        long t0 = System.currentTimeMillis();
        List<float[]> vec = embeddingClient.embed(List.of("iC65N C16 1P", "NM1-630S/3300"));
        body.put("status", "ok");
        body.put("count", vec.size());
        body.put("realDim", vec.isEmpty() ? 0 : vec.get(0).length);
        body.put("latencyMs", System.currentTimeMillis() - t0);
        return Result.ok(body);
    }

    @GetMapping("/cache/ping")
    public Result<Map<String, Object>> cachePing() {
        String k = "ma:health:ping";
        long ts = System.currentTimeMillis();
        cacheService.set(k, ts);
        Long got = cacheService.get(k, Long.class);
        cacheService.delete(k);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("written", ts);
        body.put("readBack", got);
        body.put("ok", got != null && got == ts);
        return Result.ok(body);
    }
}
