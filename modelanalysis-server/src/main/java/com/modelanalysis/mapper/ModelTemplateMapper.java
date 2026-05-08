package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.ModelTemplate;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ModelTemplateMapper extends BaseMapper<ModelTemplate> {

    /** 物理删除指定 template_code + source 的所有行（包括已软删除行），用于重新导入前清理唯一键 */
    @Delete("DELETE FROM model_template WHERE template_code = #{templateCode} AND source = #{source}")
    int hardDeleteByCodeAndSource(@Param("templateCode") String templateCode,
                                  @Param("source") String source);
}
