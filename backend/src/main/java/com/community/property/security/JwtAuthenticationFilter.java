package com.community.property.security;

import com.community.property.system.entity.Role;
import com.community.property.system.entity.User;
import com.community.property.system.mapper.UserMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserMapper userMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = header.substring(7).trim();
            try {
                Long userId = jwtService.parseUserId(token);
                User user = userMapper.findById(userId);
                if (user != null && user.isActive()) {
                    List<Role> roles = userMapper.findRolesByUserId(userId);
                    if (!roles.isEmpty()) {
                        List<String> roleCodes = roles.stream().map(Role::getCode).toList();
                        LoginUser loginUser = LoginUser.builder()
                                .id(user.getId())
                                .username(user.getUsername())
                                .realName(user.getRealName())
                                .nickname(user.getNickname())
                                .phone(user.getPhone())
                                .avatarUrl(user.getAvatarUrl())
                                .communityId(user.getCommunityId())
                                .openid(user.getOpenid())
                                .roles(roleCodes)
                                .build();
                        List<SimpleGrantedAuthority> authorities = roleCodes.stream()
                                .map(code -> new SimpleGrantedAuthority("ROLE_" + code))
                                .toList();
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(loginUser, null, authorities);
                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    }
                }
            } catch (Exception ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
