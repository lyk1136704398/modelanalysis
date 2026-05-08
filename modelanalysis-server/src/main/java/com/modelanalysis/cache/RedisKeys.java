package com.modelanalysis.cache;

/**
 * Redis Key 命名空间。所有写 Redis 的代码必须通过此处方法构造 Key，避免散落的字符串拼接。
 */
public final class RedisKeys {

    private RedisKeys() {}

    private static final String SEP = ":";
    private static final String NS = "ma";

    /** L1 规范化结果缓存：md5(raw) → NormalizeResult */
    public static String normResult(String md5) {
        return NS + ":norm:result:" + md5;
    }

    /** 规范化规则全量快照（按 phase 分组） */
    public static String normRulesByPhase(String phase) {
        return NS + ":norm:rules:" + phase;
    }

    /** 规范化规则更新事件 channel */
    public static String normRuleUpdatedChannel() {
        return NS + ":norm:rule:updated";
    }

    /** 模板热缓存：tpl:hot:{brand} */
    public static String tplHotByBrand(String brandCode) {
        return NS + ":tpl:hot:" + brandCode;
    }

    /** slot_lookup 表全量缓存：slot:lookup:{table_name} */
    public static String slotLookupByTable(String tableName) {
        return NS + ":slot:lookup:" + tableName;
    }

    /** 字典缓存：dict:{type}（brand/device_type/unit/series/attribute） */
    public static String dictByType(String type) {
        return NS + ":dict:" + type;
    }

    /** 向量索引版本号 */
    public static String vectorIndexVersion() {
        return NS + ":vec:idx:version";
    }

    /** 解析请求级幂等：raw_md5 → traceId */
    public static String parseIdem(String md5) {
        return NS + ":parse:idem:" + md5;
    }

    /** LLM 调用预算（日级）：llm:budget:{date}:rmb */
    public static String llmBudgetDaily(String yyyymmdd) {
        return NS + ":llm:budget:" + yyyymmdd;
    }

    /** 反馈队列长度（用于回压保护） */
    public static String feedbackBacklog() {
        return NS + ":feedback:backlog";
    }

    /** 用户登录 token：token:{token} */
    public static String userToken(String token) {
        return NS + ":token:" + token;
    }
}
