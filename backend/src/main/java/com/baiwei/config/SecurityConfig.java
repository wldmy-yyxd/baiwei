package com.baiwei.config;

import com.baiwei.entity.SysUser;
import com.baiwei.mapper.SysUserMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${baiwei.cors.allowed-origins:http://localhost:5173,http://localhost:5174}") String origins) {
        CorsConfiguration c = new CorsConfiguration();
        // Configurable allow-list (CORS_ALLOWED_ORIGINS). Default: local dev only.
        c.setAllowedOriginPatterns(java.util.Arrays.stream(origins.split(","))
                .map(String::trim).filter(x -> !x.isEmpty()).toList());
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("*"));
        c.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource s = new UrlBasedCorsConfigurationSource();
        s.registerCorsConfiguration("/**", c);
        return s;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtUtil jwt, TokenBlacklist blacklist,
                                           SysUserMapper userMapper) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .cors(cors -> {})
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/merchants", "/api/merchants/**", "/api/announcements").permitAll()
                // /druid/** = Druid monitoring page; it has its own login
                // (DRUID_LOGIN_USERNAME/PASSWORD), so permitAll here is safe.
                // CSRF is disabled and sessions are stateless for the JWT API;
                // the Druid servlet keeps its own login state in the servlet
                // session, which Spring Security does not block.
                .requestMatchers("/ws/**", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/uploads/**", "/error", "/druid/**").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, res, e) -> writeJson(res, 401, "未登录或登录已过期"))
                .accessDeniedHandler((req, res, e) -> writeJson(res, 403, "无权访问该资源")))
            .addFilterBefore(new JwtFilter(jwt, blacklist, userMapper), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    static void writeJson(HttpServletResponse res, int code, String message) throws IOException {
        res.setStatus(code);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"code\":" + code + ",\"message\":\"" + message + "\",\"data\":null}");
    }

    static class JwtFilter extends OncePerRequestFilter {
        private final JwtUtil jwt;
        private final TokenBlacklist blacklist;
        private final SysUserMapper userMapper;

        JwtFilter(JwtUtil jwt, TokenBlacklist blacklist, SysUserMapper userMapper) {
            this.jwt = jwt; this.blacklist = blacklist; this.userMapper = userMapper;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                throws ServletException, IOException {
            String header = req.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                String token = header.substring(7).trim();
                if (!blacklist.isRevoked(token)) {
                    Claims claims = jwt.parse(token);
                    if (claims != null) {
                        try {
                            Long userId = Long.valueOf(claims.getSubject());
                            SysUser user = userMapper.selectById(userId);
                            if (user != null && Boolean.TRUE.equals(user.getEnabled())) {
                                var auth = new UsernamePasswordAuthenticationToken(userId, token,
                                        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
                                SecurityContextHolder.getContext().setAuthentication(auth);
                            }
                        } catch (Exception ignored) {
                            // invalid token -> stays unauthenticated, entry point returns 401
                        }
                    }
                }
            }
            chain.doFilter(req, res);
        }
    }
}
