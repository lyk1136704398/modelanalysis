package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dict_brand")
public class DictBrand {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String brandCode;
    private String brandNameCn;
    private String brandNameEn;
    /** JSON 数组 */
    private String aliases;
    private String country;
    private String remark;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}
