package com.appb.management;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.appb.ApiException;
import com.appb.V;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class ManagementSupportTest {
    @Test
    void membuatAkunMemerlukanKataSandi() {
        ApiException error = assertThrows(ApiException.class,
                () -> ManagementSupport.accountData(dataAkun(), true));

        assertEquals(400, error.getStatus());
    }

    @Test
    void mengubahAkunBolehMengosongkanKataSandi() {
        Map<String, Object> hasil = ManagementSupport.accountData(dataAkun(), false);

        assertEquals("", hasil.get("password"));
        assertEquals("Aktif", hasil.get("status"));
    }

    @Test
    void usernameYangSudahDipakaiPeranLainDitolak() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(startsWith("SELECT 'admin'"), eq("akun_uji"), eq("akun_uji"), eq("akun_uji")))
                .thenReturn(List.of(Map.of("jenis", "petugas", "id", 8)));

        ApiException error = assertThrows(ApiException.class,
                () -> ManagementSupport.validateAccount(jdbc, "relawan", null, dataAkun()));

        assertEquals(409, error.getStatus());
    }

    @Test
    void jumlahYangKosongPadaDataHistorisDiisiNol() {
        Object[] hasil = ManagementSupport.historyData(dataHistoris("2021-04-05"));

        assertEquals(0L, hasil[2]);
        assertEquals(0L, hasil[3]);
        assertEquals(0L, hasil[4]);
        assertEquals(0L, hasil[5]);
        assertEquals("2021-04-05", hasil[7]);
    }

    @Test
    void tanggalHistorisDiMasaDepanDitolak() {
        String besok = V.today().plusDays(1).toString();

        ApiException error = assertThrows(ApiException.class,
                () -> ManagementSupport.historyData(dataHistoris(besok)));

        assertEquals(400, error.getStatus());
        assertEquals("Tanggal tidak boleh di masa depan.", error.getMessage());
    }

    @Test
    void jumlahKorbanNegatifDitolak() {
        Map<String, Object> data = new HashMap<>(dataHistoris("2021-04-05"));
        data.put("jumlah_korban", -1);

        ApiException error = assertThrows(ApiException.class, () -> ManagementSupport.historyData(data));

        assertEquals(400, error.getStatus());
    }

    private Map<String, Object> dataAkun() {
        return Map.of("nama", "Akun Uji", "username", "akun_uji", "instansi", "Posko Uji",
                "id_kelurahan", "73.71.01.1001");
    }

    private Map<String, Object> dataHistoris(String tanggal) {
        return Map.of("tanggal_kejadian", tanggal, "id_kelurahan", "73.71.01.1001", "id_bencana", 4,
                "sumber_data", "Catatan uji APPB");
    }
}
