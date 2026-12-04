package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.LinkedHashMap;
import java.util.Map;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class SessionController {
    private final AuthenticationManager authentication;
    private final HttpSessionSecurityContextRepository repository;
    private final AccountService accounts;
    private final Db db;
    private final ObjectMapper mapper;

    public SessionController(AuthenticationManager authentication,
            HttpSessionSecurityContextRepository repository, AccountService accounts, Db db,
            ObjectMapper mapper) {
        this.authentication = authentication;
        this.repository = repository;
        this.accounts = accounts;
        this.db = db;
        this.mapper = mapper;
    }

    @GetMapping("/sesi")
    public ResponseEntity<String> session(HttpServletRequest request) throws JsonProcessingException {
        Map<String, Object> user = accounts.current(request);
        String body = user == null ? "null" : mapper.writeValueAsString(user);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body);
    }

    @PostMapping("/masuk")
    public Map<String, Object> login(@RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request, HttpServletResponse response) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String username = V.value(input.get("username"), "Username", 1, 80);
        String password = V.password(input.get("password"), 1);
        Authentication result;
        try {
            result = authentication.authenticate(new UsernamePasswordAuthenticationToken(username, password));
        } catch (AuthenticationException error) {
            V.fail(401, "Username atau kata sandi salah, atau akun tidak aktif.");
            return Map.of();
        }
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(result);
        SecurityContextHolder.setContext(context);
        repository.saveContext(context, request, response);
        session.setAttribute("appb.account", ((AccountPrincipal) result.getPrincipal()).getId());
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("peran", ((AccountPrincipal) result.getPrincipal()).getPeran());
        return answer;
    }

    @PostMapping("/keluar")
    public Map<String, Object> logout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        ResponseCookie cookie = ResponseCookie.from("appb_sesi", "")
                .httpOnly(true).sameSite("Strict").path("/").maxAge(0).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return Map.of("pesan", "Berhasil keluar.");
    }

    @GetMapping("/cek")
    public Map<String, Object> ready() {
        db.rows("SELECT id_provinsi FROM provinsi LIMIT 1");
        return Map.of("siap", true);
    }
}
