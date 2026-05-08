package com.modelanalysis.runtime.l1;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.cache.RedisKeys;
import com.modelanalysis.domain.entity.NormalizationRule;
import com.modelanalysis.mapper.NormalizationRuleMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 规范化规则内存注册中心。
 *
 * <ul>
 *   <li>启动时一次性加载 active 规则并编译</li>
 *   <li>订阅 Redis channel `ma:norm:rule:updated`，接收热刷信号 → 重新加载</li>
 *   <li>对外提供按 phase 取规则列表（已按 priority 升序）</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NormalizationRuleRegistry implements MessageListener {

    /** 6 个 phase 的固定执行顺序 */
    public static final List<String> PHASES = List.of(
            "charset", "confusable", "separator", "noise", "segment", "did_you_mean"
    );

    private final NormalizationRuleMapper ruleMapper;
    @Autowired
    @Lazy
    private RedisConnectionFactory redisConnectionFactory;

    private final AtomicReference<Map<String, List<CompiledRule>>> snapshot = new AtomicReference<>(new HashMap<>());

    @PostConstruct
    public void init() {
        reload();
        try {
            RedisMessageListenerContainer container = new RedisMessageListenerContainer();
            container.setConnectionFactory(redisConnectionFactory);
            container.afterPropertiesSet();
            container.addMessageListener(this, new ChannelTopic(RedisKeys.normRuleUpdatedChannel()));
            container.start();
            log.info("[NormalizationRuleRegistry] subscribed redis channel {}", RedisKeys.normRuleUpdatedChannel());
        } catch (Exception e) {
            log.warn("[NormalizationRuleRegistry] subscribe redis failed (will rely on restart to refresh): {}", e.getMessage());
        }
    }

    /** 全量刷新内存快照 */
    public synchronized void reload() {
        long t0 = System.currentTimeMillis();
        LambdaQueryWrapper<NormalizationRule> q = new LambdaQueryWrapper<>();
        q.eq(NormalizationRule::getStatus, "active")
                .eq(NormalizationRule::getDeleted, 0)
                .orderByAsc(NormalizationRule::getPriority);
        List<NormalizationRule> rows = ruleMapper.selectList(q);

        Map<String, List<CompiledRule>> map = new LinkedHashMap<>();
        for (String phase : PHASES) {
            map.put(phase, new ArrayList<>());
        }
        int compiled = 0, failed = 0;
        for (NormalizationRule r : rows) {
            try {
                CompiledRule cr = new CompiledRule(r);
                map.computeIfAbsent(r.getRuleCategory(), k -> new ArrayList<>()).add(cr);
                compiled++;
            } catch (Exception ex) {
                failed++;
                log.warn("[NormalizationRuleRegistry] compile rule fail code={}, err={}", r.getRuleCode(), ex.getMessage());
            }
        }
        // 按 priority 排序
        for (List<CompiledRule> list : map.values()) {
            list.sort(Comparator.comparing(CompiledRule::priority));
        }
        snapshot.set(map);
        log.info("[NormalizationRuleRegistry] reloaded: total={}, compiled={}, failed={}, costMs={}",
                rows.size(), compiled, failed, System.currentTimeMillis() - t0);
    }

    public List<CompiledRule> rulesOf(String phase) {
        return snapshot.get().getOrDefault(phase, List.of());
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        log.info("[NormalizationRuleRegistry] received hot-refresh signal");
        reload();
    }
}
