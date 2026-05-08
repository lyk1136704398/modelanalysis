package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.util.JsonFieldSanitizer;
import com.modelanalysis.domain.entity.DictBrand;
import com.modelanalysis.mapper.DictBrandMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/brand")
@RequiredArgsConstructor
public class AdminBrandController {

    private final DictBrandMapper mapper;
    private final ObjectMapper json = new ObjectMapper();

    @GetMapping("/page")
    public Result<PageResult<DictBrand>> page(PageQuery q) {
        LambdaQueryWrapper<DictBrand> w = new LambdaQueryWrapper<>();
        w.eq(DictBrand::getDeleted, 0);
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(DictBrand::getBrandCode, k)
                    .or().like(DictBrand::getBrandNameCn, k)
                    .or().like(DictBrand::getBrandNameEn, k));
        }
        w.orderByAsc(DictBrand::getBrandCode);
        Page<DictBrand> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    @GetMapping("/list")
    public Result<List<DictBrand>> list() {
        LambdaQueryWrapper<DictBrand> w = new LambdaQueryWrapper<>();
        w.eq(DictBrand::getDeleted, 0).eq(DictBrand::getStatus, 1)
                .orderByAsc(DictBrand::getBrandCode);
        return Result.ok(mapper.selectList(w));
    }

    @GetMapping("/{id}")
    public Result<DictBrand> get(@PathVariable Long id) {
        return Result.ok(mapper.selectById(id));
    }

    @PostMapping
    public Result<DictBrand> create(@Valid @RequestBody DictBrand body) {
        JsonFieldSanitizer.sanitize(json, "aliases", body::getAliases, body::setAliases);
        body.setId(null);
        body.setDeleted(0);
        if (body.getStatus() == null) body.setStatus(1);
        mapper.insert(body);
        return Result.ok(body);
    }

    @PutMapping("/{id}")
    public Result<DictBrand> update(@PathVariable Long id, @Valid @RequestBody DictBrand body) {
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
