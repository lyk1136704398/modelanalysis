package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.util.JsonFieldSanitizer;
import com.modelanalysis.domain.entity.DictSeries;
import com.modelanalysis.mapper.DictSeriesMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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

@RestController
@RequestMapping("/api/admin/series")
@RequiredArgsConstructor
public class AdminSeriesController {

    private final DictSeriesMapper mapper;
    private final ObjectMapper json = new ObjectMapper();

    @GetMapping("/page")
    public Result<PageResult<DictSeries>> page(PageQuery q,
                                               @RequestParam(required = false) String brandCode,
                                               @RequestParam(required = false) String deviceTypeCode) {
        LambdaQueryWrapper<DictSeries> w = new LambdaQueryWrapper<>();
        w.eq(DictSeries::getDeleted, 0);
        if (brandCode != null && !brandCode.isBlank()) {
            w.eq(DictSeries::getBrandCode, brandCode);
        }
        if (deviceTypeCode != null && !deviceTypeCode.isBlank()) {
            w.eq(DictSeries::getDeviceTypeCode, deviceTypeCode);
        }
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(DictSeries::getSeriesCode, k)
                    .or().like(DictSeries::getSeriesNameCn, k)
                    .or().like(DictSeries::getSeriesNameEn, k));
        }
        w.orderByAsc(DictSeries::getBrandCode).orderByAsc(DictSeries::getSeriesCode);
        Page<DictSeries> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    @GetMapping("/list")
    public Result<List<DictSeries>> list(@RequestParam(required = false) String brandCode) {
        LambdaQueryWrapper<DictSeries> w = new LambdaQueryWrapper<>();
        w.eq(DictSeries::getDeleted, 0).eq(DictSeries::getStatus, 1);
        if (brandCode != null && !brandCode.isBlank()) {
            w.eq(DictSeries::getBrandCode, brandCode);
        }
        w.orderByAsc(DictSeries::getBrandCode).orderByAsc(DictSeries::getSeriesCode);
        return Result.ok(mapper.selectList(w));
    }

    @GetMapping("/{id}")
    public Result<DictSeries> get(@PathVariable Long id) {
        return Result.ok(mapper.selectById(id));
    }

    @PostMapping
    public Result<DictSeries> create(@Valid @RequestBody DictSeries body) {
        JsonFieldSanitizer.sanitize(json, "aliases", body::getAliases, body::setAliases);
        body.setId(null);
        body.setDeleted(0);
        if (body.getStatus() == null) body.setStatus(1);
        mapper.insert(body);
        return Result.ok(body);
    }

    @PutMapping("/{id}")
    public Result<DictSeries> update(@PathVariable Long id, @Valid @RequestBody DictSeries body) {
        JsonFieldSanitizer.sanitize(json, "aliases", body::getAliases, body::setAliases);
        body.setId(id);
        mapper.updateById(body);
        return Result.ok(mapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        mapper.deleteById(id);
        return Result.ok();
    }
}
