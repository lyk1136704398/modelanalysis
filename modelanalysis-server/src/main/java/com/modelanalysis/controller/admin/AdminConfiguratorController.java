package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.entity.ProductSeriesConfig;
import com.modelanalysis.mapper.ProductSeriesConfigMapper;
import com.modelanalysis.runtime.configurator.ConfiguratorImportService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import java.util.List;

/**
 * 系列配置 JSON 导入接口。
 *
 * <ul>
 *   <li>{@code POST /api/admin/configurator/import} 导入 JSON → 生成 model_template + slot_lookup</li>
 *   <li>{@code GET  /api/admin/configurator/list}   已导入的系列配置列表</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/admin/configurator")
@RequiredArgsConstructor
public class AdminConfiguratorController {

    private final ConfiguratorImportService importService;
    private final ProductSeriesConfigMapper configMapper;

    /**
     * 导入系列配置 JSON。
     * 请求体直接传原始 JSON 字符串（Content-Type: application/json）。
     */
    @PostMapping("/import")
    public Result<ConfiguratorImportService.ImportResult> importConfig(
            HttpServletRequest request) throws IOException {
        String rawJson = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        ConfiguratorImportService.ImportResult r = importService.importConfig(rawJson);
        if (r.error != null) {
            return Result.fail(ErrorCode.PARAM_INVALID, r.error);
        }
        return Result.ok(r);
    }

    /** 已导入的系列配置列表（按创建时间倒序） */
    @GetMapping("/list")
    public Result<List<ProductSeriesConfig>> list() {
        LambdaQueryWrapper<ProductSeriesConfig> q = new LambdaQueryWrapper<>();
        q.eq(ProductSeriesConfig::getStatus, 1).orderByDesc(ProductSeriesConfig::getCreatedAt);
        return Result.ok(configMapper.selectList(q));
    }
}
