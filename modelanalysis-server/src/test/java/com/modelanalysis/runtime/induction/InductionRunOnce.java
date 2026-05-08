package com.modelanalysis.runtime.induction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * W3 一次性跑通工具：作为开发期手动触发用。
 *
 * <pre>
 *   mvn -Dtest=InductionRunOnce#dryRun test     # 不落库，只看报告
 *   mvn -Dtest=InductionRunOnce#realRun test    # 落库到 DB，新模板入 draft
 * </pre>
 */
@SpringBootTest
@ActiveProfiles("dev")
class InductionRunOnce {

    @Autowired
    private InductionService service;

    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @Test
    void dryRun() throws Exception {
        InductionService.RunReport r = service.run(true, true, "dry-run-test");
        System.out.println("\n========== W3 DRY RUN REPORT ==========");
        System.out.println(json.writeValueAsString(r));
    }

    @Test
    void realRun() throws Exception {
        InductionService.RunReport r = service.run(true, false, "real-run-test");
        System.out.println("\n========== W3 REAL RUN REPORT ==========");
        System.out.println(json.writeValueAsString(r));
    }
}
