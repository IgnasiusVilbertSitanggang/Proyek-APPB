package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AccountService implements UserDetailsService {
    public static final String USER_ATTRIBUTE = "appb.user";
    private static final String ACCOUNTS = """
            SELECT id_admin AS id,nama,username,password,'Admin' AS peran,NULL AS id_kelurahan,'Aktif' AS status FROM admin
            UNION ALL SELECT id_petugas,nama,username,password,'Petugas',id_kelurahan,status FROM petugas
            UNION ALL SELECT id_relawan,nama,username,password,'Relawan',id_kelurahan,status FROM relawan
            """;
    private final Db db;

    public AccountService(Db db) {
        this.db = db;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Map<String, Object> found = db.one("SELECT * FROM (" + ACCOUNTS + ") a WHERE username=?", username);
        if (found == null || !"Aktif".equals(String.valueOf(found.get("status")))) {
            throw new UsernameNotFoundException("Akun tidak ditemukan.");
        }
        return principal(found);
    }

    public Map<String, Object> activeUser(long id, String peran) {
        Map<String, Object> row = db.one("""
                SELECT a.id,a.nama,a.username,a.peran,a.id_kelurahan,a.status,k.nama_kelurahan
                FROM (""" + ACCOUNTS + ") a LEFT JOIN kelurahan k USING (id_kelurahan) "
                + "WHERE a.id=? AND a.peran=?", id, peran);
        if (row == null || !"Aktif".equals(String.valueOf(row.get("status")))) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>(row);
        if (result.get("id") instanceof Number number) {
            result.put("id", number.intValue());
        }
        return result;
    }
    
    @SuppressWarnings("unchecked")
    public Map<String, Object> current(HttpServletRequest request) {
        return request.getAttribute(USER_ATTRIBUTE) instanceof Map<?, ?> user ? (Map<String, Object>) user : null;
    }

    public void setCurrent(HttpServletRequest request, Map<String, Object> user) {
        request.setAttribute(USER_ATTRIBUTE, user);
    }

    private AccountPrincipal principal(Map<String, Object> row) {
        Object id = row.get("id");
        long numericId = id instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(id));
        return new AccountPrincipal(numericId,
                Objects.toString(row.get("nama"), null), Objects.toString(row.get("username"), null),
                Objects.toString(row.get("password"), null), Objects.toString(row.get("peran"), null),
                Objects.toString(row.get("id_kelurahan"), null), Objects.toString(row.get("status"), null));
    }
}
