package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 金标数据集（gold dataset）—— 解析对账与回归测试。
 * <p>
 * 与字典/模板/slot_lookup 隔离，仅作为 ground-truth 用于度量解析覆盖率。
 */
@Data
@TableName("gold_dataset")
public class GoldDataset {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 来源文件名，如 微型断路器-1000.xlsx */
    private String sourceFile;
    /** 原表行号（1-based） */
    private Integer rowNo;

    // ===== 输入与原始字段 =====
    private String materialName;
    private String modelCode;

    // ===== 金标 slot =====
    private String seriesLabel;
    private String breakingLabel;
    private String frameCurrentLabel;
    private String polesLabel;
    private String currentLabel;
    private String voltageLabel;
    private String curveLabel;
    private String rcdPolesLabel;

    /** 整理后的金标 slot 字典（JSON 字符串） */
    private String goldSlotsJson;

    /** 通过 series→brand 映射推断 */
    private String brandHint;

    // ===== 解析结果与对账 =====
    /** pending|parsed|partial|failed|mismatch|manual_fixed */
    private String parseStatus;
    private String parseTemplateCode;
    private BigDecimal parseConfidence;
    private String parseResultJson;
    private String parseDiffJson;
    private String parseError;
    private LocalDateTime parseAt;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
