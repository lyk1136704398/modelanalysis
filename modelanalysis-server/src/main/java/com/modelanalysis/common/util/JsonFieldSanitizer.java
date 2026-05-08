package com.modelanalysis.common.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.exception.BizException;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * MySQL JSON 列的安全工具：
 * <ul>
 *     <li>{@link #blankToNull(String)} —— 空串 / 全空白 → null（避免 MySQL 抛 "The document is empty."）</li>
 *     <li>{@link #assertJsonOrNull(ObjectMapper, String, String)} —— 校验非空值是否为合法 JSON，提前拦截</li>
 *     <li>{@link #sanitize(ObjectMapper, String, Supplier, Consumer)} —— get-validate-set 三件套，便于在控制器里成行调用</li>
 * </ul>
 *
 * <p>典型用法（在 admin 控制器 create/update 里）：
 * <pre>
 *   JsonFieldSanitizer.sanitize(json, "aliases", body::getAliases, body::setAliases);
 * </pre>
 */
public final class JsonFieldSanitizer {

    private JsonFieldSanitizer() {
    }

    public static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    public static void assertJsonOrNull(ObjectMapper json, String fieldName, String value) {
        if (value == null) return;
        try {
            json.readTree(value);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    fieldName + " is not valid JSON: " + ex.getMessage());
        }
    }

    /**
     * 把字段值规约为 null 或合法 JSON。
     */
    public static void sanitize(ObjectMapper json, String fieldName,
                                Supplier<String> getter, Consumer<String> setter) {
        String v = blankToNull(getter.get());
        assertJsonOrNull(json, fieldName, v);
        setter.accept(v);
    }
}
