package com.modelanalysis.runtime.configurator;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.domain.entity.ProductSeriesConfig;
import com.modelanalysis.domain.entity.SlotLookup;
import com.modelanalysis.domain.entity.StandardClassify;
import com.modelanalysis.mapper.ModelTemplateMapper;
import com.modelanalysis.mapper.ProductSeriesConfigMapper;
import com.modelanalysis.mapper.SlotLookupMapper;
import com.modelanalysis.mapper.StandardClassifyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 系列配置 JSON → model_template + slot_lookup 导入服务。
 *
 * <p>核心流程：
 * <ol>
 *   <li>解析 JSON → {@link ConfiguratorJson}</li>
 *   <li>遍历 {@code attribute_list}（relName=1 才参与型号码）构建正则字符串</li>
 *   <li>构建 template_struct JSON（segments 含 groupName + table 引用）</li>
 *   <li>向 {@code slot_lookup} 写入每个属性的枚举映射</li>
 *   <li>保存 {@code model_template}（draft 状态）和 {@code product_series_config}</li>
 * </ol>
 *
 * <p><b>空白处理</b>：{@code SegmentParser} 匹配前会 strip 所有空格，因此 connectChar
 * 里的空格在正则中忽略，仅保留其余字面量（如 "分励电压:"）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConfiguratorImportService {

    private final ModelTemplateMapper templateMapper;
    private final SlotLookupMapper slotLookupMapper;
    private final ProductSeriesConfigMapper configMapper;
    private final StandardClassifyMapper classifyMapper;
    private static final ObjectMapper json = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
            .enable(JsonReadFeature.ALLOW_SINGLE_QUOTES)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @lombok.Data
    public static class ImportResult {
        public String templateCode;
        public String regex;
        public String error;
        public int slotLookupRows;
    }

    @Transactional
    public ImportResult importConfig(String rawJson) {
        ImportResult result = new ImportResult();
        ConfiguratorJson cfg;
        try {
            cfg = json.readValue(rawJson, ConfiguratorJson.class);
        } catch (Exception ex) {
            result.error = "JSON 解析失败: " + ex.getMessage();
            return result;
        }

        String prefix = cfg.getSeriesPrefix() == null ? "" : cfg.getSeriesPrefix().trim();
        List<ConfiguratorJson.AttributeDef> attrs = cfg.getAttributeList() == null
                ? Collections.emptyList() : cfg.getAttributeList();

        // 1. 构建正则
        String regex = buildRegex(prefix, attrs);
        result.regex = regex;
        // 验证正则合法性
        try {
            Pattern.compile(regex);
        } catch (Exception ex) {
            result.error = "生成的正则不合法: " + ex.getMessage() + " | regex=" + regex;
            return result;
        }

        // 2. 构建 template_struct segments
        List<Map<String, Object>> segments = buildSegments(prefix, attrs, cfg.getCustomInfo(), cfg.getRel());
        Map<String, Object> templateStruct = new LinkedHashMap<>();
        templateStruct.put("regex", regex);
        templateStruct.put("segments", segments);
        String structJson;
        try {
            structJson = json.writeValueAsString(templateStruct);
        } catch (Exception ex) {
            result.error = "template_struct 序列化失败: " + ex.getMessage();
            return result;
        }

        // 3. 写入 slot_lookup
        int lookupRows = generateMainLookups(prefix, attrs);
        lookupRows += generateRelLookup(prefix, cfg.getRel(), attrs);
        result.slotLookupRows = lookupRows;

        // 4. 生成 templateCode
        String templateCode = buildTemplateCode(cfg);
        result.templateCode = templateCode;

        // 5. 硬删除同 template_code 的旧记录再插入（软删行仍占 uk_template_code 唯一键）
        templateMapper.hardDeleteByCodeAndSource(templateCode, "configurator");
        ModelTemplate tmpl = new ModelTemplate();
        // 用 stName 精确/模糊匹配 t_standardclassify，取 id 作为 device_type_code
        String deviceTypeCode = resolveDeviceTypeCode(cfg.getStName());

        tmpl.setTemplateCode(templateCode);
        tmpl.setBrandCode("");
        tmpl.setSeriesCode(cfg.getSName() != null ? cfg.getSName() : prefix);
        tmpl.setDeviceTypeCode(deviceTypeCode);
        tmpl.setTemplateStruct(structJson);
        tmpl.setStatus("draft");
        tmpl.setSource("configurator");
        tmpl.setRemark(cfg.getProduction());
        tmpl.setCreatedAt(LocalDateTime.now());
        tmpl.setUpdatedAt(LocalDateTime.now());
        tmpl.setDeleted(0);
        tmpl.setVersion(0);
        templateMapper.insert(tmpl);

        // 6. 保存原始配置（硬删除旧行）
        configMapper.hardDeleteByPrefixAndName(prefix, cfg.getSName());
        ProductSeriesConfig cfgRow = new ProductSeriesConfig();
        cfgRow.setSeriesPrefix(prefix);
        cfgRow.setSName(cfg.getSName());
        cfgRow.setStName(cfg.getStName());
        cfgRow.setConfigJson(rawJson);
        cfgRow.setTemplateCode(templateCode);
        cfgRow.setStatus(1);
        cfgRow.setDeleted(0);
        cfgRow.setVersion(0);
        cfgRow.setCreatedAt(LocalDateTime.now());
        cfgRow.setUpdatedAt(LocalDateTime.now());
        configMapper.insert(cfgRow);

        log.info("[ConfiguratorImport] templateCode={} regex={} lookupRows={}",
                templateCode, regex, lookupRows);
        return result;
    }

    // ------------------------------------------------------------------ regex

    /**
     * 从 attribute_list 构建正则字符串。
     *
     * <p>connectChar 处理规则（SegmentParser 匹配前会 strip 所有空格）：
     * <ul>
     *   <li>null / "" / 纯空白 → 无前缀</li>
     *   <li>含非空白字符（如 "-" "/" "分励电压:"）→ 用 Pattern.quote；
     *       其中 ":" 同时支持全角"："→ 替换为 [：:]</li>
     * </ul>
     * 可选段：任意 option 的 optCode 为空/"null" → 整个属性段用 (?:connector group)?
     */
    String buildRegex(String prefix, List<ConfiguratorJson.AttributeDef> attrs) {
        StringBuilder sb = new StringBuilder("(?i)^");
        sb.append(Pattern.quote(prefix));

        Set<String> usedNames = new LinkedHashSet<>();

        for (ConfiguratorJson.AttributeDef attr : attrs) {
            if (attr.getRelName() != 1 || attr.getOptions() == null) continue;

            List<String> codes = attr.getOptions().stream()
                    .map(ConfiguratorJson.Option::getOptCode)
                    .filter(c -> c != null && !c.isEmpty() && !"null".equalsIgnoreCase(c))
                    .distinct()
                    .collect(Collectors.toList());

            if (codes.isEmpty()) continue; // 全部 optCode 为空 → 跳过（不参与型号）

            boolean optional = isOptionalAttr(attr);

            String groupName = uniqueGroupName(sanitizeGroupName(attr.getStdName()), usedNames);
            usedNames.add(groupName);

            String connectorRegex = buildConnectorRegex(attr.getConnectChar());

            String vt = inferValueType(attr);
            String uc = inferUnitCode(attr);
            String codePattern = buildSmartCodePattern(codes, vt, uc);
            String postfix = detectCodePostfix(uc);  // 如极数 "P" 在型号码中显式出现
            String group = "(?<" + groupName + ">" + codePattern + ")";
            // inner = group + 可能存在的字面量后缀（如 3P 中的 P）
            String inner = postfix != null ? group + Pattern.quote(postfix) : group;

            if (optional) {
                if (connectorRegex.isEmpty()) {
                    if (postfix != null) {
                        sb.append("(?:").append(inner).append(")?");
                    } else {
                        sb.append(group).append("?");
                    }
                } else {
                    sb.append("(?:").append(connectorRegex).append(inner).append(")?");
                }
            } else {
                sb.append(connectorRegex).append(inner);
            }
        }
        sb.append("$");
        return sb.toString();
    }

    /**
     * 将 connectChar 转换为正则片段。
     * SegmentParser 会 strip 所有空格，因此 connectChar 中的空格在匹配时不可见：
     *   纯空白            → 空字符串（无前缀）
     *   含非空白字符      → Pattern.quote(nonSpacePart)；其中半角冒号替换为 [：:]
     */
    private static String buildConnectorRegex(String connectChar) {
        if (connectChar == null) return "";
        String nonSpace = connectChar.replace(" ", "");
        if (nonSpace.isEmpty()) return "";
        // 半角冒号 → 全/半角均可匹配
        String quoted = Pattern.quote(nonSpace);
        if (nonSpace.contains(":")) {
            quoted = quoted.replace(":", "\\E[：:]\\Q").replace("\\Q\\E", "");
        }
        return quoted;
    }

    // ------------------------------------------------------------------ segments

    /**
     * 构建 template_struct.segments。
     * output_name 含 ≌ 时拆成多段（共用 groupName）；
     * rel 约束属性额外写入 contextFrom / contextPrefix。
     */
    List<Map<String, Object>> buildSegments(String prefix,
                                            List<ConfiguratorJson.AttributeDef> attrs,
                                            Map<String, String> customInfo,
                                            ConfiguratorJson.RelDef rel) {
        List<Map<String, Object>> segments = new ArrayList<>();

        // 系列固定段
        Map<String, Object> seriesSeg = new LinkedHashMap<>();
        seriesSeg.put("name", "series");
        seriesSeg.put("value", prefix);
        segments.add(seriesSeg);

        // 预收集所有属性 output_name 拆分段名，用于过滤 customInfo 中的重复段
        Set<String> attrOutputNames = new LinkedHashSet<>();
        if (attrs != null) {
            for (ConfiguratorJson.AttributeDef a : attrs) {
                if (a.getRelName() != 1 || a.getOptions() == null) continue;
                String on = effectiveOutputName(a);
                if (on != null && !on.isEmpty()) {
                    for (String part : on.split("≌", -1)) {
                        String p = part.trim();
                        if (!p.isEmpty()) attrOutputNames.add(p);
                    }
                }
            }
        }

        // customInfo 固定段（跳过已被 output_name 覆盖的段名，避免重复）
        if (customInfo != null) {
            for (Map.Entry<String, String> e : customInfo.entrySet()) {
                if (attrOutputNames.contains(e.getKey())) continue;
                Map<String, Object> seg = new LinkedHashMap<>();
                seg.put("name", e.getKey());
                seg.put("value", e.getValue());
                segments.add(seg);
            }
        }

        // 确定 rel.key / rel.value 对应的属性名
        String relKeyAttrName = rel != null ? rel.getKey() : null;
        String relValueAttrName = rel != null ? rel.getValue() : null;

        // relKeyGroupName 在遍历时填充，供 rel.value 属性引用
        final Map<String, String> keyGroupRef = new HashMap<>(); // key=attrStdName, value=groupName

        Set<String> usedNames = new LinkedHashSet<>();
        for (ConfiguratorJson.AttributeDef attr : attrs) {
            if (attr.getRelName() != 1 || attr.getOptions() == null) continue;

            List<String> codes = attr.getOptions().stream()
                    .map(ConfiguratorJson.Option::getOptCode)
                    .filter(c -> c != null && !c.isEmpty() && !"null".equalsIgnoreCase(c))
                    .distinct()
                    .collect(Collectors.toList());
            if (codes.isEmpty()) continue;

            String groupName = uniqueGroupName(sanitizeGroupName(attr.getStdName()), usedNames);
            usedNames.add(groupName);

            // 记录 rel.key 属性对应的 groupName
            if (isRelKey(attr, relKeyAttrName)) {
                keyGroupRef.put("groupName", groupName);
                keyGroupRef.put("outputName", effectiveOutputName(attr));
            }

            // output_name 含 ≌ → 拆成多个 segment（共用 groupName）
            String outputName = effectiveOutputName(attr);
            String[] outputParts = outputName.split("≌", -1);

            boolean isRelValue = isRelValue(attr, relValueAttrName);

            // 预推断类型信息（所有 output_name 拆分段共用同一属性的推断结果）
            String segVt = inferValueType(attr);
            String segUc = inferUnitCode(attr);
            boolean segRequired = !isOptionalAttr(attr);
            List<String> segCodes = attr.getOptions().stream()
                    .map(ConfiguratorJson.Option::getOptCode)
                    .filter(c -> c != null && !c.isEmpty() && !"null".equalsIgnoreCase(c))
                    .distinct().collect(Collectors.toList());
            Map<String, Object> tmr = inferTokenMatchRules(segVt, segUc, segCodes);

            for (int i = 0; i < outputParts.length; i++) {
                String tableSuffix = outputParts.length == 1 ? "" : String.valueOf(i);
                String tableName = prefix + "_" + groupName + tableSuffix;
                Map<String, Object> seg = new LinkedHashMap<>();
                seg.put("name", outputParts[i].trim());
                seg.put("groupName", groupName);
                seg.put("table", tableName);
                // rel.value 属性引用 rel.key 属性的 outputName 做动态 context
                if (isRelValue && !keyGroupRef.isEmpty()) {
                    seg.put("contextFrom", keyGroupRef.get("outputName"));
                    seg.put("contextPrefix", prefix);
                }
                // 对齐 0507 SlotDef 的语义元字段
                if (attr.getPropName() != null && !attr.getPropName().isEmpty()) {
                    seg.put("attributeCode", attr.getPropName());
                }
                seg.put("valueType", segVt);
                if (segUc != null) seg.put("unitCode", segUc);
                seg.put("weight", "lookup".equals(segVt) ? 1.0 : 0.8);
                seg.put("isRequired", segRequired);
                seg.put("required", segRequired);
                if (tmr != null) seg.put("tokenMatchRules", tmr);
                segments.add(seg);
            }
        }
        return segments;
    }

    private static boolean isRelKey(ConfiguratorJson.AttributeDef attr, String relKeyAttrName) {
        if (relKeyAttrName == null) return false;
        return relKeyAttrName.equals(attr.getPropName())
                || relKeyAttrName.equals(attr.getStdName())
                || relKeyAttrName.equals(attr.getOutputName());
    }

    private static boolean isRelValue(ConfiguratorJson.AttributeDef attr, String relValueAttrName) {
        if (relValueAttrName == null) return false;
        return relValueAttrName.equals(attr.getPropName())
                || relValueAttrName.equals(attr.getStdName())
                || relValueAttrName.equals(attr.getOutputName());
    }

    private static String effectiveOutputName(ConfiguratorJson.AttributeDef attr) {
        return (attr.getOutputName() != null && !attr.getOutputName().isEmpty())
                ? attr.getOutputName() : (attr.getStdName() != null ? attr.getStdName() : "");
    }

    // ------------------------------------------------------------------ lookup generation

    /**
     * 为每个 relName=1 属性生成主 slot_lookup 行（optCode → stValue）。
     * 同时处理：
     *   - stValue 含 ≌ → 按位拆分，分别写入 table+0 / table+1 ...
     *   - 中文别名：optName【...】 / stValue全文 / optValue中文描述 → 额外 raw_char 行
     */
    private int generateMainLookups(String prefix, List<ConfiguratorJson.AttributeDef> attrs) {
        int rows = 0;
        Set<String> usedNames = new LinkedHashSet<>();
        Set<String> insertedKeys = new LinkedHashSet<>(); // "table|ctx|raw" 去重，防唯一键冲突

        for (ConfiguratorJson.AttributeDef attr : attrs) {
            if (attr.getRelName() != 1 || attr.getOptions() == null) continue;

            List<String> codes = attr.getOptions().stream()
                    .map(ConfiguratorJson.Option::getOptCode)
                    .filter(c -> c != null && !c.isEmpty() && !"null".equalsIgnoreCase(c))
                    .distinct().collect(Collectors.toList());
            if (codes.isEmpty()) continue;

            String groupName = uniqueGroupName(sanitizeGroupName(attr.getStdName()), usedNames);
            usedNames.add(groupName);

            // output_name 含 ≌ → 多个子表
            String outputName = effectiveOutputName(attr);
            String[] outputParts = outputName.split("≌", -1);
            int subTableCount = outputParts.length;

            // 硬删除旧数据（物理删除，防止软删行占用 uk_lookup 唯一键）
            for (int i = 0; i < subTableCount; i++) {
                String suffix = subTableCount == 1 ? "" : String.valueOf(i);
                String tbl = prefix + "_" + groupName + suffix;
                slotLookupMapper.hardDeleteByTableAndSource(tbl, "configurator");
            }

            for (ConfiguratorJson.Option opt : attr.getOptions()) {
                String code = opt.getOptCode();
                if (code == null || code.isEmpty()
                        || "null".equalsIgnoreCase(code)
                        || "null".equalsIgnoreCase(opt.getOptName())) continue;

                // stValue 按 ≌ 拆分
                String stVal = (opt.getStValue() != null && !opt.getStValue().isEmpty())
                        ? opt.getStValue() : opt.getOptName();
                String[] stParts = stVal != null ? stVal.split("≌", -1) : new String[]{};

                for (int i = 0; i < subTableCount; i++) {
                    String suffix = subTableCount == 1 ? "" : String.valueOf(i);
                    String tbl = prefix + "_" + groupName + suffix;
                    String parsed = stParts.length > i && !stParts[i].isBlank()
                            ? stParts[i].trim()
                            : (stParts.length > 0 ? stParts[0].trim() : code);
                    String mainKey = tbl + "|*|" + code;
                    if (insertedKeys.add(mainKey)) {
                        rows += insertLookupRow(tbl, "*", code, parsed);
                        rows += insertAliasRows(tbl, opt, parsed, insertedKeys);
                    }
                }
            }
        }
        return rows;
    }

    /**
     * 为 rel.options 生成上下文 slot_lookup。
     * context_key = prefix + "|" + numericOf(keyOptCode)
     * table 与 rel.value 属性对应的主 segment 保持一致。
     */
    private int generateRelLookup(String prefix, ConfiguratorJson.RelDef rel,
                                   List<ConfiguratorJson.AttributeDef> attrs) {
        if (rel == null || rel.getOptions() == null || rel.getOptions().isEmpty()) return 0;

        // 找 rel.value 对应属性的 groupName
        String relValueAttrName = rel.getValue();
        String groupName = null;
        Set<String> usedNames = new LinkedHashSet<>();
        for (ConfiguratorJson.AttributeDef attr : attrs) {
            if (attr.getRelName() != 1 || attr.getOptions() == null) continue;
            List<String> codes = attr.getOptions().stream()
                    .map(ConfiguratorJson.Option::getOptCode)
                    .filter(c -> c != null && !c.isEmpty() && !"null".equalsIgnoreCase(c))
                    .distinct().collect(Collectors.toList());
            if (codes.isEmpty()) continue;
            String gn = uniqueGroupName(sanitizeGroupName(attr.getStdName()), usedNames);
            usedNames.add(gn);
            if (isRelValue(attr, relValueAttrName)) {
                groupName = gn;
                break;
            }
        }
        if (groupName == null) {
            log.warn("[ConfiguratorImport] rel.value='{}' 未找到对应属性，跳过 rel lookup", relValueAttrName);
            return 0;
        }

        // output_name 含 ≌ 的情况：rel lookup 写入 table+0（第一个子表）
        ConfiguratorJson.AttributeDef relValueAttr = attrs.stream()
                .filter(a -> isRelValue(a, relValueAttrName))
                .findFirst().orElse(null);
        int subTableCount = relValueAttr != null
                ? effectiveOutputName(relValueAttr).split("≌", -1).length : 1;

        // generateMainLookups 已对同一张表做过硬删除，此处无需重复清理
        int rows = 0;
        for (Map.Entry<String, Map<String, String>> keyEntry : rel.getOptions().entrySet()) {
            String keyOptCode = keyEntry.getKey(); // e.g. "63A"
            String numeric = extractNumericStr(keyOptCode);  // e.g. "63"
            String contextKey = prefix + "|" + numeric;     // e.g. "NM1|63"

            for (Map.Entry<String, String> gradeEntry : keyEntry.getValue().entrySet()) {
                String gradingCode = gradeEntry.getKey();   // e.g. "S"
                String[] parsedParts = gradeEntry.getValue().split("≌", -1);

                for (int i = 0; i < subTableCount; i++) {
                    String suffix = subTableCount == 1 ? "" : String.valueOf(i);
                    String tbl = prefix + "_" + groupName + suffix;
                    String parsed = parsedParts.length > i ? parsedParts[i].trim()
                            : (parsedParts.length > 0 ? parsedParts[0].trim() : gradingCode);
                    rows += insertLookupRow(tbl, contextKey, gradingCode, parsed);
                }
            }
        }
        log.info("[ConfiguratorImport] rel lookup rows={} table={}", rows, prefix + "_" + groupName);
        return rows;
    }

    /** 从 optName/stValue/optValue 提取中文别名，插入额外 lookup 行。insertedKeys 跨 option 全局去重。 */
    private int insertAliasRows(String tableName, ConfiguratorJson.Option opt, String primaryParsed,
                                Set<String> insertedKeys) {
        int rows = 0;
        Set<String> seen = new LinkedHashSet<>();

        // 1. optName 中 【...】 内文字
        if (opt.getOptName() != null) {
            java.util.regex.Matcher bm = Pattern.compile("[【\\[](.*?)[】\\]]").matcher(opt.getOptName());
            while (bm.find()) {
                String alias = bm.group(1).trim();
                String key = tableName + "|*|" + alias;
                if (isValidAlias(alias) && seen.add(alias) && insertedKeys.add(key)) {
                    rows += insertLookupRow(tableName, "*", alias, primaryParsed);
                }
            }
        }
        // 2. stValue 全文（非数字 / 非空 / 非 "null"），只取 ≌ 前第一段
        if (opt.getStValue() != null && !opt.getStValue().isBlank()
                && !"null".equalsIgnoreCase(opt.getStValue())) {
            String sv = opt.getStValue().split("≌", 2)[0].trim();
            String key = tableName + "|*|" + sv;
            if (isValidAlias(sv) && !sv.equals(opt.getOptCode()) && seen.add(sv) && insertedKeys.add(key)) {
                rows += insertLookupRow(tableName, "*", sv, primaryParsed);
            }
        }
        // 3. optValue 中文描述（含中文字符且非纯数字）
        if (opt.getOptValue() != null && containsChinese(opt.getOptValue())) {
            String ov = opt.getOptValue().split("[【\\[]", 2)[0].trim();
            String key = tableName + "|*|" + ov;
            if (isValidAlias(ov) && !ov.equals(opt.getOptCode()) && seen.add(ov) && insertedKeys.add(key)) {
                rows += insertLookupRow(tableName, "*", ov, primaryParsed);
            }
        }
        return rows;
    }

    private static boolean isValidAlias(String s) {
        if (s == null || s.isBlank() || s.length() > 20) return false;
        if ("null".equalsIgnoreCase(s)) return false;
        return !s.matches("\\d+(\\.\\d+)?"); // 非纯数字
    }

    private static boolean containsChinese(String s) {
        for (char c : s.toCharArray()) if (c >= '\u4e00' && c <= '\u9fff') return true;
        return false;
    }

    private int insertLookupRow(String tableName, String contextKey, String rawChar, String parsedValue) {
        SlotLookup row = new SlotLookup();
        row.setTableName(tableName);
        row.setContextKey(contextKey);
        row.setRawChar(rawChar);
        row.setParsedValue(parsedValue == null || parsedValue.isBlank() ? rawChar : parsedValue);
        row.setNumericValue(extractNumeric(parsedValue));
        row.setUnit(extractUnit(parsedValue));
        row.setConfidence(BigDecimal.ONE);
        row.setSource("configurator");
        row.setStatus(1);
        row.setDeleted(0);
        row.setVersion(0);
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        slotLookupMapper.insert(row);
        return 1;
    }

    /** 从字符串里提取第一个整数数字串，如 "63A" → "63"。 */
    private static String extractNumericStr(String s) {
        if (s == null) return "";
        java.util.regex.Matcher m = Pattern.compile("(\\d+)").matcher(s);
        return m.find() ? m.group(1) : s;
    }

    // ------------------------------------------------------------------ type inference

    /** 属性段是否可选：connectChar 为纯空白，或任意 optCode 为空/"null"。 */
    private static boolean isOptionalAttr(ConfiguratorJson.AttributeDef attr) {
        String cc = attr.getConnectChar();
        boolean spaceOnly = cc != null && !cc.isEmpty() && cc.trim().isEmpty();
        return spaceOnly || attr.getOptions().stream()
                .anyMatch(o -> o.getOptCode() == null || o.getOptCode().isEmpty()
                        || "null".equalsIgnoreCase(o.getOptCode())
                        || "null".equalsIgnoreCase(o.getOptName()));
    }

    /** 推断值类型：全部非空 optCode 为纯整数 → "int"；否则 → "lookup"。 */
    private static String inferValueType(ConfiguratorJson.AttributeDef attr) {
        if (attr.getOptions() == null) return "lookup";
        List<String> validCodes = attr.getOptions().stream()
                .map(ConfiguratorJson.Option::getOptCode)
                .filter(c -> c != null && !c.isEmpty() && !"null".equalsIgnoreCase(c))
                .collect(Collectors.toList());
        if (validCodes.isEmpty()) return "lookup";
        return validCodes.stream().allMatch(c -> c.matches("\\d+")) ? "int" : "lookup";
    }

    /** 从 stValue 列推断单位编码（优先检测 kA 再 A，防止误判）。 */
    private static String inferUnitCode(ConfiguratorJson.AttributeDef attr) {
        if (attr.getOptions() == null) return null;
        List<String> vals = attr.getOptions().stream()
                .map(ConfiguratorJson.Option::getStValue)
                .filter(v -> v != null && !v.isEmpty())
                .collect(Collectors.toList());
        if (vals.isEmpty()) return null;
        if (vals.stream().anyMatch(v -> v.matches("(?i).*\\d[kK][aA].*")))  return "KA";
        if (vals.stream().anyMatch(v -> v.matches("(?i).*\\d[aA](?:[^a-zA-Z]|$).*"))) return "A";
        if (vals.stream().anyMatch(v -> v.matches("(?i).*\\d[kK][vV].*")))  return "KV";
        if (vals.stream().anyMatch(v -> v.matches("(?i).*\\d[vV](?:[^a-zA-Z]|$).*"))) return "V";
        if (vals.stream().anyMatch(v -> v.matches("(?i).*\\d[pP](?:[^a-zA-Z]|$).*"))) return "P";
        return null;
    }

    /**
     * 推断语义 token 匹配规则，仿 0507 {@code _infer_token_match_rules}。
     * 返回 null 表示 str 类型无需规则。
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> inferTokenMatchRules(String valueType, String unitCode,
                                                             List<String> codes) {
        Map<String, Object> rules = new LinkedHashMap<>();
        if ("int".equals(valueType)) {
            if ("A".equals(unitCode)) {
                rules.put("accept_tags", List.of("current_with_unit", "bare_number", "digit_letter"));
                rules.put("value_regex", "\\d+");
                rules.put("unit_hint", "A");
            } else if ("KA".equals(unitCode)) {
                rules.put("accept_tags", List.of("breaking_with_unit", "bare_number"));
                rules.put("value_regex", "\\d+");
                rules.put("unit_hint", "KA");
            } else if ("V".equals(unitCode) || "KV".equals(unitCode)) {
                rules.put("accept_tags", List.of("voltage_with_unit", "bare_number"));
                rules.put("value_regex", "\\d+");
                rules.put("unit_hint", unitCode);
            } else {
                rules.put("accept_tags", List.of("bare_number", "digit_letter"));
                rules.put("value_regex", "\\d+");
            }
        } else if ("P".equalsIgnoreCase(unitCode)) {
            // 极数："3P" 被 tokenizer 打 pole_pattern 标签
            rules.put("accept_tags", List.of("pole_pattern", "digit_letter", "bare_number"));
            rules.put("value_regex", "\\d+");
            rules.put("unit_hint", "P");
        } else if ("lookup".equals(valueType)) {
            rules.put("accept_tags", List.of("single_letter", "code_string", "digit_letter"));
            rules.put("prefer_lookup", Boolean.TRUE);
            if (!codes.isEmpty()) {
                rules.put("value_regex", codes.stream()
                        .map(Pattern::quote).collect(Collectors.joining("|")));
            }
        } else {
            return null;
        }
        return rules;
    }

    /**
     * 构建智能代码匹配正则片段。
     * <ul>
     *   <li>int + 大单位（A/KA/V）且 minValue ≥ 10 → 开放数字模式（向前兼容新规格）</li>
     *   <li>其他 → 精确枚举</li>
     * </ul>
     */
    private static String buildSmartCodePattern(List<String> codes, String valueType,
                                                 String unitCode) {
        if ("int".equals(valueType) && unitCode != null && !unitCode.isEmpty()) {
            int minVal = codes.stream()
                    .filter(c -> c.matches("\\d+"))
                    .mapToInt(Integer::parseInt)
                    .min().orElse(0);
            if (minVal >= 10) {
                switch (unitCode) {
                    case "A":  return "\\d{2,4}";
                    case "KA": return "\\d{1,3}";
                    case "KV":
                    case "V":  return "\\d{2,5}";
                    default:   return "\\d{1,5}";
                }
            }
        }
        return codes.stream().map(Pattern::quote).collect(Collectors.joining("|"));
    }

    /**
     * 判断单位编码是否在型号码中显式出现（需要追加为正则字面量）。
     * <ul>
     *   <li>"P" (极数) → 型号码含 "3P" / "4P"，需追加</li>
     *   <li>"A" / "KA" / "V" / "KV" → 属性量纲，不出现在型号码中</li>
     * </ul>
     */
    private static String detectCodePostfix(String unitCode) {
        if ("P".equalsIgnoreCase(unitCode)) return "P";
        return null;
    }

    // ------------------------------------------------------------------ helpers

    /**
     * 用 stName 匹配 t_standardclassify，优先精确匹配，失败则模糊匹配第一条。
     * 匹配到则返回 classify.id；匹配不到则返回 stName 本身（防止 NOT NULL 报错）。
     */
    private String resolveDeviceTypeCode(String stName) {
        if (stName == null || stName.isBlank()) return "";
        StandardClassify exact = classifyMapper.findByName(stName.trim());
        if (exact != null) {
            log.info("[ConfiguratorImport] stName='{}' 匹配 classify id={} name={}",
                    stName, exact.getId(), exact.getName());
            return exact.getId();
        }
        // 模糊匹配
        List<StandardClassify> hits = classifyMapper.findByNameLike(stName.trim());
        if (!hits.isEmpty()) {
            log.info("[ConfiguratorImport] stName='{}' 模糊匹配 classify id={} name={}",
                    stName, hits.get(0).getId(), hits.get(0).getName());
            return hits.get(0).getId();
        }
        log.warn("[ConfiguratorImport] stName='{}' 未匹配到任何分类，使用原字符串", stName);
        return stName;
    }

    private String buildTemplateCode(ConfiguratorJson cfg) {
        String prefix = cfg.getSeriesPrefix() == null ? "unknown" : cfg.getSeriesPrefix().toLowerCase();
        String series = cfg.getSName() == null ? "" : cfg.getSName()
                .replaceAll("[\\s/()（）]", "_").replaceAll("_+", "_").toLowerCase();
        return prefix + "_cfg_" + series;
    }

    /**
     * 清洗为合法 Java regex 命名组名。
     * Java 规则：[a-zA-Z][a-zA-Z0-9]* — 不允许下划线！
     * 非 ASCII/非法字符直接跳过；若首字符不是字母则返回 "g"。
     */
    static String sanitizeGroupName(String name) {
        if (name == null || name.isEmpty()) return "g";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (i > 0 && c >= '0' && c <= '9');
            if (ok) sb.append(c);
        }
        String s = sb.toString();
        if (s.isEmpty() || !Character.isLetter(s.charAt(0))) return "g";
        return s;
    }

    /** 保证组名在同一正则内唯一（不使用下划线后缀，Java 不允许） */
    private static String uniqueGroupName(String base, Set<String> used) {
        if (!used.contains(base)) return base;
        int i = 2;
        while (used.contains(base + i)) i++;
        return base + i;
    }

    /** 从字符串里提取第一个数字（整数或小数） */
    private static BigDecimal extractNumeric(String s) {
        if (s == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:\\.\\d+)?)").matcher(s);
        return m.find() ? new BigDecimal(m.group(1)) : null;
    }

    /** 从字符串里提取单位（kA, A, kvar, V, kV, W, kW 等） */
    private static String extractUnit(String s) {
        if (s == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\d(?:\\s*)([a-zA-Z]+)").matcher(s);
        return m.find() ? m.group(1) : null;
    }
}
