package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.util.JsonFieldSanitizer;
import com.modelanalysis.domain.entity.DictDeviceType;
import com.modelanalysis.mapper.DictDeviceTypeMapper;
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
@RequestMapping("/api/admin/device-type")
@RequiredArgsConstructor
public class AdminDeviceTypeController {

    private final DictDeviceTypeMapper mapper;
    private final ObjectMapper json = new ObjectMapper();

    @GetMapping("/page")
    public Result<PageResult<DictDeviceType>> page(PageQuery q) {
        LambdaQueryWrapper<DictDeviceType> w = new LambdaQueryWrapper<>();
        w.eq(DictDeviceType::getDeleted, 0);
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(DictDeviceType::getTypeCode, k)
                    .or().like(DictDeviceType::getTypeNameCn, k)
                    .or().like(DictDeviceType::getTypeNameEn, k));
        }
        w.orderByAsc(DictDeviceType::getTypeCode);
        Page<DictDeviceType> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    @GetMapping("/list")
    public Result<List<DictDeviceType>> list() {
        LambdaQueryWrapper<DictDeviceType> w = new LambdaQueryWrapper<>();
        w.eq(DictDeviceType::getDeleted, 0).eq(DictDeviceType::getStatus, 1)
                .orderByAsc(DictDeviceType::getTypeCode);
        return Result.ok(mapper.selectList(w));
    }

    @GetMapping("/{id}")
    public Result<DictDeviceType> get(@PathVariable Long id) {
        return Result.ok(mapper.selectById(id));
    }

    @PostMapping
    public Result<DictDeviceType> create(@Valid @RequestBody DictDeviceType body) {
        JsonFieldSanitizer.sanitize(json, "aliases", body::getAliases, body::setAliases);
        body.setId(null);
        body.setDeleted(0);
        if (body.getStatus() == null) body.setStatus(1);
        mapper.insert(body);
        return Result.ok(body);
    }

    @PutMapping("/{id}")
    public Result<DictDeviceType> update(@PathVariable Long id, @Valid @RequestBody DictDeviceType body) {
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
