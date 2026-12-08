package com.appb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CookieWargaTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            "8235cb87-c752-4da2-8bce-c54b17608502"
    })
    void cookieLamaDanUuidTetapTerhubungKeLaporan(String token) throws NoSuchAlgorithmException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("appb_warga", token));
        MockHttpServletResponse response = new MockHttpServletResponse();
        byte[] hashTersimpan = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));

        assertArrayEquals(hashTersimpan, V.browserHash(request, response));
        assertTrue(V.owner(request, hashTersimpan));
        assertFalse(V.owner(request, new byte[32]));
        assertNull(response.getCookie("appb_warga"));
    }

    @Test
    void laporanPertamaMendapatCookieUuid() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        byte[] hash = V.browserHash(request, response);

        Cookie cookie = response.getCookie("appb_warga");
        assertNotNull(cookie);
        assertEquals(4, UUID.fromString(cookie.getValue()).version());
        assertTrue(cookie.isHttpOnly());
        request.setCookies(cookie);
        assertTrue(V.owner(request, hash));
    }

    @Test
    void cookieDenganFormatTidakSahDiabaikan() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("appb_warga", "x".repeat(36)));

        assertNull(V.browserHash(request, null));
    }
}
