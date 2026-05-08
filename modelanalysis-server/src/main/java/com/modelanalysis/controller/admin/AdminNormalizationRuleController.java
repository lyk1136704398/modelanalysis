package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.modelanalysis.cache.RedisKeys;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.domain.entity.NormalizationRule;
import com.modelanalysis.mapper.NormalizationRuleMapper;
import com.modelanalysis.runtime.l1.NormalizationRuleRegistry;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@RestController
@RequestMapping("/api/admin/normalization-rule")
@RequiredArgsConstructor
public class AdminNormalizationRuleController {

    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "charset", "confusable", "separator", "noise", "segment", "did_you_mean");

    private final NormalizationRuleMapper mapper;
    private final NormalizationRuleRegistry registry;
    private final StringRedisTemplate redis;

    @GetMapping("/page")
    public Result<PageResult<NormalizationRule>> page(PageQuery q,
                                                     @RequestParam(required = false) String category,
                                                     @RequestParam(required = false) String status) {
        LambdaQueryWrapper<NormalizationRule> w = new LambdaQueryWrapper<>();
        w.eq(NormalizationRule::getDeleted, 0);
        if (category != null && !category.isBlank()) w.eq(NormalizationRule::getRuleCategory, category);
        if (status != null && !status.isBlank()) w.eq(NormalizationRule::getStatus, status);
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(NormalizationRule::getRuleCode, k)
                    .or().like(NormalizationRule::getPattern, k)
                    .or().like(NormalizationRule::getRemark, k));
        }
        w.orderByAsc(NormalizationRule::getRuleCategory).orderByAsc(NormalizationRule::getPriority);
        Page<NormalizationRule> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    @GetMapping("/categories")
    public Result<List<String>> categories() {
        return Result.ok(List.copyOf(ALLOWED_CATEGORIES));
    }

    @PostMapping
    public Result<NormalizationRule> create(@Valid @RequestBody NormalizationRule body) {
        validate(body);
        body.setId(null);
        body.setDeleted(0);
        if (body.getStatus() == null || body.getStatus().isBlank()) body.setStatus("active");
        if (body.getPriority() == null) body.setPriority(100);
        if (body.getIsRegex() == null) body.setIsRegex(1);
        if (body.getScope() == null || body.getScope().isBlank()) body.setScope("all");
        if (body.getSource() == null || body.getSource().isBlank()) body.setSource("manual");
        mapper.insert(body);
        publishHotReload();
        return Result.ok(body);
    }

    @PutMapping("/{id}")
    public Result<NormalizationRule> update(@PathVariable Long id, @Valid @RequestBody NormalizationRule body) {
        validate(body);
        body.setId(id);
        mapper.updateById(body);
        publishHotReload();
        return Result.ok(mapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        mapper.deleteById(id);
        publishHotReload();
        return Result.ok();
    }

    @PostMapping("/{id}/toggle")
    public Result<NormalizationRule> toggle(@PathVariable Long id) {
        NormalizationRule cur = mapper.selectById(id);
        if (cur == null) throw new BizException(ErrorCode.NOT_FOUND);
        NormalizationRule b = new NormalizationRule();
        b.setId(id);
        b.setStatus("active".equals(cur.getStatus()) ? "inactive" : "active");
        mapper.updateById(b);
        publishHotReload();
        return Result.ok(mapper.selectById(id));
    }

    @PostMapping("/reload")
    public Result<Void> reload() {
        registry.reload();
        publishHotReload();
        return Result.ok();
    }

    private void validate(NormalizationRule r) {
        if (r.getRuleCategory() == null || !ALLOWED_CATEGORIES.contains(r.getRuleCategory())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "rule_category must be one of " + ALLOWED_CATEGORIES);
        }
        if (r.getRuleCode() == null || r.getRuleCode().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "rule_code is required");
        }
        if (r.getPattern() == null || r.getPattern().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "pattern is required");
        }
        if ("__NFKC__".equals(r.getPattern())) {
            return;
        }
        if (r.getIsRegex() == null || r.getIsRegex() == 1) {
            try {
                Pattern.compile(r.getPattern());
            } catch (Exception ex) {
                throw new BizException(ErrorCode.PARAM_INVALID, "regex invalid: " + ex.getMessage());
            }
        }
    }

    private void publishHotReload() {
        try {
            // 同进程内立即生效
            registry.reload();
            // 通知集群其它节点
            redis.convertAndSend(RedisKeys.normRuleUpdatedChannel(), "1");
        } catch (Exception ex) {
            log.warn("[AdminNormalizationRule] publish hot reload signal failed: {}", ex.getMessage());
        }
    }
}
