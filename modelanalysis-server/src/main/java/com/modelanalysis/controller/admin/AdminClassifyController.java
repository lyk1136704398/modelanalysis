package com.modelanalysis.controller.admin;

import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.entity.StandardClassify;
import com.modelanalysis.mapper.StandardClassifyMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 物料标准分类（t_standardclassify）对外接口。
 * 替代原 dict_device_type 作为设备类型下拉数据源。
 */
@RestController
@RequestMapping("/api/admin/classify")
@RequiredArgsConstructor
public class AdminClassifyController {

    private final StandardClassifyMapper mapper;

    /** 全量列表（用于下拉选择） */
    @GetMapping("/list")
    public Result<List<StandardClassify>> list() {
        return Result.ok(mapper.findAll());
    }

    /** 关键字搜索（用于模糊选择） */
    @GetMapping("/search")
    public Result<List<StandardClassify>> search(@RequestParam String keyword) {
        return Result.ok(mapper.findByNameLike(keyword));
    }
}
