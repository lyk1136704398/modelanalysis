package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.entity.DictBrand;
import com.modelanalysis.domain.entity.DictDeviceType;
import com.modelanalysis.domain.entity.DictSeries;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.domain.entity.NormalizationRule;
import com.modelanalysis.domain.entity.SlotLookup;
import com.modelanalysis.mapper.DictBrandMapper;
import com.modelanalysis.mapper.DictDeviceTypeMapper;
import com.modelanalysis.mapper.DictSeriesMapper;
import com.modelanalysis.mapper.ModelTemplateMapper;
import com.modelanalysis.mapper.NormalizationRuleMapper;
import com.modelanalysis.mapper.SlotLookupMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class AdminStatsController {

    private final DictBrandMapper brandMapper;
    private final DictDeviceTypeMapper deviceTypeMapper;
    private final DictSeriesMapper seriesMapper;
    private final ModelTemplateMapper templateMapper;
    private final SlotLookupMapper slotLookupMapper;
    private final NormalizationRuleMapper ruleMapper;

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview() {
        Map<String, Object> data = new LinkedHashMap<>();

        data.put("brand", brandMapper.selectCount(new LambdaQueryWrapper<DictBrand>()
                .eq(DictBrand::getDeleted, 0).eq(DictBrand::getStatus, 1)));
        data.put("deviceType", deviceTypeMapper.selectCount(new LambdaQueryWrapper<DictDeviceType>()
                .eq(DictDeviceType::getDeleted, 0).eq(DictDeviceType::getStatus, 1)));
        data.put("series", seriesMapper.selectCount(new LambdaQueryWrapper<DictSeries>()
                .eq(DictSeries::getDeleted, 0).eq(DictSeries::getStatus, 1)));

        Map<String, Long> tplByStatus = new LinkedHashMap<>();
        tplByStatus.put("draft", templateMapper.selectCount(new LambdaQueryWrapper<ModelTemplate>()
                .eq(ModelTemplate::getDeleted, 0).eq(ModelTemplate::getStatus, "draft")));
        tplByStatus.put("pending_review", templateMapper.selectCount(new LambdaQueryWrapper<ModelTemplate>()
                .eq(ModelTemplate::getDeleted, 0).eq(ModelTemplate::getStatus, "pending_review")));
        tplByStatus.put("active", templateMapper.selectCount(new LambdaQueryWrapper<ModelTemplate>()
                .eq(ModelTemplate::getDeleted, 0).eq(ModelTemplate::getStatus, "active")));
        tplByStatus.put("archived", templateMapper.selectCount(new LambdaQueryWrapper<ModelTemplate>()
                .eq(ModelTemplate::getDeleted, 0).eq(ModelTemplate::getStatus, "archived")));
        data.put("template", tplByStatus);

        data.put("slotLookup", slotLookupMapper.selectCount(new LambdaQueryWrapper<SlotLookup>()
                .eq(SlotLookup::getDeleted, 0).eq(SlotLookup::getStatus, 1)));
        data.put("normalizationRule", ruleMapper.selectCount(new LambdaQueryWrapper<NormalizationRule>()
                .eq(NormalizationRule::getDeleted, 0).eq(NormalizationRule::getStatus, "active")));

        return Result.ok(data);
    }
}
