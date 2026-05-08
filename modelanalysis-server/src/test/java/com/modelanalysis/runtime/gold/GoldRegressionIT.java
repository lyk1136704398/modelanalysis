package com.modelanalysis.runtime.gold;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.dto.parse.ParseRequest;
import com.modelanalysis.domain.dto.parse.ParseResponse;
import com.modelanalysis.domain.dto.parse.Segment;
import com.modelanalysis.runtime.l0.ParseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 金标回归测试：保证已经"通关"的模板系列（BK63N / SE200 / SJ200）后续修改不会回归。
 * <p>
 * 数据源：{@code src/test/resources/gold/passed-samples.json}
 * <p>
 * 每条样本断言三件事：
 * <ol>
 *   <li>{@link ParseService#parse} 不抛异常（必须命中模板）</li>
 *   <li>解析返回的 segments 名集合 ⊇ 金标 goldSlots 键集合（不能漏 slot）</li>
 *   <li>每个金标 slot 的值与对应 segment 的 raw 或 value 宽松一致</li>
 * </ol>
 * <p>
 * 任何一条 fail 视为模板/正则/字典/规范化规则发生回归 —— 直接挂测试。
 */
@SpringBootTest
@ActiveProfiles("dev")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GoldRegressionIT {

    @Autowired
    private ParseService parseService;

    private final ObjectMapper json = new ObjectMapper();
    private List<Sample> samples;

    @BeforeAll
    void loadSamples() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/gold/passed-samples.json")) {
            assertThat(in).as("classpath:/gold/passed-samples.json should exist").isNotNull();
            samples = json.readValue(in, new TypeReference<List<Sample>>() {});
        }
        assertThat(samples).as("samples must not be empty").isNotEmpty();
    }

    /** 测试不经过 TraceIdFilter，需要手动注入 MDC.traceId 让异步日志能写入 parse_request_log。 */
    @BeforeEach
    void setupTraceId() {
        MDC.put(Result.TRACE_ID_KEY, "gold-it-" + UUID.randomUUID().toString().substring(0, 8));
    }

    @AfterEach
    void clearTraceId() {
        MDC.remove(Result.TRACE_ID_KEY);
    }

    Stream<Sample> samples() {
        return samples.stream();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("samples")
    @DisplayName("已通关系列的每行金标都能被对应模板正确解析")
    void shouldParseGoldRow(Sample sample) {
        ParseRequest req = new ParseRequest();
        req.setRaw(sample.getModelCode());
        req.setHintBrand(sample.getBrandHint());
        req.setHintSeries(sample.getSeriesLabel());
        req.setTrace(Boolean.FALSE);

        ParseResponse resp = parseService.parse(req, "gold-regression-it");

        assertThat(resp).as("parse response").isNotNull();
        assertThat(resp.getTemplateCode())
                .as("row %s '%s' must hit a template", sample.getRowNo(), sample.getModelCode())
                .isNotBlank();
        assertThat(resp.getSegments())
                .as("row %s must have segments", sample.getRowNo())
                .isNotEmpty();

        Map<String, Segment> parsedByName = resp.getSegments().stream()
                .collect(Collectors.toMap(Segment::getName, s -> s, (a, b) -> a, LinkedHashMap::new));

        Map<String, String> gold = sample.getGoldSlots() == null
                ? Map.of()
                : sample.getGoldSlots();

        // 1) 金标里每个 slot，解析结果都必须有
        assertThat(parsedByName.keySet())
                .as("row %s '%s' parsed segments must cover gold slots %s but got %s",
                        sample.getRowNo(), sample.getModelCode(), gold.keySet(), parsedByName.keySet())
                .containsAll(gold.keySet());

        // 2) 每个金标 slot 的值应与解析的 raw 或 value 宽松一致
        for (Map.Entry<String, String> e : gold.entrySet()) {
            String slot = e.getKey();
            String goldVal = normalize(e.getValue());
            Segment seg = parsedByName.get(slot);
            String parsedRaw = normalize(seg.getRaw());
            String parsedValue = normalize(seg.getValue());
            String parsedNumeric = seg.getNumericValue() == null
                    ? null
                    : normalize(seg.getNumericValue().stripTrailingZeros().toPlainString());

            boolean ok = goldVal.equals(parsedRaw)
                    || goldVal.equals(parsedValue)
                    || goldVal.equals(parsedNumeric)
                    // 去单位后也算一致：gold="16" vs value="16A"
                    || goldVal.equals(stripTrailingUnit(parsedValue))
                    || goldVal.equals(stripTrailingUnit(parsedRaw))
                    // 数字字段去前导零后一致：gold="3" vs raw="03"
                    || stripLeadingZeros(goldVal).equals(stripLeadingZeros(stripTrailingUnit(parsedRaw)))
                    || stripLeadingZeros(goldVal).equals(stripLeadingZeros(stripTrailingUnit(parsedValue)));

            assertThat(ok)
                    .as("row %s '%s' slot '%s' gold='%s' but parsed raw='%s' value='%s' numeric=%s",
                            sample.getRowNo(), sample.getModelCode(), slot,
                            e.getValue(), seg.getRaw(), seg.getValue(), seg.getNumericValue())
                    .isTrue();
        }
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim().toUpperCase();
    }

    /** 去掉值末尾的字母单位。"16A"→"16"，"1P"→"1"，"6kA"→"6"。 */
    private static String stripTrailingUnit(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.replaceAll("[A-Z]+$", "");
    }

    /** 去掉数值前导零。"03"→"3"，"006"→"6"，非纯数字不动。 */
    private static String stripLeadingZeros(String s) {
        if (s == null || s.isEmpty()) return s;
        if (!s.matches("\\d+")) return s;
        String t = s.replaceFirst("^0+", "");
        return t.isEmpty() ? "0" : t;
    }

    /** JSON 行结构（与 passed-samples.json 字段一一对应）。 */
    public static class Sample {
        private Integer rowNo;
        private String modelCode;
        private String materialName;
        private String brandHint;
        private String seriesLabel;
        private Map<String, String> goldSlots = new HashMap<>();

        public Integer getRowNo() { return rowNo; }
        public void setRowNo(Integer v) { this.rowNo = v; }
        public String getModelCode() { return modelCode; }
        public void setModelCode(String v) { this.modelCode = v; }
        public String getMaterialName() { return materialName; }
        public void setMaterialName(String v) { this.materialName = v; }
        public String getBrandHint() { return brandHint; }
        public void setBrandHint(String v) { this.brandHint = v; }
        public String getSeriesLabel() { return seriesLabel; }
        public void setSeriesLabel(String v) { this.seriesLabel = v; }
        public Map<String, String> getGoldSlots() { return goldSlots; }
        public void setGoldSlots(Map<String, String> v) { this.goldSlots = v; }

        @Override
        public String toString() {
            return seriesLabel + " row#" + rowNo + " '" + modelCode + "'";
        }
    }
}
