package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.OutlierRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface OutlierRecordMapper extends BaseMapper<OutlierRecord> {

    /** 按 reason 聚合统计，用于 admin 监控异常分布。 */
    @Select("SELECT reason, COUNT(*) AS cnt FROM outlier_record " +
            "WHERE status = 'pending' GROUP BY reason ORDER BY cnt DESC")
    List<Map<String, Object>> statsByReason();
}
