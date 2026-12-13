package com.appb;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

// Menyediakan konfigurasi keamanan untuk Spring Security
@Configuration
@EnableWebSecurity
public class SecurityConfig {
    @Bean
    @SuppressWarnings("deprecation") // depreciated = usang
    public PasswordEncoder passwordEncoder() {
        return NoOpPasswordEncoder.getInstance();
    }

    // Menyediakan AuthenticationManager yang akan digunakan untuk memproses login.
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    // Repository untuk menyimpan dan mengambil SecurityContext lewat HTTP Session.
    @Bean
    public HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    // Menyusun rangkaian filter yang memproses request sebelum mencapai Controller.
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, HttpSessionSecurityContextRepository repository) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable) // csrf dinonaktifkan
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable) // Tidak menyimpan request yang ditolak
                .securityContext(context -> context.securityContextRepository(repository)) // Simpan SecurityContext melalui HTTP Session.
                // Semua request diizinkan oleh aturan authorization ini; pembatasan role tidak dilakukan di sini.
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll());
        return http.build(); // Membangun dan mengembalikan SecurityFilterChain.
    }
}
