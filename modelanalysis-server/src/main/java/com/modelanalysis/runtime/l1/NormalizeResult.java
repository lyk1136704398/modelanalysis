package com.modelanalysis.runtime.l1;

import com.modelanalysis.domain.dto.parse.NormalizeTrace;
import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
public class NormalizeResult {

    private String original;
    private String normalized;
    @Builder.Default
    private List<NormalizeTrace> traces = new ArrayList<>();
    private long totalCostMs;
}
