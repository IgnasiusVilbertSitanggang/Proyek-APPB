package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AccountService accounts;
    private final Set<String> origins;

    public WebConfig(AccountService accounts, @Value("${appb.allowed-origins:}") String configured) {
        this.accounts = accounts;
        Set<String> allowed = new HashSet<>(List.of(
                "http://127.0.0.1:5173", "http://localhost:5173", "http://192.168.159.128:5173"));
        Arrays.stream(configured.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .forEach(allowed::add);
        this.origins = allowed;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Cache-Control", "no-store");
                String method = request.getMethod();
                String origin = request.getHeader("Origin");
                if (!List.of("GET", "HEAD", "OPTIONS").contains(method) && origin != null
                        && !origins.contains(origin)) {
                    V.fail(403, "Asal permintaan tidak diizinkan.");
                }
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
                    Map<String, Object> user = accounts.activeUser(principal.getId(), principal.getPeran());
                    if (user == null) {
                        SecurityContextHolder.clearContext();
                        HttpSession session = request.getSession(false);
                        if (session != null) {
                            session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
                        }
                    } else {
                        accounts.setCurrent(request, user);
                    }
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }
}
