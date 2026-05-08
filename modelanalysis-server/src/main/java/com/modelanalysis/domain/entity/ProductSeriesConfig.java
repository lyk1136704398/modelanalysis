package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("product_series_config")
public class ProductSeriesConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String seriesPrefix;
    private String sName;
    private String stName;
    /** 原始导入的 JSON 全文 */
    private String configJson;
    /** 生成的 model_template.template_code */
    private String templateCode;
    private Integer status;
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Version
    private Integer version;
}
