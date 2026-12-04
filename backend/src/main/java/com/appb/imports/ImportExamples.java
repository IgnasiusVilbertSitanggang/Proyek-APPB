package com.appb.imports;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ImportExamples {
    private static final List<String> ACCOUNT_COLUMNS =
            List.of("nama", "username", "password", "kontak", "instansi", "id_kelurahan", "status");

    public static final Map<String, List<String>> COLUMNS;
    public static final Map<String, List<List<String>>> EXAMPLES;

    static {
        Map<String, List<String>> columns = new LinkedHashMap<>();
        columns.put("wilayah", List.of("nama_provinsi", "nama_kota", "nama_kecamatan", "nama_kelurahan"));
        columns.put("petugas", ACCOUNT_COLUMNS);
        columns.put("relawan", ACCOUNT_COLUMNS);
        columns.put("historis", List.of("id_kelurahan", "id_bencana", "tanggal_kejadian", "jumlah_korban",
                "jumlah_meninggal", "jumlah_mengungsi", "jumlah_rumah_rusak", "sumber_data"));
        COLUMNS = Collections.unmodifiableMap(columns);

        Map<String, List<List<String>>> examples = new LinkedHashMap<>();
        examples.put("wilayah", List.of(
                List.of("Aceh", "Kota Banda Aceh", "Baiturrahman", "Kampung Baru"),
                List.of("Aceh", "Kota Banda Aceh", "Baiturrahman", "Kelurahan Contoh APPB")));
        examples.put("petugas", List.of(
                List.of("Petugas Contoh Satu", "petugas_contoh_001", "Contoh2026!", "081234567890",
                        "BPBD Contoh", "11.71.01.2001", "Aktif"),
                List.of("Petugas Contoh Dua", "petugas_contoh_002", "Contoh2026!", "081234567891",
                        "BPBD Contoh", "11.73.02.2015", "Aktif")));
        examples.put("relawan", List.of(
                List.of("Relawan Contoh Satu", "relawan_contoh_001", "Contoh2026!", "081234567892",
                        "Relawan Contoh", "11.71.01.2001", "Aktif"),
                List.of("Relawan Contoh Dua", "relawan_contoh_002", "Contoh2026!", "081234567893",
                        "Relawan Contoh", "11.73.02.2015", "Aktif")));
        examples.put("historis", List.of(
                List.of("11.71.01.2001", "1", "2026-11-01", "3", "0", "5", "2",
                        "Data contoh BPBD Banda Aceh"),
                List.of("11.73.02.2015", "2", "2026-11-20", "1", "0", "2", "1",
                        "Data contoh Posko Lhokseumawe")));
        EXAMPLES = Collections.unmodifiableMap(examples);
    }

    private ImportExamples() {
    }
}
