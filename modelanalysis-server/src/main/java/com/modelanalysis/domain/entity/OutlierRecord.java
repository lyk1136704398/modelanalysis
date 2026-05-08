package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 异常样本记录，对应表 {@code outlier_record}。
 *
 * <p>用于沉淀「LLM 兜底失败 / 解析无任何通道命中 / 字典冲突」等可疑样本，
 * 作为后续 W3 重跑、字典扩充、规则候选挖掘的源数据。</p>
 */
@Data
@TableName("outlier_record")
public class OutlierRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String jobCode;
    private String raw;
    /** {@code llm_unknown / llm_fail / no_template / pattern_mismatch / lookup_conflict / ...} */
    private String reason;
    /** JSON：附加 detail（normalized、hintBrand/hintSeries、错误信息、LLM 输出片段...）*/
    private String detail;
    /** {@code pending / reviewed / dropped / repaired} */
    private String status;
    private String reviewer;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
}
