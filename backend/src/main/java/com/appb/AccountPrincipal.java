package com.appb;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class AccountPrincipal implements UserDetails {
    private final long id;
    private final String nama;
    private final String username;
    private final String password;
    private final String peran;
    private final String idKelurahan;
    private final String status;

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

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + peran));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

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

    @Override
    public boolean isEnabled() {
        return "Aktif".equals(status);
    }
}
