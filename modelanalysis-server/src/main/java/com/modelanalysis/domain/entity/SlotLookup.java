package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("slot_lookup")
public class SlotLookup {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String tableName;
    private String contextKey;
    private String rawChar;
    private String parsedValue;
    private BigDecimal numericValue;
    private String unit;
    private BigDecimal confidence;
    private String source;
    private String remark;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}
