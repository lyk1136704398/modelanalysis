package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.ProductSeriesConfig;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProductSeriesConfigMapper extends BaseMapper<ProductSeriesConfig> {

    /** 物理删除指定 series_prefix + s_name 的所有行（包括已软删除行），用于重新导入前清理 */
    @Delete("DELETE FROM product_series_config WHERE series_prefix = #{seriesPrefix} AND s_name = #{sName}")
    int hardDeleteByPrefixAndName(@Param("seriesPrefix") String seriesPrefix,
                                  @Param("sName") String sName);
}
