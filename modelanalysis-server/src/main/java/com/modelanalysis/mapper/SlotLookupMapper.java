package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.SlotLookup;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SlotLookupMapper extends BaseMapper<SlotLookup> {

    /** 物理删除指定 table_name + source 的所有行（包括已软删除行），用于重新导入前清理唯一键 */
    @Delete("DELETE FROM slot_lookup WHERE table_name = #{tableName} AND source = #{source}")
    int hardDeleteByTableAndSource(@Param("tableName") String tableName,
                                   @Param("source") String source);
}
