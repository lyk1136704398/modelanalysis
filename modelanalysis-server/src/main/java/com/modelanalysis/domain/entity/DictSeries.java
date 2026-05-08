package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dict_series")
public class DictSeries {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String seriesCode;
    private String brandCode;
    private String deviceTypeCode;
    private String seriesNameCn;
    private String seriesNameEn;
    private Integer caseSensitive;
    /** JSON 数组 */
    private String aliases;
    private String remark;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}
