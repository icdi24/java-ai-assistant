package org.example.common.config;

import com.alibaba.fastjson2.JSON;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.example.common.result.ResultCode;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 加固版 JWT 拦截器：
 * 1. 显式放行 OPTIONS 跨域预检请求；
 * 2. 鉴权失败时返回统一 JSON 格式的 401 Result；
 * 3. 请求结束后务必清理 ThreadLocal，防止线程复用导致用户上下文污染。
 */
public class JwtInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        try {
            String token = request.getHeader("Authorization");
            Long userId = JwtUtil.getUserId(token);
            UserContext.set(userId);
            return true;
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JSON.toJSONString(Result.fail(ResultCode.UNAUTHORIZED)));
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
