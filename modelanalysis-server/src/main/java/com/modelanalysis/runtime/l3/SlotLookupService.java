package com.modelanalysis.runtime.l3;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.domain.entity.SlotLookup;
import com.modelanalysis.mapper.SlotLookupMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * slot_lookup 内存查表服务。
 *
 * <p>按 (table_name, context_key) 建二级索引：
 *   <ul>
 *     <li>第一层：tableName → Map&lt;contextKey, Map&lt;rawChar, SlotLookup&gt;&gt;</li>
 *     <li>第二层：contextKey 取值约定：未指定时为 "*"</li>
 *   </ul>
 * </p>
 *
 * <p>启动时一次性加载，规模 ≤ 数十万条；后续可改增量缓存或 Redis Pub/Sub 热刷。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SlotLookupService {

    private final SlotLookupMapper mapper;

    private final Map<String, Map<String, Map<String, SlotLookup>>> index = new ConcurrentHashMap<>();

    @PostConstruct
    public void init() {
        reload();
    }

    public synchronized void reload() {
        long t0 = System.currentTimeMillis();
        index.clear();
        LambdaQueryWrapper<SlotLookup> q = new LambdaQueryWrapper<>();
        q.eq(SlotLookup::getStatus, 1).eq(SlotLookup::getDeleted, 0);
        List<SlotLookup> rows = mapper.selectList(q);
        for (SlotLookup r : rows) {
            String tbl = r.getTableName();
            String ctx = r.getContextKey() == null ? "*" : r.getContextKey();
            String raw = r.getRawChar();
            index.computeIfAbsent(tbl, k -> new ConcurrentHashMap<>())
                    .computeIfAbsent(ctx, k -> new HashMap<>())
                    .put(raw, r);
        }
        log.info("[SlotLookupService] reloaded: tables={}, rows={}, costMs={}",
                index.size(), rows.size(), System.currentTimeMillis() - t0);
    }

    /**
     * 四级回退查表（仿 0507 {@code _lookup}）：
     * <ol>
     *   <li>精确 (tableName, contextKey, rawChar)</li>
     *   <li>大写回退 (rawChar.toUpperCase())</li>
     *   <li>单位变体：纯数字时追加常见单位；带字母后缀时剥离单位</li>
     *   <li>context 降级为通配 "*"（以上三种 raw 变体均再试一次）</li>
     * </ol>
     */
    public Optional<SlotLookup> lookup(String tableName, String contextKey, String rawChar) {
        if (tableName == null || rawChar == null) return Optional.empty();
        Map<String, Map<String, SlotLookup>> byCtx = index.get(tableName);
        if (byCtx == null) return Optional.empty();

        // 生成 raw 候选列表（按优先级）
        List<String> rawCandidates = buildRawCandidates(rawChar);

        // 先用精确 contextKey 查，再用 "*"
        List<String> ctxCandidates = new java.util.ArrayList<>();
        if (contextKey != null && !contextKey.isBlank() && !"*".equals(contextKey)) {
            ctxCandidates.add(contextKey);
        }
        ctxCandidates.add("*");

        for (String ctx : ctxCandidates) {
            Map<String, SlotLookup> ctxMap = byCtx.get(ctx);
            if (ctxMap == null) continue;
            for (String raw : rawCandidates) {
                SlotLookup hit = ctxMap.get(raw);
                if (hit != null) return Optional.of(hit);
            }
        }
        return Optional.empty();
    }

    private static final String[] UNIT_SUFFIXES = {"A", "kA", "KA", "V", "kV", "KV", "P", "W", "kW", "Hz"};

    /** 构建 raw 查询候选变体列表（原始 → 大写 → 单位变体）。 */
    private static List<String> buildRawCandidates(String raw) {
        List<String> candidates = new java.util.ArrayList<>();
        candidates.add(raw);
        // 大写回退
        String upper = raw.toUpperCase();
        if (!upper.equals(raw)) candidates.add(upper);
        // 单位变体
        if (raw.matches("\\d+")) {
            // 纯数字 → 追加单位
            for (String u : UNIT_SUFFIXES) {
                String withUnit = raw + u;
                if (!candidates.contains(withUnit)) candidates.add(withUnit);
            }
        } else {
            // 带字母后缀 → 剥离单位
            String stripped = raw.replaceAll("[a-zA-Z]+$", "");
            if (!stripped.isEmpty() && !stripped.equals(raw) && !candidates.contains(stripped)) {
                candidates.add(stripped);
            }
        }
        return candidates;
    }

    public boolean hasTable(String tableName) {
        return index.containsKey(tableName);
    }

    public int totalRows() {
        return index.values().stream()
                .flatMap(m -> m.values().stream())
                .mapToInt(Map::size)
                .sum();
    }
}
