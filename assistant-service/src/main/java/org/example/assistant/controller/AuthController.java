package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.AuthDtos;
import org.example.assistant.service.AuthService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.*;

@Tag(name = "认证鉴权")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "用户注册")
    @PostMapping("/register")
    public Result<AuthDtos.AuthResponse> register(@Valid @RequestBody AuthDtos.RegisterRequest request) {
        return Result.ok(authService.register(request));
    }

    @Operation(summary = "用户登录")
    @PostMapping("/login")
    public Result<AuthDtos.AuthResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return Result.ok(authService.login(request));
    }

    @Operation(summary = "默认演示账号一键登录")
    @PostMapping("/demo-login")
    public Result<AuthDtos.AuthResponse> demoLogin() {
        return Result.ok(authService.demoLogin());
    }

    @Operation(summary = "获取当前登录用户信息")
    @GetMapping("/me")
    public Result<AuthDtos.UserVO> me() {
        return Result.ok(authService.getUserById(UserContext.getUserId()));
    }
}
