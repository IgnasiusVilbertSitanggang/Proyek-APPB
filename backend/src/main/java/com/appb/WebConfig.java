package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AccountService accounts;
    
    private final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private final Set<String> ORIGINS = Set.of("http://127.0.0.1:5173", "http://localhost:5173");

    public WebConfig(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Cache-Control", "no-store");
                String origin = request.getHeader("Origin");
                if (!SAFE_METHODS.contains(request.getMethod()) && origin != null && !ORIGINS.contains(origin)) {
                    V.fail(403, "Asal permintaan tidak diizinkan.");
                }
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
                    Map<String, Object> user = accounts.activeUser(principal.getId(), principal.getPeran());
                    if (user == null) {
                        // mengakhiri sesi
                        SecurityContextHolder.clearContext();
                        HttpSession session = request.getSession(false);
                        if (session != null) {
                            session.invalidate();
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
