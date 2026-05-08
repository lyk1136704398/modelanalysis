package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("dict_unit")
public class DictUnit {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String unitCode;
    private String unitName;
    private String category;
    private String baseUnit;
    private BigDecimal factor;
    private String aliases;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}
