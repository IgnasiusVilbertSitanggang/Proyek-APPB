package com.appb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

class SessionControllerTest {
    private static final String USERNAME = "petugas_uji";
    private static final String SANDI = "SandiAPPBUji!";

    private final Db db = mock(Db.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final SessionController controller = buatController();

    private SessionController buatController() {
        AccountService akun = new AccountService(db);
        SecurityConfig konfigurasi = new SecurityConfig();
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(akun);
        provider.setPasswordEncoder(konfigurasi.passwordEncoder());
        return new SessionController(new ProviderManager(provider),
                konfigurasi.securityContextRepository(), akun, db);
    }

    @AfterEach
    void bersihkanKonteksLogin() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void akunAktifMembukaSesiDanMendapatPeran() {
        siapkanAkun("Aktif");
        String idSesiAwal = request.getSession().getId();

        Map<String, Object> hasil = masuk(SANDI);

        assertEquals("Petugas", hasil.get("peran"));
        assertNotEquals(idSesiAwal, request.getSession(false).getId());
        SecurityContext konteks = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertNotNull(konteks);
        assertEquals(USERNAME, konteks.getAuthentication().getName());
    }

    @ParameterizedTest
    @CsvSource({"Aktif,sandi_salah", "Nonaktif,SandiAPPBUji!"})
    void sandiSalahAtauAkunNonaktifDitolak(String status, String sandiMasuk) {
        siapkanAkun(status);

        ApiException error = assertThrows(ApiException.class, () -> masuk(sandiMasuk));

        assertEquals(401, error.getStatus());
        assertNull(request.getSession(false));
    }

    @Test
    void akunTidakDitemukanDitolak() {
        ApiException error = assertThrows(ApiException.class, () -> masuk(SANDI));

        assertEquals(401, error.getStatus());
        assertNull(request.getSession(false));
    }

    @Test
    void usernameKosongDitolakSebelumMembacaDatabase() {
        Map<String, Object> input = Map.of("username", " ", "password", SANDI);

        ApiException error = assertThrows(ApiException.class, () -> controller.login(input, request, response));

        assertEquals(400, error.getStatus());
        verifyNoInteractions(db);
    }

    @Test
    void keluarMengakhiriSesi() {
        siapkanAkun("Aktif");
        masuk(SANDI);
        MockHttpSession sesi = (MockHttpSession) request.getSession(false);

        controller.logout(request, response);

        assertTrue(sesi.isInvalid());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        Cookie cookie = response.getCookie("appb_sesi");
        assertNotNull(cookie);
        assertEquals(0, cookie.getMaxAge());
    }

    private Map<String, Object> masuk(String sandi) {
        return controller.login(Map.of("username", USERNAME, "password", sandi), request, response);
    }

    private void siapkanAkun(String status) {
        when(db.one(anyString(), eq(USERNAME))).thenReturn(Map.of(
                "id", 7, "nama", "Petugas Uji", "username", USERNAME, "password", SANDI,
                "peran", "Petugas", "id_kelurahan", "73.71.01.1001", "status", status));
    }
}
