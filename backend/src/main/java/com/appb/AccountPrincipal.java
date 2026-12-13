package com.appb;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

// gambaran akun APPB yang dapat dipahami oleh mekanisme autentikasi Spring Security.
public class AccountPrincipal implements UserDetails {
    // Data identitas dan status akun
    private final long id;
    private final String nama;
    private final String username;
    private final String password;
    private final String peran;
    private final String idKelurahan;
    private final String status;

    // Mengisi seluruh informasi akun ketika objek AccountPrincipal dibuat.
    public AccountPrincipal(long id, String nama, String username, String password, String peran,
            String idKelurahan, String status) {
        this.id = id;
        this.nama = nama;
        this.username = username;
        this.password = password;
        this.peran = peran;
        this.idKelurahan = idKelurahan;
        this.status = status;
    }

    // Getter untuk mengambil informasi akun dari luar class.
    public long getId() {
        return id;
    }

    public String getNama() {
        return nama;
    }

    public String getPeran() {
        return peran;
    }

    public String getIdKelurahan() {
        return idKelurahan;
    }

    public String getStatus() {
        return status;
    }

    // Memberikan daftar otoritas kepada Spring Security berdasarkan peran akun.
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        // Contoh: peran "Petugas" menghasilkan otoritas "ROLE_Petugas".
        return List.of(new SimpleGrantedAuthority("ROLE_" + peran));
    }

    // Method UserDetails: menyediakan password untuk proses autentikasi.
    @Override
    public String getPassword() {
        return password;
    }

    // Method UserDetails: menyediakan username untuk proses autentikasi.
    @Override
    public String getUsername() {
        return username;
    }

    // Tiga pemeriksaan berikut selalu true, sehingga belum ada pengecekan masa berlaku/kunci akun melalui method ini.
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    // Akun hanya dianggap aktif jika kolom status bernilai tepat "Aktif".
    @Override
    public boolean isEnabled() {
        return "Aktif".equals(status);
    }
}
