package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.dto.admin.SlotLookupBulkRequest;
import com.modelanalysis.domain.entity.SlotLookup;
import com.modelanalysis.mapper.SlotLookupMapper;
import com.modelanalysis.runtime.l3.SlotLookupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/admin/slot-lookup")
@RequiredArgsConstructor
public class AdminSlotLookupController {

    private final SlotLookupMapper mapper;
    private final SlotLookupService slotLookupService;

    @GetMapping("/page")
    public Result<PageResult<SlotLookup>> page(PageQuery q,
                                               @RequestParam(required = false) String tableName,
                                               @RequestParam(required = false) String contextKey) {
        LambdaQueryWrapper<SlotLookup> w = new LambdaQueryWrapper<>();
        w.eq(SlotLookup::getDeleted, 0);
        if (tableName != null && !tableName.isBlank()) {
            w.eq(SlotLookup::getTableName, tableName);
        }
        if (contextKey != null && !contextKey.isBlank()) {
            w.eq(SlotLookup::getContextKey, contextKey);
        }
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(SlotLookup::getRawChar, k)
                    .or().like(SlotLookup::getParsedValue, k));
        }
        w.orderByAsc(SlotLookup::getTableName).orderByAsc(SlotLookup::getRawChar);
        Page<SlotLookup> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    /** 列出所有不重复的 tableName（左侧导航用） */
    @GetMapping("/tables")
    public Result<List<String>> tables() {
        LambdaQueryWrapper<SlotLookup> w = new LambdaQueryWrapper<>();
        w.eq(SlotLookup::getDeleted, 0).select(SlotLookup::getTableName).groupBy(SlotLookup::getTableName);
        List<String> names = mapper.selectList(w).stream().map(SlotLookup::getTableName).toList();
        return Result.ok(names);
    }

    @PostMapping
    public Result<SlotLookup> create(@Valid @RequestBody SlotLookup body) {
        body.setId(null);
        body.setDeleted(0);
        if (body.getStatus() == null) body.setStatus(1);
        if (body.getContextKey() == null || body.getContextKey().isBlank()) body.setContextKey("*");
        if (body.getConfidence() == null) body.setConfidence(BigDecimal.ONE);
        if (body.getSource() == null || body.getSource().isBlank()) body.setSource("manual");
        mapper.insert(body);
        afterMutation(body, "create");
        return Result.ok(body);
    }

    @PutMapping("/{id}")
    public Result<SlotLookup> update(@PathVariable Long id, @Valid @RequestBody SlotLookup body) {
        body.setId(id);
        mapper.updateById(body);
        SlotLookup fresh = mapper.selectById(id);
        afterMutation(fresh, "update");
        return Result.ok(fresh);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        mapper.deleteById(id);
        afterMutation(null, "delete");
        return Result.ok();
    }

    /** 批量导入（行格式：rawChar,parsedValue,numericValue,unit；后两项可省略） */
    @PostMapping("/bulk")
    public Result<Map<String, Object>> bulk(@Valid @RequestBody SlotLookupBulkRequest req) {
        String table = req.getTableName().trim();
        String ctx = (req.getContextKey() == null || req.getContextKey().isBlank()) ? "*" : req.getContextKey().trim();
        boolean overwrite = Boolean.TRUE.equals(req.getOverwrite());

        int inserted = 0, updated = 0, skipped = 0, failed = 0;
        if (req.getLines() != null) {
            for (String line : req.getLines()) {
                if (line == null || line.isBlank()) continue;
                String[] parts = line.split(",", -1);
                if (parts.length < 2) {
                    failed++;
                    continue;
                }
                String raw = parts[0].trim();
                String parsed = parts[1].trim();
                if (raw.isEmpty() || parsed.isEmpty()) {
                    failed++;
                    continue;
                }
                BigDecimal num = null;
                if (parts.length >= 3 && !parts[2].isBlank()) {
                    try {
                        num = new BigDecimal(parts[2].trim());
                    } catch (Exception ignore) {
                        /* */
                    }
                }
                String unit = parts.length >= 4 ? parts[3].trim() : null;
                if (unit != null && unit.isEmpty()) unit = null;

                LambdaQueryWrapper<SlotLookup> qw = new LambdaQueryWrapper<>();
                qw.eq(SlotLookup::getTableName, table)
                        .eq(SlotLookup::getContextKey, ctx)
                        .eq(SlotLookup::getRawChar, raw)
                        .eq(SlotLookup::getDeleted, 0);
                SlotLookup existing = mapper.selectOne(qw);
                if (existing != null) {
                    if (!overwrite) {
                        skipped++;
                        continue;
                    }
                    existing.setParsedValue(parsed);
                    existing.setNumericValue(num);
                    existing.setUnit(unit);
                    mapper.updateById(existing);
                    updated++;
                } else {
                    SlotLookup row = new SlotLookup();
                    row.setTableName(table);
                    row.setContextKey(ctx);
                    row.setRawChar(raw);
                    row.setParsedValue(parsed);
                    row.setNumericValue(num);
                    row.setUnit(unit);
                    row.setConfidence(BigDecimal.ONE);
                    row.setSource("manual");
                    row.setStatus(1);
                    row.setDeleted(0);
                    mapper.insert(row);
                    inserted++;
                }
            }
        }
        slotLookupService.reload();
        Map<String, Object> stat = new HashMap<>();
        stat.put("inserted", inserted);
        stat.put("updated", updated);
        stat.put("skipped", skipped);
        stat.put("failed", failed);
        return Result.ok(stat);
    }

    @PostMapping("/reload")
    public Result<Void> reload() {
        slotLookupService.reload();
        return Result.ok();
    }

    private void afterMutation(SlotLookup s, String action) {
        slotLookupService.reload();
        if (s != null) {
            log.info("[AdminSlotLookup] {} {}/{}/{} -> {}",
                    action, s.getTableName(), s.getContextKey(), s.getRawChar(), s.getParsedValue());
        }
    }
}
