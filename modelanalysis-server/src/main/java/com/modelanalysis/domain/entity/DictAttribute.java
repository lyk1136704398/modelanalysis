package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dict_attribute")
public class DictAttribute {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String attrCode;
    private String attrNameCn;
    private String attrNameEn;
    private String dataType;
    private String unitCode;
    private String enumValues;
    private Integer caseSensitive;
    private Integer isRequired;
    private String aliases;
    private String description;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}
