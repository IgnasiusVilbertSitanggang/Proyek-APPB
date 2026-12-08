package com.appb.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.appb.AccountService;
import com.appb.ApiException;
import com.appb.Db;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ReportControllerTest {
    private static final String WILAYAH_PETUGAS = "73.71.01.1001";
    private static final String WILAYAH_LAPORAN = "73.71.01.1002";
    private static final String ID_LAPORAN = "26";
    private static final String RINGKASAN = "Petugas sudah memastikan lokasi aman dan warga bisa kembali.";
    private static final String ALASAN = "Foto bukti tidak sesuai dengan lokasi laporan.";

    private final Db db = mock(Db.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @TempDir
    Path folderFoto;

    private ReportController controller;

    @BeforeEach
    void siapkanController() {
        controller = new ReportController(db, new AccountService(db), folderFoto);
    }

    @Test
    void laporanWargaTanpaFotoDiterimaDanDicatatTertunda() {
        siapkanTransaksi();
        siapkanKategoriAktif();
        when(db.insert(startsWith("INSERT INTO laporan_bencana"), any(Object[].class))).thenReturn(26L);
        Map<String, Object> laporan = dataLaporan();

        var hasil = controller.buatLaporanJson(laporan, request, response);

        assertEquals(201, hasil.getStatusCode().value());
        assertEquals(Map.of("id_laporan", ID_LAPORAN), hasil.getBody());
        verify(db).insert(startsWith("INSERT INTO laporan_bencana"), eq(WILAYAH_LAPORAN), eq(4L),
                eq(laporan.get("judul_laporan")), eq(laporan.get("deskripsi")), eq(laporan.get("alamat")),
                isNull(), isNull(), any(byte[].class));
        verify(jdbc).update(startsWith("INSERT INTO log_penanganan"), eq(ID_LAPORAN), isNull(),
                eq("Warga"), eq("Warga"), eq("Laporan Masuk"), any(String.class), isNull(), eq("Tertunda"));
    }

    @Test
    void judulKosongDitolakSebelumMenyimpanLaporan() {
        Map<String, Object> laporan = new HashMap<>(dataLaporan());
        laporan.put("judul_laporan", "  ");

        ApiException error = assertThrows(ApiException.class,
                () -> controller.buatLaporanJson(laporan, request, response));

        assertEquals(400, error.getStatus());
        verifyNoInteractions(db);
    }

    @Test
    void laporanAktifDuplikatDitolak() {
        siapkanTransaksi();
        siapkanKategoriAktif();
        when(db.insert(startsWith("INSERT INTO laporan_bencana"), any(Object[].class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry for key 'uq_laporan_aktif'"));

        ApiException error = assertThrows(ApiException.class,
                () -> controller.buatLaporanJson(dataLaporan(), request, response));

        assertEquals(409, error.getStatus());
        verifyNoInteractions(jdbc);
    }

    @ParameterizedTest
    @CsvSource({"setujui,Belum Ditangani", "tolak,Ditolak"})
    void petugasMemverifikasiDanTercatatSebagaiPenanggungJawab(String aksi, String status) {
        siapkanLaporan("Petugas", WILAYAH_LAPORAN, "Tertunda");

        controller.verifikasi(Map.of("id_laporan", List.of(ID_LAPORAN), "aksi", aksi, "alasan", ALASAN), request);

        String alasanTersimpan = "tolak".equals(aksi) ? ALASAN : null;
        verify(jdbc).update(startsWith("UPDATE laporan_bencana"), eq(status), eq(7),
                eq(alasanTersimpan), eq(ID_LAPORAN));
    }

    @Test
    void petugasTidakBisaMemverifikasiDiLuarProvinsinya() {
        siapkanLaporan("Petugas", "12.71.01.1001", "Tertunda");

        ApiException error = assertThrows(ApiException.class, this::setujui);

        assertEquals(403, error.getStatus());
        verifyNoInteractions(jdbc);
    }

    @Test
    void laporanYangSudahResmiTidakBisaDiverifikasiLagi() {
        siapkanLaporan("Petugas", WILAYAH_LAPORAN, "Belum Ditangani");

        ApiException error = assertThrows(ApiException.class, this::setujui);

        assertEquals(409, error.getStatus());
        verifyNoInteractions(jdbc);
    }

    @Test
    void relawanBisaMengubahStatusPenanganan() {
        siapkanLaporan("Relawan", WILAYAH_LAPORAN, "Belum Ditangani");

        controller.tindakan(ID_LAPORAN, Map.of("aksi", "status", "status", "Sedang Ditangani"), request);

        verify(jdbc).update(startsWith("UPDATE laporan_bencana"), eq("Sedang Ditangani"), eq(ID_LAPORAN));
        verify(jdbc).update(startsWith("INSERT INTO log_penanganan"), eq(ID_LAPORAN), isNull(),
                eq("akun_uji"), eq("Relawan"), eq("Ubah Status"), any(String.class),
                eq("Belum Ditangani"), eq("Sedang Ditangani"));
    }

    @Test
    void relawanTidakBisaMenutupLaporan() {
        siapkanLaporan("Relawan", WILAYAH_LAPORAN, "Selesai Ditangani");

        ApiException error = assertThrows(ApiException.class, this::tutupLaporan);

        assertEquals(403, error.getStatus());
        verifyNoInteractions(jdbc);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Selesai Ditangani", "Tidak Memerlukan Tindak Lanjut"})
    void petugasBisaMenutupLaporanDariStatusYangDiizinkan(String statusAwal) {
        siapkanLaporan("Petugas", WILAYAH_LAPORAN, statusAwal);

        tutupLaporan();

        verify(jdbc).update(startsWith("UPDATE laporan_bencana SET status='Case Closed'"),
                eq(RINGKASAN), eq(ID_LAPORAN));
    }

    @Test
    void petugasTidakBisaMenutupLaporanYangMasihDitangani() {
        siapkanLaporan("Petugas", WILAYAH_LAPORAN, "Sedang Ditangani");

        ApiException error = assertThrows(ApiException.class, this::tutupLaporan);

        assertEquals(409, error.getStatus());
        verifyNoInteractions(jdbc);
    }

    private void setujui() {
        controller.verifikasi(Map.of("id_laporan", List.of(ID_LAPORAN), "aksi", "setujui"), request);
    }

    private void tutupLaporan() {
        controller.tindakan(ID_LAPORAN, Map.of("aksi", "tutup", "ringkasan", RINGKASAN), request);
    }

    private void siapkanTransaksi() {
        doAnswer(panggilan -> panggilan.<Supplier<?>>getArgument(0).get()).when(db).tx(any());
        when(db.jdbc()).thenReturn(jdbc);
    }

    private void siapkanKategoriAktif() {
        when(db.one(startsWith("SELECT id_bencana FROM bencana"), eq(4L)))
                .thenReturn(Map.of("id_bencana", 4));
    }

    private void siapkanLaporan(String peran, String wilayah, String status) {
        siapkanTransaksi();
        request.setAttribute(AccountService.USER_ATTRIBUTE, Map.of(
                "id", 7, "peran", peran, "username", "akun_uji", "id_kelurahan", WILAYAH_PETUGAS));
        when(db.one(startsWith("SELECT * FROM laporan_bencana"), eq(ID_LAPORAN)))
                .thenReturn(Map.of("id_kelurahan", wilayah, "status", status));
    }

    private Map<String, Object> dataLaporan() {
        return Map.of("judul_laporan", "Gempa di sekitar permukiman", "id_bencana", 4,
                "id_kelurahan", WILAYAH_LAPORAN, "alamat", "Jalan Mawar, Kecamatan Mariso",
                "deskripsi", "Warga merasakan gempa dan melaporkan kondisi di sekitar permukiman.");
    }
}
