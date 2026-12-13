package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Menyediakan konfigurasi tambahan Spring MVC, khususnya interceptor untuk request API
@Configuration
public class WebConfig implements WebMvcConfigurer {
    // Origin frontend yang diizinkan untuk request yang diperiksa oleh interceptor
    private static final Set<String> ORIGINS = Set.of("http://localhost:5173", "http://127.0.0.1:5173");
    private final AccountService accounts;

    // CI: Spring memberikan AccountService agar akun dapat diperiksa
    public WebConfig(AccountService accounts) {
        this.accounts = accounts;
    }

    // Mendaftarkan interceptor sebelum request diteruskan ke Controller
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            // preHandle dijalankan sebelum method Controller untuk request yang cocok.
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                // Meminta browser agar tidak menyimpan response API sebagai cache.
                response.setHeader("Cache-Control", "no-store");
                String method = request.getMethod(); // Mengambil HTTP method, misalnya GET atau POST.
                String origin = request.getHeader("Origin"); // Mengambil asal request dari header Origin.

                if (!List.of("GET", "HEAD", "OPTIONS").contains(method) && origin != null
                        && !ORIGINS.contains(origin)) {
                    V.fail(403, "Asal permintaan tidak diizinkan.");
                }

                // Mengambil informasi autentikasi yang sedang aktif
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
                    // Periksa ulang ke database apakah akun dengan ID dan peran tersebut masih aktif.
                    Map<String, Object> user = accounts.activeUser(principal.getId(), principal.getPeran());
                    if (user == null) {
                        SecurityContextHolder.clearContext();
                        HttpSession session = request.getSession(false);
                        if (session != null) {
                            session.invalidate();
                        }
                    } else {
                        // Simpan data akun untuk digunakan Controller selama request ini berlangsung.
                        accounts.setCurrent(request, user);
                    }
                }
                return true; // Mengizinkan request melanjutkan proses ke Controller.
            }
        }).addPathPatterns("/api/**"); // Interceptor hanya berlaku untuk URL yang diawali /api/.
    }
}
