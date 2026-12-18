package com.kama.notes.interceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import com.kama.notes.scope.RequestScopeData;
import com.kama.notes.service.AuthTokenService;
import com.kama.notes.utils.JwtUtil;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class TokenInterceptor implements HandlerInterceptor {

    @Autowired
    private RequestScopeData requestScopeData;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private AuthTokenService authTokenService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 每次请求先重置当前请求的登录状态
        clearAuth();

        String token = request.getHeader("Authorization");
        if (token == null || token.isBlank()) {
            return true;
        }
        if (token.startsWith("Bearer ")) {
            token = token.substring(7).trim();
        }
        if (token.isEmpty()) {
            return true;
        }

        try {
            // 1. 先查 Redis 黑名单，已退出的 token 直接拒绝
            if (authTokenService.isBlacklisted(token)) {
                log.warn("[认证] token 已在黑名单中, uri={}", request.getRequestURI());
                return true;
            }
            // 2. 校验 JWT 签名与过期时间
            if (!jwtUtil.validateToken(token)) {
                return true;
            }
            Long userId = jwtUtil.getUserIdFromToken(token);
            // 3. 校验 Redis 白名单中是否存在该 token，且归属用户一致
            if (userId == null || !authTokenService.isTokenCached(token, userId)) {
                return true;
            }
            requestScopeData.setUserId(userId);
            requestScopeData.setToken(token);
            requestScopeData.setLogin(true);
        } catch (Exception e) {
            // Redis 异常时按未登录处理，避免已吊销 token 被误放行
            log.error("[认证] Redis 校验 token 异常, uri={}", request.getRequestURI(), e);
            clearAuth();
        }
        return true;
    }

    private void clearAuth() {
        requestScopeData.setLogin(false);
        requestScopeData.setToken(null);
        requestScopeData.setUserId(null);
    }
}
