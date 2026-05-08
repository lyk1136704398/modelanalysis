package com.modelanalysis.llm;

import cn.hutool.core.util.StrUtil;
import com.alibaba.dashscope.embeddings.TextEmbedding;
import com.alibaba.dashscope.embeddings.TextEmbeddingParam;
import com.alibaba.dashscope.embeddings.TextEmbeddingResult;
import com.alibaba.dashscope.embeddings.TextEmbeddingResultItem;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.config.LlmProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Qwen text-embedding 客户端封装。批量上限 25 条，超过自动分批。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmbeddingClient {

    private static final int BATCH = 25;

    private final LlmProperties props;

    public List<float[]> embed(List<String> texts) {
        if (StrUtil.isBlank(props.getApiKey())) {
            throw new BizException(ErrorCode.LLM_API_KEY_MISSING);
        }
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        List<float[]> results = new ArrayList<>(texts.size());
        TextEmbedding emb = new TextEmbedding();
        for (int i = 0; i < texts.size(); i += BATCH) {
            int end = Math.min(i + BATCH, texts.size());
            List<String> batch = texts.subList(i, end);
            results.addAll(callOnce(emb, batch));
        }
        return results;
    }

    private List<float[]> callOnce(TextEmbedding emb, List<String> batch) {
        Throwable last = null;
        for (int attempt = 0; attempt <= props.getMaxRetries(); attempt++) {
            try {
                TextEmbeddingParam param = TextEmbeddingParam.builder()
                        .apiKey(props.getApiKey())
                        .model(props.getEmbeddingModel())
                        .texts(batch)
                        .build();
                TextEmbeddingResult res = emb.call(param);
                List<TextEmbeddingResultItem> items = res.getOutput().getEmbeddings();
                List<float[]> out = new ArrayList<>(items.size());
                for (TextEmbeddingResultItem it : items) {
                    List<Double> v = it.getEmbedding();
                    float[] arr = new float[v.size()];
                    for (int j = 0; j < v.size(); j++) arr[j] = v.get(j).floatValue();
                    out.add(arr);
                }
                return out;
            } catch (ApiException | NoApiKeyException ex) {
                last = ex;
                log.warn("[EmbeddingClient] call failed attempt={}, err={}", attempt, ex.getMessage());
                sleepBackoff(attempt);
            } catch (Throwable t) {
                last = t;
                log.error("[EmbeddingClient] unexpected error attempt={}", attempt, t);
                sleepBackoff(attempt);
            }
        }
        throw new LlmException("embedding exceeded max retries: "
                + (last == null ? "?" : last.getMessage()),
                last == null ? new RuntimeException("?") : last);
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
