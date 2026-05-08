package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.LlmCallLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface LlmCallLogMapper extends BaseMapper<LlmCallLog> {

    /** 简单聚合：按 status 统计，用于 admin 监控面板。 */
    @Select("SELECT status, COUNT(*) AS cnt, COALESCE(SUM(input_tokens), 0) AS in_tokens, " +
            "       COALESCE(SUM(output_tokens), 0) AS out_tokens, " +
            "       COALESCE(AVG(latency_ms), 0) AS avg_latency " +
            "FROM llm_call_log GROUP BY status")
    List<Map<String, Object>> statsByStatus();
}
