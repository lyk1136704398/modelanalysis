package com.modelanalysis.controller;

import com.modelanalysis.common.api.Result;
import com.modelanalysis.domain.dto.parse.ParseRequest;
import com.modelanalysis.domain.dto.parse.ParseResponse;
import com.modelanalysis.runtime.l0.ParseService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ParseController {

    private final ParseService parseService;

    @PostMapping("/parse")
    public Result<ParseResponse> parse(@Valid @RequestBody ParseRequest req,
                                       HttpServletRequest http) {
        String ip = clientIp(http);
        return Result.ok(parseService.parse(req, ip));
    }

    private static String clientIp(HttpServletRequest req) {
        String h = req.getHeader("X-Forwarded-For");
        if (h != null && !h.isBlank()) {
            int comma = h.indexOf(',');
            return (comma > 0 ? h.substring(0, comma) : h).trim();
        }
        return req.getRemoteAddr();
    }
}
