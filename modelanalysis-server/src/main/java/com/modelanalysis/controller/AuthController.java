package com.modelanalysis.controller;

import com.modelanalysis.cache.CacheService;
import com.modelanalysis.cache.RedisKeys;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.exception.BizException;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 临时认证桩，仅用于 W1 联调前端登录页。
 * <p>正式 sys_user 体系将在 W2/W3 接入。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final String DEFAULT_USER = "admin";
    private static final String DEFAULT_PWD = "123456";

    private final CacheService cacheService;

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody LoginReq req) {
        if (!DEFAULT_USER.equals(req.getUsername()) || !DEFAULT_PWD.equals(req.getPassword())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "username or password incorrect");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        cacheService.set(RedisKeys.userToken(token), Map.of(
                "username", DEFAULT_USER,
                "role", "admin"
        ), Duration.ofHours(8));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("username", DEFAULT_USER);
        data.put("role", "admin");
        data.put("expireSeconds", 8 * 3600);
        return Result.ok(data);
    }

    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = "Authorization", required = false) String token) {
        if (token != null && token.startsWith("Bearer ")) {
            String t = token.substring("Bearer ".length()).trim();
            cacheService.delete(RedisKeys.userToken(t));
        }
        return Result.ok();
    }

    @GetMapping("/me")
    public Result<Object> me(@RequestHeader(value = "Authorization", required = false) String token) {
        if (token == null || !token.startsWith("Bearer ")) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String t = token.substring("Bearer ".length()).trim();
        Object payload = cacheService.get(RedisKeys.userToken(t), Object.class);
        if (payload == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "token expired");
        }
        return Result.ok(payload);
    }

    @Data
    public static class LoginReq {
        @NotBlank
        private String username;
        @NotBlank
        private String password;
    }
}
