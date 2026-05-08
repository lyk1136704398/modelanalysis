package com.modelanalysis.runtime.l2;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.mapper.ModelTemplateMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * active 状态模板内存快照，启动加载，需要时（W4 模板审核完毕）显式 reload。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TemplateRegistry {

    private final ModelTemplateMapper mapper;

    private final AtomicReference<List<ModelTemplate>> snapshot = new AtomicReference<>(List.of());

    @PostConstruct
    public void init() {
        reload();
    }

    public synchronized void reload() {
        long t0 = System.currentTimeMillis();
        LambdaQueryWrapper<ModelTemplate> q = new LambdaQueryWrapper<>();
        q.eq(ModelTemplate::getStatus, "active").eq(ModelTemplate::getDeleted, 0);
        List<ModelTemplate> rows = mapper.selectList(q);
        snapshot.set(List.copyOf(rows));
        log.info("[TemplateRegistry] reloaded: count={}, costMs={}", rows.size(), System.currentTimeMillis() - t0);
    }

    public List<ModelTemplate> all() {
        return snapshot.get();
    }
}
