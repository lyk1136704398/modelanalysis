package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.entity.ClusterRecord;
import com.modelanalysis.domain.entity.InductionJob;
import com.modelanalysis.mapper.ClusterRecordMapper;
import com.modelanalysis.mapper.InductionJobMapper;
import com.modelanalysis.runtime.induction.InductionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * W3 自动建模管道（聚类 + 模板归纳）后台接口。
 *
 * <ul>
 *   <li>{@code POST /api/admin/induction/run} 触发一次完整管道</li>
 *   <li>{@code GET /api/admin/induction/jobs} 查近期作业</li>
 *   <li>{@code GET /api/admin/induction/clusters?jobCode=xxx} 查某次作业产出的簇</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/admin/induction")
@RequiredArgsConstructor
public class AdminInductionController {

    private final InductionService service;
    private final InductionJobMapper jobMapper;
    private final ClusterRecordMapper clusterMapper;

    /**
     * 触发管道。
     *
     * @param onlyFailed 是否只跑当前 parse_status != 'parsed' 的金标行（默认 true）
     * @param dryRun     是否只跑分析不落库（默认 false）
     */
    @PostMapping("/run")
    public Result<InductionService.RunReport> run(@RequestParam(defaultValue = "true") Boolean onlyFailed,
                                                  @RequestParam(defaultValue = "false") Boolean dryRun,
                                                  HttpServletRequest http) {
        String triggeredBy = http.getRemoteAddr();
        return Result.ok(service.run(Boolean.TRUE.equals(onlyFailed),
                Boolean.TRUE.equals(dryRun), triggeredBy));
    }

    @GetMapping("/jobs")
    public Result<List<InductionJob>> jobs(@RequestParam(defaultValue = "20") Integer limit) {
        LambdaQueryWrapper<InductionJob> q = new LambdaQueryWrapper<>();
        q.orderByDesc(InductionJob::getCreatedAt).last("LIMIT " + Math.min(Math.max(limit, 1), 100));
        return Result.ok(jobMapper.selectList(q));
    }

    @GetMapping("/clusters")
    public Result<List<ClusterRecord>> clusters(@RequestParam(required = false) String jobCode,
                                                @RequestParam(defaultValue = "100") Integer limit) {
        LambdaQueryWrapper<ClusterRecord> q = new LambdaQueryWrapper<>();
        if (jobCode != null && !jobCode.isBlank()) {
            q.eq(ClusterRecord::getJobCode, jobCode);
        }
        q.orderByDesc(ClusterRecord::getSize).last("LIMIT " + Math.min(Math.max(limit, 1), 500));
        return Result.ok(clusterMapper.selectList(q));
    }

    @GetMapping("/clusters/{id}")
    public Result<ClusterRecord> cluster(@PathVariable Long id) {
        return Result.ok(clusterMapper.selectById(id));
    }
}
