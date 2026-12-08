package com.appb.imports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.appb.AccountService;
import com.appb.ApiException;
import com.appb.Db;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;

class ImportControllerTest {
    private static final String HEADER = "nama,username,password,kontak,instansi,id_kelurahan,status";
    private static final String KELURAHAN = "73.71.01.1001";
    private static final String BARIS_VALID =
            "Dina Uji,petugas_dina,SandiImpor!,,Posko Uji," + KELURAHAN + ",aktif";
    private static final String BARIS_INVALID =
            "Rudi Uji,petugas_rudi,SandiImpor!,,Posko Uji," + KELURAHAN + ",ditunda";

    private final Db db = mock(Db.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ImportController controller = new ImportController(db, new AccountService(db));

    @Test
    void pratinjauMenerimaStatusAktifHurufKecilTanpaMenyimpanData() throws IOException {
        siapkanKelurahan();
        MockMultipartFile berkas = csv(HEADER + "\n" + BARIS_VALID + "\n" + BARIS_INVALID);

        Map<String, Object> hasil = controller.upload("petugas", berkas, "1", request("Admin"));

        assertEquals(1, hasil.get("berhasil"));
        assertEquals(1, hasil.get("gagal"));
        cekBarisKetigaGagal(hasil, "Status akun tidak valid.");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void imporMenyimpanBarisValidDanMencatatJumlahBarisGagal() throws IOException {
        siapkanKelurahan();
        doAnswer(panggilan -> panggilan.<Supplier<?>>getArgument(0).get()).when(db).tx(any());
        MockMultipartFile berkas = csv(HEADER + "\n" + BARIS_VALID + "\n" + BARIS_INVALID);

        Map<String, Object> hasil = controller.upload("petugas", berkas, "0", request("Admin"));

        assertEquals(1, hasil.get("berhasil"));
        assertEquals(1, hasil.get("gagal"));
        verify(jdbc).update(startsWith("INSERT INTO petugas"), eq("Dina Uji"), eq("petugas_dina"),
                isNull(), eq("Posko Uji"), eq(KELURAHAN), eq("Aktif"), eq("SandiImpor!"));
        verify(jdbc).update(startsWith("INSERT INTO riwayat_impor"), eq(1), eq("Petugas"),
                eq("petugas_uji.csv"), eq(1), eq(1));
    }

    @Test
    void usernamePetugasBerulangDalamSatuBerkasDitandaiGagal() throws IOException {
        siapkanKelurahan();
        MockMultipartFile berkas = csv(HEADER + "\n" + BARIS_VALID + "\n" + BARIS_VALID);

        Map<String, Object> hasil = controller.upload("petugas", berkas, "1", request("Admin"));

        assertEquals(1, hasil.get("berhasil"));
        assertEquals(1, hasil.get("gagal"));
        cekBarisKetigaGagal(hasil, "Username berulang dalam berkas.");
    }

    @Test
    void kolomWajibYangHilangDitolakSebelumMengaksesDatabase() {
        MockMultipartFile berkas = csv("nama,username\nDina Uji,petugas_dina");

        ApiException error = assertThrows(ApiException.class,
                () -> controller.upload("petugas", berkas, "1", request("Admin")));

        assertEquals(400, error.getStatus());
        assertTrue(error.getMessage().contains("Kolom wajib"));
        verifyNoInteractions(db);
    }

    @Test
    void akunPetugasTidakBisaMengimporData() {
        MockMultipartFile berkas = csv(HEADER + "\n" + BARIS_VALID);

        ApiException error = assertThrows(ApiException.class,
                () -> controller.upload("petugas", berkas, "1", request("Petugas")));

        assertEquals(403, error.getStatus());
        verifyNoInteractions(db);
    }

    private void siapkanKelurahan() {
        when(db.jdbc()).thenReturn(jdbc);
        when(jdbc.queryForList(startsWith("SELECT id_kelurahan FROM kelurahan"), eq(KELURAHAN)))
                .thenReturn(List.of(Map.of("id_kelurahan", KELURAHAN)));
    }

    private void cekBarisKetigaGagal(Map<String, Object> hasil, String catatan) {
        List<?> baris = assertInstanceOf(List.class, hasil.get("hasil"));
        Map<?, ?> barisSalah = assertInstanceOf(Map.class, baris.get(1));
        assertEquals(3, barisSalah.get("baris"));
        assertEquals(false, barisSalah.get("berhasil"));
        assertEquals(catatan, barisSalah.get("catatan"));
    }

    private MockHttpServletRequest request(String peran) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AccountService.USER_ATTRIBUTE, Map.of(
                "id", 1, "peran", peran, "username", "akun_uji"));
        return request;
    }

    private MockMultipartFile csv(String isi) {
        return new MockMultipartFile("berkas", "petugas_uji.csv", "text/csv",
                isi.getBytes(StandardCharsets.UTF_8));
    }
}
