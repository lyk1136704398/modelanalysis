package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.entity.GoldDataset;
import com.modelanalysis.mapper.GoldDatasetMapper;
import com.modelanalysis.runtime.gold.GoldBulkImportService;
import com.modelanalysis.runtime.gold.GoldDatasetService;
import com.modelanalysis.runtime.l2.TemplateRegistry;
import com.alibaba.excel.EasyExcel;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 金标数据集管理：列表查询 / 详情 / 单条解析 / 批量解析 / 按系列统计。
 */
@RestController
@RequestMapping("/api/admin/gold")
@RequiredArgsConstructor
public class AdminGoldController {

    private final GoldDatasetMapper mapper;
    private final GoldDatasetService service;
    private final TemplateRegistry templateRegistry;
    private final GoldBulkImportService bulkImportService;

    /** 分页 + 多条件过滤 */
    @GetMapping("/page")
    public Result<PageResult<GoldDataset>> page(PageQuery q,
                                                @RequestParam(required = false) String series,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(required = false) String brand,
                                                @RequestParam(required = false) String templateCode) {
        LambdaQueryWrapper<GoldDataset> w = buildFilter(q.getKeyword(), series, status, brand, templateCode);
        w.orderByAsc(GoldDataset::getId);
        Page<GoldDataset> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    /**
     * 按当前筛选条件一次性删除所有匹配记录（物理删除）。
     * 返回实际删除行数，前端据此提示用户。
     */
    @DeleteMapping("/by-filter")
    public Result<Long> deleteByFilter(
            @RequestParam(required = false) String series,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String templateCode) {
        LambdaQueryWrapper<GoldDataset> w = buildFilter(keyword, series, status, brand, templateCode);
        long deleted = mapper.delete(w);
        return Result.ok(deleted);
    }

    /**
     * 公共过滤条件构建。series="(unknown)" 时匹配 series_label IS NULL OR = ''。
     */
    private static LambdaQueryWrapper<GoldDataset> buildFilter(
            String keyword, String series, String status, String brand, String templateCode) {
        LambdaQueryWrapper<GoldDataset> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(c -> c.like(GoldDataset::getModelCode, k)
                    .or().like(GoldDataset::getMaterialName, k)
                    .or().like(GoldDataset::getSeriesLabel, k));
        }
        if (series != null && !series.isBlank()) {
            if ("(unknown)".equals(series)) {
                w.and(c -> c.isNull(GoldDataset::getSeriesLabel).or().eq(GoldDataset::getSeriesLabel, ""));
            } else {
                w.eq(GoldDataset::getSeriesLabel, series);
            }
        }
        if (status != null && !status.isBlank()) {
            w.eq(GoldDataset::getParseStatus, status);
        }
        if (brand != null && !brand.isBlank()) {
            w.eq(GoldDataset::getBrandHint, brand);
        }
        if (templateCode != null && !templateCode.isBlank()) {
            w.eq(GoldDataset::getParseTemplateCode, templateCode);
        }
        return w;
    }

    @GetMapping("/{id}")
    public Result<GoldDataset> get(@PathVariable Long id) {
        return Result.ok(mapper.selectById(id));
    }

    /** 单条跑解析 */
    @PostMapping("/{id}/run-parse")
    public Result<GoldDatasetService.ParseOutcome> parseOne(@PathVariable Long id,
                                                            HttpServletRequest http) {
        return Result.ok(service.parseOne(id, clientIp(http)));
    }

    /** 批量跑解析 */
    @PostMapping("/run-parse")
    public Result<GoldDatasetService.BatchSummary> runBatch(@RequestParam(required = false) String status,
                                                            @RequestParam(defaultValue = "200") Integer limit,
                                                            HttpServletRequest http) {
        return Result.ok(service.runBatch(status, limit == null ? 200 : limit, clientIp(http)));
    }

    /** 全表统计：按状态 + 按系列 + active 模板数 */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", mapper.countAll());
        out.put("activeTemplateCount", templateRegistry.all().size());

        // 按状态
        List<Map<String, Object>> byStatus = mapper.statsByStatus();
        Map<String, Long> statusMap = new LinkedHashMap<>();
        for (String s : List.of("pending", "parsed", "partial", "mismatch", "failed")) {
            statusMap.put(s, 0L);
        }
        for (Map<String, Object> m : byStatus) {
            Object key = m.get("status");
            Object cnt = m.get("cnt");
            if (key != null && cnt instanceof Number n) {
                statusMap.put(key.toString(), n.longValue());
            }
        }
        out.put("byStatus", statusMap);

