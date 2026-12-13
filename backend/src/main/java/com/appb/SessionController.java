package com.appb;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Map;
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

// REST Controller yang menyediakan endpoint terkait login, sesi, logout, dan pemeriksaan database.
@RestController
@RequestMapping("/api") // Semua endpoint di class ini diawali dengan /api.
public class SessionController {
    private final AuthenticationManager authentication; // Memproses autentikasi username dan password.
    private final HttpSessionSecurityContextRepository repository; // Menyimpan SecurityContext ke HTTP Session.
    private final AccountService accounts; // Mengambil informasi akun dari service.
    private final Db db; // Menjalankan query database untuk endpoint pemeriksaan kesiapan.

    // Constructor injection: Spring memberikan dependency yang diperlukan Controller.
    public SessionController(AuthenticationManager authentication,
            HttpSessionSecurityContextRepository repository, AccountService accounts, Db db) {
        this.authentication = authentication;
        this.repository = repository;
        this.accounts = accounts;
        this.db = db;
    }

    // GET /api/sesi: mengembalikan data pengguna yang sudah disiapkan WebConfig pada request ini.
    @GetMapping("/sesi")
    public Map<String, Object> session(HttpServletRequest request) {
        return accounts.current(request);
    }

    // POST /api/masuk: menerima kredensial dari frontend dan menjalankan proses login.
    @PostMapping("/masuk")
    public Map<String, Object> login(@RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request, HttpServletResponse response) {
        // Jika request body kosong, gunakan Map kosong agar pengambilan nilai tidak gagal.
        Map<String, Object> input = body == null ? Map.of() : body;

        // Ambil dan validasi username menggunakan class V.
        String username = V.value(input.get("username"), "Username", 1, 80);

        // Ambil dan validasi password menggunakan aturan pada V.password().
        String password = V.password(input.get("password"), 1);
        Authentication result;
        try {
            // Bungkus username dan password sebagai token lalu minta Spring Security mengautentikasinya.
            // AccountService.loadUserByUsername() digunakan untuk mencari akun selama proses ini.
            result = authentication.authenticate(new UsernamePasswordAuthenticationToken(username, password));
        } catch (AuthenticationException error) {
            // kondisi jika autentikasi gagal
            V.fail(401, "Username atau kata sandi salah, atau akun tidak aktif.");
            return Map.of();
        }
        request.getSession(true); // Ambil session yang ada atau buat session baru jika belum ada.
        request.changeSessionId(); // Ganti ID session setelah login untuk mengurangi risiko session fixation.

        SecurityContext context = SecurityContextHolder.createEmptyContext(); // Buat SecurityContext baru.
        context.setAuthentication(result); // Masukkan hasil autentikasi ke SecurityContext.
        SecurityContextHolder.setContext(context); // Tetapkan context sebagai context aktif pada request ini.

        repository.saveContext(context, request, response); // Simpan context agar dapat dipulihkan pada request berikutnya.
        AccountPrincipal principal = (AccountPrincipal) result.getPrincipal(); // Ambil identitas akun yang berhasil login.
        return Map.of("peran", principal.getPeran()); // Kirim role pengguna ke frontend.
    }

    // POST /api/keluar: mengakhiri sesi pengguna dan membersihkan informasi autentikasi.
    @PostMapping("/keluar")
    public Map<String, Object> logout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false); // Ambil session yang ada tanpa membuat session baru.
        if (session != null) {
            session.invalidate(); // Batalkan session agar tidak dapat digunakan lagi.
        }
        SecurityContextHolder.clearContext(); // Hapus informasi autentikasi dari context saat ini.

        Cookie cookie = new Cookie("appb_sesi", ""); // Buat cookie kosong dengan nama appb_sesi.
        cookie.setHttpOnly(true); // Mencegah JavaScript mengakses cookie ini.
        cookie.setPath("/"); // Atur cakupan cookie ke seluruh path aplikasi.
        cookie.setMaxAge(0); // Meminta browser menghapus cookie.
        response.addCookie(cookie); // Kirim instruksi penghapusan cookie ke browser.
        return Map.of("pesan", "Berhasil keluar.");
    }

    // menguji apakah database dapat dijalankan.
    @GetMapping("/cek")
    public Map<String, Object> ready() {
        db.rows("SELECT id_provinsi FROM provinsi LIMIT 1");
        return Map.of("siap", true);
    }
}
