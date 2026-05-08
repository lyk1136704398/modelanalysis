package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("model_template")
public class ModelTemplate {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String templateCode;
    private String brandCode;
    private String seriesCode;
    private String deviceTypeCode;
    private String templateSignature;
    /** JSON: {regex, segments:[...]} */
    private String templateStruct;
    private String requiredSlots;
    private String exampleInputs;
    private String status;
    private BigDecimal grayRatio;
    private String source;
    private Long sourceClusterId;
    private Integer support;
    private BigDecimal confidence;
    private String remark;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}
