package com.modelanalysis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.modelanalysis.domain.entity.StandardClassify;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface StandardClassifyMapper extends BaseMapper<StandardClassify> {

    /** 按名称模糊匹配（用于 stName → classify_id 映射） */
    @Select("SELECT * FROM t_standardclassify WHERE (deleteFlag = 0 OR deleteFlag IS NULL) AND name = #{name} LIMIT 1")
    StandardClassify findByName(String name);

    /** 精确匹配失败时，尝试 LIKE '%name%' 返回候选 */
    @Select("SELECT * FROM t_standardclassify WHERE (deleteFlag = 0 OR deleteFlag IS NULL) AND name LIKE CONCAT('%', #{keyword}, '%') LIMIT 5")
    List<StandardClassify> findByNameLike(String keyword);

    /** 全量查询（用于下拉，替代 dict_device_type） */
    @Select("SELECT * FROM t_standardclassify WHERE (deleteFlag = 0 OR deleteFlag IS NULL) ORDER BY name")
    List<StandardClassify> findAll();
}
