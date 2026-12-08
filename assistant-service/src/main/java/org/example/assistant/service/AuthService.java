package org.example.assistant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.AuthDtos;
import org.example.assistant.entity.User;
import org.example.assistant.mapper.UserMapper;
import org.example.common.config.JwtUtil;
import org.example.common.result.BizException;
import org.example.common.result.ResultCode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 用户认证服务（注册 / 登录 / 一键演示登录 / 当前用户信息）
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String DEMO_USERNAME = "demo";
    private static final String DEMO_DEFAULT_PASS = "123456";
    private static final String DEMO_NICKNAME = "Java 期末冲刺演示账号";

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        String username = request.getUsername().trim();
        User existing = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, username));
        if (existing != null) {
            throw new BizException("用户名已存在，请更换其他用户名");
        }
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getNickname() != null && !request.getNickname().isBlank()
                ? request.getNickname().trim()
                : username);
        userMapper.insert(user);
        return buildAuthResponse(user);
    }

    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, request.getUsername().trim()));
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BizException(ResultCode.UNAUTHORIZED.getCode(), "用户名或密码错误");
        }
        return buildAuthResponse(user);
    }

    /**
     * 默认演示账号一键登录（若 demo 账号不存在或密码哈希为初始占位，则自动修复）
     */
    public AuthDtos.AuthResponse demoLogin() {
        User demo = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, DEMO_USERNAME));
        if (demo == null) {
            demo = new User();
            demo.setUsername(DEMO_USERNAME);
            demo.setPasswordHash(passwordEncoder.encode(DEMO_DEFAULT_PASS));
            demo.setNickname(DEMO_NICKNAME);
            userMapper.insert(demo);
        } else if (!passwordEncoder.matches(DEMO_DEFAULT_PASS, demo.getPasswordHash())) {
            demo.setPasswordHash(passwordEncoder.encode(DEMO_DEFAULT_PASS));
            userMapper.updateById(demo);
        }
        return buildAuthResponse(demo);
    }

    public AuthDtos.UserVO getUserById(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "用户不存在");
        }
        return AuthDtos.UserVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .build();
    }

    private AuthDtos.AuthResponse buildAuthResponse(User user) {
        String token = JwtUtil.createToken(user.getId());
        AuthDtos.UserVO vo = AuthDtos.UserVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .build();
        return AuthDtos.AuthResponse.builder()
                .token(token)
                .user(vo)
                .build();
    }
}
