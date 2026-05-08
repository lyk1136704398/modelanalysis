package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("parse_request_log")
public class ParseRequestLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String traceId;
    private String raw;
    private String normalized;
    private Long templateId;
    private String templateCode;
    private Integer resultCode;
    private String resultMessage;
    @TableField("segments_json")
    private String segmentsJson;
    private String channel;
    private Integer totalMs;
    private String clientIp;
    private String userId;
    private LocalDateTime createdAt;
}
