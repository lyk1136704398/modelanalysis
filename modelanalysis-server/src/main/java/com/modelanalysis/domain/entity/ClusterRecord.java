package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * S1 聚类输出：每个簇一条记录。
 */
@Data
@TableName("cluster_record")
public class ClusterRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String jobCode;
    private String clusterId;
    /** 结构签名（如 LDLSLD） */
    private String signature;
    private Integer size;
    private String brandMajority;
    private String seriesMajority;
    private String deviceMajority;
    /** JSON 数组：簇内 gold_dataset.id 列表 */
    private String sampleIds;
    /** 代表样本（取簇内第一个 raw 字符串） */
    private String centroidText;
    /** JSON：聚类指标，如 {avg_distance, max_distance, ...} */
    private String metrics;

    private LocalDateTime createdAt;
}
