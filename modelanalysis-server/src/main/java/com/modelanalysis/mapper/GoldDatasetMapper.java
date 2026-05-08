package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.GoldDataset;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface GoldDatasetMapper extends BaseMapper<GoldDataset> {

    /**
     * 按系列分组统计：每系列的样本量与各 parse_status 计数。
     * 返回字段：series_label, total, parsed, partial, failed, mismatch, pending
     */
    @Select("SELECT " +
            "  COALESCE(NULLIF(series_label, ''), '(unknown)') AS series_label, " +
            "  COUNT(*) AS total, " +
            "  SUM(CASE WHEN parse_status = 'parsed'   THEN 1 ELSE 0 END) AS parsed, " +
            "  SUM(CASE WHEN parse_status = 'partial'  THEN 1 ELSE 0 END) AS partial, " +
            "  SUM(CASE WHEN parse_status = 'failed'   THEN 1 ELSE 0 END) AS failed, " +
            "  SUM(CASE WHEN parse_status = 'mismatch' THEN 1 ELSE 0 END) AS mismatch, " +
            "  SUM(CASE WHEN parse_status = 'pending'  THEN 1 ELSE 0 END) AS pending " +
            "FROM gold_dataset " +
            "GROUP BY series_label " +
            "ORDER BY total DESC")
    List<Map<String, Object>> statsBySeries();

    /** 全局状态计数 */
    @Select("SELECT parse_status AS status, COUNT(*) AS cnt " +
            "FROM gold_dataset GROUP BY parse_status")
    List<Map<String, Object>> statsByStatus();

    /** 全表行数 */
    @Select("SELECT COUNT(*) FROM gold_dataset")
    long countAll();
}
