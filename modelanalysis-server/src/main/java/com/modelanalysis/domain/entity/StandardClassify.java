package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 物料标准分类（t_standardclassify）。
 */
@Data
@TableName("t_standardclassify")
public class StandardClassify {

    @TableId
    private String id;

    private String parentId;
    private String name;
    private String businessCode;
    private Integer deleteFlag;
}
