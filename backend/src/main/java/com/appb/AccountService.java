package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

// Service untuk mencari akun di db dan menyediakan data akun bagi Spring Security.
@Service
public class AccountService implements UserDetailsService {
    // Nama yang dipakai untuk menyimpan data pengguna selama satu request.
    public static final String USER_ATTRIBUTE = "appb.user";

    // Menggabungkan akun dari tiga tabel agar login dapat menggunakan satu mekanisme.
    // Setiap SELECT menghasilkan susunan kolom yang sama: id, nama, username, password, peran, id_kelurahan, status.
    private static final String ACCOUNTS = """
            SELECT id_admin AS id,nama,username,password,'Admin' AS peran,NULL AS id_kelurahan,'Aktif' AS status FROM admin
            UNION ALL SELECT id_petugas,nama,username,password,'Petugas',id_kelurahan,status FROM petugas
            UNION ALL SELECT id_relawan,nama,username,password,'Relawan',id_kelurahan,status FROM relawan
            """;
    private final Db db;

    // CI untuk menggunakan class Db dalam menjalankan query.
    public AccountService(Db db) {
        this.db = db;
    }

    // Dipanggil Spring Security untuk mencari data pengguna berdasarkan username saat login.
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // username dikirim terpisah agar tidak digabung sebagai teks SQL.
        Map<String, Object> found = db.one("SELECT * FROM (" + ACCOUNTS + ") a WHERE username=?", username);
        if (found == null || !"Aktif".equals(String.valueOf(found.get("status")))) {
            throw new UsernameNotFoundException("Akun tidak ditemukan.");
        }
        return principal(found); // Ubah baris database menjadi objek UserDetails.
    }

    // Mengambil data akun terbaru berdasarkan ID dan peran, sekaligus nama kelurahannya.
    public Map<String, Object> activeUser(long id, String peran) {
        Map<String, Object> row = db.one("""
                SELECT a.id,a.nama,a.username,a.peran,a.id_kelurahan,a.status,k.nama_kelurahan
                FROM (""" + ACCOUNTS + ") a LEFT JOIN kelurahan k USING (id_kelurahan) "
                + "WHERE a.id=? AND a.peran=?", id, peran);
        // Kembalikan null jika akun tidak ada atau sudah tidak aktif.
        if (row == null || !"Aktif".equals(String.valueOf(row.get("status")))) {
            return null;
        }
        // Salin hasil query agar dapat disesuaikan tanpa mengubah Map asal.
        Map<String, Object> result = new LinkedHashMap<>(row);
        // Jika ID berupa Number, ubah nilainya menjadi int untuk format data yang digunakan aplikasi.
        if (result.get("id") instanceof Number number) {
            result.put("id", number.intValue());
        }
        return result;
    }

    // Mengambil data pengguna dari request attribute; hasil getAttribute bertipe Object sehingga perlu casting.
    @SuppressWarnings("unchecked")
    public Map<String, Object> current(HttpServletRequest request) {
        return (Map<String, Object>) request.getAttribute(USER_ATTRIBUTE);
    }

    // Menyimpan data pengguna pada request saat ini, bukan pada session permanen.
    public void setCurrent(HttpServletRequest request, Map<String, Object> user) {
        request.setAttribute(USER_ATTRIBUTE, user);
    }

    // Membentuk AccountPrincipal dari satu baris hasil query database.
    private AccountPrincipal principal(Map<String, Object> row) {
        Object id = row.get("id");
        // Pastikan ID menjadi long, baik jika database mengembalikan Number maupun representasi String.
        long numericId = id instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(id));
        // Susun objek principal dengan mengubah nilai kolom menjadi String bila diperlukan.
        return new AccountPrincipal(numericId,
                Objects.toString(row.get("nama"), null), Objects.toString(row.get("username"), null), 
                Objects.toString(row.get("password"), null), Objects.toString(row.get("peran"), null), 
                Objects.toString(row.get("id_kelurahan"), null), Objects.toString(row.get("status"), null));
    }
}
