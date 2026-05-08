package com.modelanalysis.common.api;

import lombok.Data;

/** 通用分页查询参数。其它过滤字段由各 Controller 自带 DTO 扩展。 */
@Data
public class PageQuery {
    private Integer page = 1;
    private Integer size = 20;
    /** 模糊关键词（具体字段由各 Service 决定） */
    private String keyword;

    public int safePage() {
        return page == null || page < 1 ? 1 : page;
    }

    public int safeSize() {
        if (size == null || size < 1) return 20;
        return Math.min(size, 200);
    }
}
