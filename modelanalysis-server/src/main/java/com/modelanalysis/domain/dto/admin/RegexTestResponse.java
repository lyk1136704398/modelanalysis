package com.modelanalysis.domain.dto.admin;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class RegexTestResponse {
    private boolean matched;
    private String input;
    private String compact;
    private String error;
    private List<NamedGroup> groups;

    @Data
    @Builder
    public static class NamedGroup {
        private String name;
        private String value;
        private Integer start;
        private Integer end;
    }
}