        // 按系列
        out.put("bySeries", mapper.statsBySeries());
        return Result.ok(out);
    }

    /** 全部 series_label 列表（用于前端下拉） */
    @GetMapping("/series-list")
    public Result<List<String>> seriesList() {
        List<Map<String, Object>> rows = mapper.statsBySeries();
        return Result.ok(rows.stream()
                .map(m -> String.valueOf(m.get("series_label")))
                .toList());
    }

    /**
     * 模板命中诊断：列出所有 active 模板对这一行的检查情况。
     * <p>
     * 用于查清「为什么 X 模板没匹配上 Y 行」—— 打印 hintBrand / hintSeries 过滤结果、regex 命中结果。
     */
    @GetMapping("/{id}/diagnose")
    public Result<Map<String, Object>> diagnose(@PathVariable Long id) {
        return Result.ok(service.diagnose(id));
    }

    /**
     * 下载上传模板（Excel 格式，含列头 + 一行示例数据）。
     */
    @GetMapping("/template")
    public void downloadTemplate(HttpServletResponse response) throws IOException {
        String fileName = URLEncoder.encode("金标上传模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + fileName);
        response.setHeader("Access-Control-Expose-Headers", "Content-Disposition");

        // 列头（中文，与 CN_HEADER_ALIASES 对应）
        List<List<String>> head = List.of(
                List.of("型号"),
                List.of("物料名称"),
                List.of("品牌"),
                List.of("系列"),
                List.of("分断能力"),
                List.of("壳架电流"),
                List.of("极数"),
                List.of("额定电流"),
                List.of("电压"),
                List.of("脱扣曲线"),
                List.of("漏电极数"),
                List.of("金标JSON"),
                List.of("来源文件")
        );

        // 示例行（帮助用户理解格式）
        List<List<Object>> data = List.of(
                List.of("iC65N C16 1P", "施耐德微型断路器", "schneider", "iC65", "N", "", "1P", "16", "", "C", "", "", "示例数据.xlsx")
        );

        EasyExcel.write(response.getOutputStream())
                .head(head)
                .sheet("金标数据")
                .doWrite(data);
    }

    /**
     * 批量上传金标（Excel 文件，.xlsx）。基于 EasyExcel 解析。
     *
     * <p>第一行为列头（中文/英文均可），必填列 <code>model_code</code>（或中文「型号」）。
     * 其他可选列：<code>material_name, brand_hint, series_label, breaking_label,
     * frame_current_label, poles_label, current_label, voltage_label, curve_label,
     * rcd_poles_label, gold_slots_json, source_file</code>。</p>
     */
    @PostMapping("/upload")
    public Result<GoldBulkImportService.ImportReport> upload(@RequestParam("file") MultipartFile file)
            throws java.io.IOException {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (!name.toLowerCase().endsWith(".xlsx") && !name.toLowerCase().endsWith(".xls")) {
            throw new com.modelanalysis.common.exception.BizException(
                    com.modelanalysis.common.api.ErrorCode.PARAM_INVALID,
                    "仅支持 .xlsx / .xls 文件，当前文件名: " + name);
        }
        try (java.io.InputStream in = file.getInputStream()) {
            GoldBulkImportService.ImportReport report = bulkImportService.importExcel(in, name);
            return Result.ok(report);
        }
    }

    /** 删除单条金标记录（物理删除）。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        mapper.deleteById(id);
        return Result.ok();
    }

    /** 批量删除金标记录（物理删除），请求体为 id 数组。 */
    @DeleteMapping("/batch")
    public Result<Void> batchDelete(@RequestBody List<Long> ids) {
        if (ids != null && !ids.isEmpty()) {
            mapper.deleteBatchIds(ids);
        }
        return Result.ok();
    }

    private static String clientIp(HttpServletRequest req) {
        String h = req.getHeader("X-Forwarded-For");
        if (h != null && !h.isBlank()) {
            int comma = h.indexOf(',');
            return (comma > 0 ? h.substring(0, comma) : h).trim();
        }
        return req.getRemoteAddr();
    }
}
