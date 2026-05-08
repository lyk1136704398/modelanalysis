package com.modelanalysis.llm;

import cn.hutool.core.util.StrUtil;
import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.InputRequiredException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.config.LlmProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 千问商用模型客户端封装。
 *
 * <p>能力：
 * <ul>
 *   <li>chat：传 system + user 消息，得到文本输出</li>
 *   <li>JSON 提取：当 jsonSchema 非空时尝试从输出抽取 JSON 对象（强约束以 prompt 实现，
 *       Qwen 原生 JSON Mode 由 SDK 版本支持时可后续开启）</li>
 *   <li>失败重试：默认 2 次指数退避（300 / 900 ms）</li>
 *   <li>调用日志：交由上层 LlmService 写库（避免循环依赖）</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmClient {

    private final LlmProperties props;
    private final ObjectMapper mapper = new ObjectMapper();

    public LlmResponse call(LlmRequest req) {
        if (StrUtil.isBlank(props.getApiKey())) {
            throw new BizException(ErrorCode.LLM_API_KEY_MISSING);
        }
        long t0 = System.currentTimeMillis();
        Throwable last = null;
        for (int attempt = 0; attempt <= props.getMaxRetries(); attempt++) {
            try {
                return doCall(req, t0);
            } catch (ApiException | NoApiKeyException | InputRequiredException ex) {
                last = ex;
                log.warn("[LlmClient] call failed attempt={}, err={}", attempt, ex.getMessage());
                sleepBackoff(attempt);
            } catch (Throwable t) {
                last = t;
                log.error("[LlmClient] unexpected error attempt={}", attempt, t);
                sleepBackoff(attempt);
            }
        }
        throw new LlmException("exceeded max retries: " + (last == null ? "?" : last.getMessage()),
                last == null ? new RuntimeException("?") : last);
    }

    private LlmResponse doCall(LlmRequest req, long t0)
            throws ApiException, NoApiKeyException, InputRequiredException {

        List<Message> messages = new ArrayList<>(2);
        if (StrUtil.isNotBlank(req.getSystem())) {
            messages.add(Message.builder().role(Role.SYSTEM.getValue()).content(req.getSystem()).build());
        }
        String user = req.getUser();
        if (StrUtil.isNotBlank(req.getJsonSchema())) {
            user = user + "\n\nReturn ONLY a valid JSON object that conforms to the following JSON Schema. "
                    + "Do not include any prose, code fences, or comments.\n"
                    + "Schema:\n" + req.getJsonSchema();
        }
        messages.add(Message.builder().role(Role.USER.getValue()).content(user).build());

        String model = StrUtil.isNotBlank(req.getModelOverride()) ? req.getModelOverride() : props.getParseModel();

        GenerationParam param = GenerationParam.builder()
                .apiKey(props.getApiKey())
                .model(model)
                .messages(messages)
                .resultFormat(GenerationParam.ResultFormat.MESSAGE)
                .temperature(req.getTemperature() == null ? 0.0f : req.getTemperature().floatValue())
                .build();

        Generation gen = new Generation();
        GenerationResult result = gen.call(param);

        String text = extractText(result);
        Object parsed = null;
        if (StrUtil.isNotBlank(req.getJsonSchema())) {
            parsed = tryParseJson(text);
        }
        long latency = System.currentTimeMillis() - t0;
        return LlmResponse.builder()
                .model(model)
                .rawText(text)
                .parsedJson(parsed)
                .latencyMs(latency)
                .inputTokens(safeTokens(result, true))
                .outputTokens(safeTokens(result, false))
                .requestId(result.getRequestId())
                .finishReason(extractFinishReason(result))
                .build();
    }

    private static String extractText(GenerationResult r) {
        try {
            return r.getOutput().getChoices().get(0).getMessage().getContent();
        } catch (Exception e) {
            return "";
        }
    }

    private static String extractFinishReason(GenerationResult r) {
        try {
            return r.getOutput().getChoices().get(0).getFinishReason();
        } catch (Exception e) {
            return null;
        }
    }

    private static long safeTokens(GenerationResult r, boolean input) {
        try {
            if (r.getUsage() == null) return 0L;
            return input ? r.getUsage().getInputTokens() : r.getUsage().getOutputTokens();
        } catch (Exception e) {
            return 0L;
        }
    }

    private Object tryParseJson(String text) {
        if (text == null) return null;
        String t = text.trim();
        // 简单去 code fence
        if (t.startsWith("```")) {
            int firstNl = t.indexOf('\n');
            if (firstNl > 0) t = t.substring(firstNl + 1);
            int lastFence = t.lastIndexOf("```");
            if (lastFence > 0) t = t.substring(0, lastFence);
            t = t.trim();
        }
        // 截取首个 { ... }
        int s = t.indexOf('{');
        int e = t.lastIndexOf('}');
        if (s >= 0 && e > s) {
            t = t.substring(s, e + 1);
        }
        try {
            return mapper.readValue(t, Object.class);
        } catch (Exception ex) {
            log.warn("[LlmClient] json parse failed, fallback to raw text. err={}", ex.getMessage());
            return null;
        }
    }

    private void sleepBackoff(int attempt) {
        try {
            long ms = (long) (300 * Math.pow(3, attempt));
            Thread.sleep(Math.min(ms, 5000));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
