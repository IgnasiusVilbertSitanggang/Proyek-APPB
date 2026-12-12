# White-box testing APPB

Versi yang diuji berasal dari branch `main` pada [commit `ce12282`](https://github.com/IgnasiusVilbertSitanggang/Proyek-APPB/commit/ce12282571bcf6d647593629a65bebd435b094f9). Pengujian dijalankan pada 12-12-2026 14:28 WIB dengan JDK 21 dan Gradle Wrapper 8.14.3.

Unit test memanggil method Java secara langsung dan memeriksa cabang validasi, respons, atau perubahan yang diminta ke JDBC. Tes yang bergantung pada database menggunakan Mockito untuk menyiapkan data dan memverifikasi interaksi. Ringkasan ini mencakup kasus yang dijalankan dalam lima kelas JUnit.

## Rekap hasil

| Kelas JUnit | Dijalankan | Lulus | Gagal | Dilewati |
|---|---:|---:|---:|---:|
| [`CookieWargaTest`](bukti-white-box/classes/com.appb.CookieWargaTest.html) | 4 | 4 | 0 | 0 |
| [`SessionControllerTest`](bukti-white-box/classes/com.appb.SessionControllerTest.html) | 6 | 6 | 0 | 0 |
| [`ReportControllerTest`](bukti-white-box/classes/com.appb.reports.ReportControllerTest.html) | 12 | 12 | 0 | 0 |
| [`ManagementSupportTest`](bukti-white-box/classes/com.appb.management.ManagementSupportTest.html) | 6 | 6 | 0 | 0 |
| [`ImportControllerTest`](bukti-white-box/classes/com.appb.imports.ImportControllerTest.html) | 5 | 5 | 0 | 0 |
| **Total** | **33** | **33** | **0** | **0** |

Buka [laporan hasil Gradle](bukti-white-box/index.html) di browser untuk melihat hasil eksekusi setiap kasus. Satu method berparameter dapat menghasilkan lebih dari satu kasus uji.

## Menjalankan ulang pengujian

Dari folder utama proyek, masuk ke folder `backend` dan jalankan Gradle Wrapper. Pengujian membutuhkan JDK 21. Eksekusi pertama mengunduh Gradle dan dependensi yang diperlukan.

**macOS atau Linux**

```bash
cd backend
sh ./gradlew clean test
```

**Windows PowerShell**

```powershell
cd backend
.\gradlew.bat clean test
```

Hasil dari eksekusi ulang tersedia di `backend/build/reports/tests/test/index.html`.

## 1. Identifikasi laporan warga melalui cookie

| Method | Tujuan | Input | Output |
|---|---|---|---|
| `V.browserHash()` | Membaca atau menerbitkan cookie pengenal warga dan menghitung hash SHA-256. | Request dengan cookie `appb_warga` jika ada. Response disediakan saat aplikasi dapat menerbitkan cookie baru. | Hash dari token yang sah. Token baru berupa UUID v4 dengan HttpOnly saat cookie perlu diterbitkan. Hasil `null` saat token sah tidak tersedia dan response bernilai `null`. |
| `V.owner()` | Mengecek apakah laporan berasal dari browser pengirim. | Request dan hash pemilik laporan yang tersimpan. | `true` jika hash cocok, atau `false` jika berbeda. |

### Potongan kode program yang diuji

**Pemilihan token dan pemeriksaan kepemilikan**. [`V.java` baris 140–178](../backend/src/main/java/com/appb/V.java)

```java
public static byte[] browserHash(HttpServletRequest request, HttpServletResponse response) {
    String token = null;
    Cookie[] cookies = request.getCookies();
    if (cookies != null) {
        for (Cookie cookie : cookies) {
            String value = cookie.getValue();
            if ("appb_warga".equals(cookie.getName()) && value != null
                    && FORMAT_TOKEN_WARGA.matcher(value).matches()) {
                token = value;
                break;
            }
        }
    }
    if (token == null && response != null) {
        token = UUID.randomUUID().toString();
        Cookie cookie = new Cookie("appb_warga", token);
        cookie.setHttpOnly(true);
        cookie.setPath("/");
        cookie.setMaxAge(365 * 24 * 60 * 60);
        cookie.setAttribute("SameSite", "Strict");
        response.addCookie(cookie);
    }
    if (token == null) {
        return null;
    }
    try {
        return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException error) {
        throw new IllegalStateException(error);
    }
}

public static boolean owner(HttpServletRequest request, Object stored) {
    if (!(stored instanceof byte[] expected)) {
        return false;
    }
    byte[] actual = browserHash(request, null);
    return actual != null && Arrays.equals(expected, actual);
}
```

### Kode unit test

File lengkap [`CookieWargaTest.java`](../backend/src/test/java/com/appb/CookieWargaTest.java). Berikut satu method dari kelas tersebut.

```java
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
```

### Hasil per kasus

| Method uji | Input atau kondisi | Output yang diperiksa | Hasil JUnit |
|---|---|---|---|
| `cookieLamaDanUuidTetapTerhubungKeLaporan [1]` | Cookie lama dengan 64 karakter heksadesimal. | Hash sesuai, kepemilikan cocok untuk hash yang benar, hash berbeda ditolak, dan cookie baru tidak diterbitkan. | Lulus |
| `cookieLamaDanUuidTetapTerhubungKeLaporan [2]` | Cookie UUID v4 yang sah. | UUID menghasilkan hash yang cocok dan dipakai kembali. | Lulus |
| `laporanPertamaMendapatCookieUuid` | Request tanpa cookie dan response tersedia. | Cookie UUID v4 diterbitkan dengan HttpOnly. Hash dikenali setelah cookie dipakai ulang. | Lulus |
| `cookieDenganFormatTidakSahDiabaikan` | Token berupa 36 huruf x dan response `null`. | `browserHash()` mengembalikan `null`. | Lulus |

## 2. Login dan sesi akun

| Method | Tujuan | Input | Output |
|---|---|---|---|
| `SessionController.login()` | Memvalidasi kredensial lalu membuka sesi akun aktif. | Username, kata sandi, request, dan response. | Peran akun serta sesi dengan ID yang diperbarui. Username kosong menghasilkan `400`. Autentikasi gagal menghasilkan `401`. |
| `SessionController.logout()` | Mengakhiri sesi dan menghapus konteks autentikasi. | Request dengan sesi aktif dan response. | Sesi diinvalisasi dan cookie sesi dikirim dengan `Max-Age=0`. |

### Potongan kode program yang diuji

**Pemeriksaan login serta pengakhiran sesi**. [`SessionController.java` baris 43–78](../backend/src/main/java/com/appb/SessionController.java)

```java
public Map<String, Object> login(@RequestBody(required = false) Map<String, Object> body,
        HttpServletRequest request, HttpServletResponse response) {
    Map<String, Object> input = body == null ? Map.of() : body;
    String username = V.value(input.get("username"), "Username", 1, 80);
    String password = V.password(input.get("password"), 1);
    Authentication result;
    try {
        result = authentication.authenticate(new UsernamePasswordAuthenticationToken(username, password));
    } catch (AuthenticationException error) {
        V.fail(401, "Username atau kata sandi salah, atau akun tidak aktif.");
        return Map.of();
    }
    request.getSession(true);
    request.changeSessionId();
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(result);
    SecurityContextHolder.setContext(context);
    repository.saveContext(context, request, response);
    AccountPrincipal principal = (AccountPrincipal) result.getPrincipal();
    return Map.of("peran", principal.getPeran());
}

@PostMapping("/keluar")
public Map<String, Object> logout(HttpServletRequest request, HttpServletResponse response) {
    HttpSession session = request.getSession(false);
    if (session != null) {
        session.invalidate();
    }
    SecurityContextHolder.clearContext();
    Cookie cookie = new Cookie("appb_sesi", "");
    cookie.setHttpOnly(true);
    cookie.setPath("/");
    cookie.setMaxAge(0);
    response.addCookie(cookie);
    return Map.of("pesan", "Berhasil keluar.");
}
```

### Kode unit test

File lengkap [`SessionControllerTest.java`](../backend/src/test/java/com/appb/SessionControllerTest.java). Berikut satu method dari kelas tersebut.

```java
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
```

### Hasil per kasus

| Method uji | Input atau kondisi | Output yang diperiksa | Hasil JUnit |
|---|---|---|---|
| `akunAktifMembukaSesiDanMendapatPeran` | Akun Petugas aktif dan kata sandi benar. | Peran `Petugas` dikembalikan, ID sesi berubah, dan konteks autentikasi tersimpan. | Lulus |
| `sandiSalahAtauAkunNonaktifDitolak [1]` | Akun aktif dengan kata sandi salah. | `ApiException` dengan status `401`. Sesi tidak dibuat. | Lulus |
| `sandiSalahAtauAkunNonaktifDitolak [2]` | Akun nonaktif dengan kata sandi benar. | `ApiException` dengan status `401`. Sesi tidak dibuat. | Lulus |
| `akunTidakDitemukanDitolak` | Username yang tidak terdaftar. | `ApiException` dengan status `401`. Sesi tidak dibuat. | Lulus |
| `usernameKosongDitolakSebelumMembacaDatabase` | Username berisi spasi. | Status `400` muncul sebelum pembacaan database. | Lulus |
| `keluarMengakhiriSesi` | Akun yang sudah memiliki sesi login. | Sesi diinvalisasi, konteks dibersihkan, dan usia cookie sesi menjadi nol. | Lulus |

## 3. Pelaporan, verifikasi, dan penanganan

| Method | Tujuan | Input | Output |
|---|---|---|---|
| `buatLaporanJson()` dan `createReport()` | Memvalidasi laporan warga dan mencatat laporan baru. | JSON laporan berisi judul, kategori, kelurahan, alamat, dan deskripsi. Untuk skenario unit test, laporan dikirim tanpa foto. | Status `201` dan ID laporan jika lolos. Judul kosong menghasilkan `400`, sedangkan laporan aktif duplikat menghasilkan `409`. |
| `verifikasi()` | Menyetujui atau menolak laporan tertunda di provinsi penugasan petugas. | ID laporan, aksi, alasan penolakan jika diperlukan, serta identitas petugas. | Laporan berstatus `Belum Ditangani` atau `Ditolak`. Wilayah di luar penugasan menghasilkan `403` dan laporan yang sudah diperiksa menghasilkan `409`. |
| `tindakan()` | Memperbarui status penanganan atau menutup kasus sesuai peran dan status awal. | ID laporan, aksi, status atau ringkasan yang sesuai, serta identitas petugas atau relawan. | Pembaruan status dan log sesuai aksi. Petugas dapat menutup dari dua status yang diizinkan. Relawan yang mencoba menutup mendapat `403`. |

### Potongan kode program yang diuji

**Penerimaan JSON dan validasi field laporan**. [`ReportController.java` baris 166–181](../backend/src/main/java/com/appb/reports/ReportController.java)

```java
public ResponseEntity<Map<String, Object>> buatLaporanJson(
        @RequestBody(required = false) Map<String, Object> json,
        HttpServletRequest request, HttpServletResponse response) {
    return createReport(json == null ? Map.of() : json, null, request, response);
}

private ResponseEntity<Map<String, Object>> createReport(Map<String, Object> input,
        MultipartFile[] foto, HttpServletRequest request, HttpServletResponse response) {
    if (accounts.current(request) != null) {
        V.fail(403, "Lapor bencana hanya untuk warga. Keluar dari akun terlebih dahulu.");
    }
    String judul = V.value(input.get("judul_laporan"), "Judul", 1, 180);
    long kategori = V.number(input.get("id_bencana"), "Kategori bencana", 1, V.BATAS_ANGKA);
    String kelurahan = V.value(input.get("id_kelurahan"), "Kelurahan/desa", 1, 13);
    String alamat = V.value(input.get("alamat"), "Alamat", 10, 255);
    String deskripsi = V.value(input.get("deskripsi"), "Deskripsi", 20, 10000);
```

**Pencatatan laporan baru dan penanganan duplikasi**. [`ReportController.java` baris 198–216](../backend/src/main/java/com/appb/reports/ReportController.java)

```java
            long generated = db.insert("INSERT INTO laporan_bencana "
                            + "(id_kelurahan,id_bencana,judul_laporan,deskripsi,alamat,nama_pelapor,no_hp_pelapor,token_pelapor_hash)"
                            + " VALUES (?,?,?,?,?,?,?,?)",
                    kelurahan, kategori, judul, deskripsi, alamat, nullable(nama), nullable(hp), hash);
            String laporan = String.valueOf(generated);
            V.savePhotos(db.jdbc(), photos, generated, null, uploadDir, written);
            audit(null, "Laporan Masuk", "Menunggu verifikasi Petugas.", laporan, null, null, "Tertunda");
            return laporan;
        });
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id_laporan", id));
    } catch (RuntimeException error) {
        V.removePhotos(written);
        if (activeDuplicate(error)) {
            V.fail(409, "Sudah ada laporan aktif untuk jenis bencana dan kelurahan ini."
                    + " Pantau Laporan Publik atau Laporan Saya.");
        }
        throw error;
    }
}
```

**Keputusan verifikasi, pembatasan wilayah, dan status tertunda**. [`ReportController.java` baris 360–381](../backend/src/main/java/com/appb/reports/ReportController.java)

```java
String action = V.choice(input.get("aksi"), "Aksi verifikasi", List.of("setujui", "tolak"));
boolean setujui = "setujui".equals(action);
String status = setujui ? "Belum Ditangani" : "Ditolak";
String alasan = setujui ? null : V.value(input.get("alasan"), "Alasan penolakan", 10, 1000);
db.tx(() -> {
    for (String id : ids) {
        Map<String, Object> report = lockedReport(id);
        V.scope(user, text(report.get("id_kelurahan")));
        if (!"Tertunda".equals(text(report.get("status")))) {
            V.fail(409, "Salah satu laporan sudah diverifikasi. Muat ulang antrean.");
        }
        db.jdbc().update("UPDATE laporan_bencana"
                        + " SET status=?,id_petugas=?,waktu_verifikasi=NOW(),alasan_penolakan=?"
                        + " WHERE id_laporan=?",
                status, user.get("id"), alasan, id);
        audit(user, setujui ? "Verifikasi" : "Penolakan",
                firstPresent(alasan, "Laporan disahkan sebagai Resmi."),
                id, null, "Tertunda", status);
    }
    return null;
});
return Map.of("pesan", setujui ? "Laporan disahkan sebagai Resmi." : "Laporan ditolak.");
```

**Pembaruan status penanganan**. [`ReportController.java` baris 425–431](../backend/src/main/java/com/appb/reports/ReportController.java)

```java
if ("status".equals(action)) {
    String status = V.choice(input.get("status"), "Status penanganan", V.PENANGANAN);
    if (status.equals(awal)) {
        V.fail(400, "Status masih sama.");
    }
    db.jdbc().update("UPDATE laporan_bencana SET status=? WHERE id_laporan=?", status, reportId);
    audit(user, "Ubah Status", awal + " menjadi " + status, reportId, null, awal, status);
```

**Pemeriksaan peran dan status awal sebelum penutupan**. [`ReportController.java` baris 445–458](../backend/src/main/java/com/appb/reports/ReportController.java)

```java
} else {
    if (!"Petugas".equals(user.get("peran"))) {
        V.fail(403, "Penutupan laporan hanya untuk Petugas.");
    }
    if (!List.of("Selesai Ditangani", "Tidak Memerlukan Tindak Lanjut").contains(awal)) {
        V.fail(409, "Selesaikan penanganan atau tandai tidak memerlukan tindak lanjut dahulu.");
    }
    String ringkasan = V.value(input.get("ringkasan"), "Ringkasan penutupan", 30, 4000);
    db.jdbc().update("UPDATE laporan_bencana"
            + " SET status='Case Closed',waktu_penutupan=NOW(),ringkasan_penutupan=?"
            + " WHERE id_laporan=?", ringkasan, reportId);
    audit(user, "Case Closed", ringkasan, reportId, null, awal, "Case Closed");
}
return null;
```

### Kode unit test

File lengkap [`ReportControllerTest.java`](../backend/src/test/java/com/appb/reports/ReportControllerTest.java). Berikut satu method dari kelas tersebut.

```java
@Test
void judulKosongDitolakSebelumMenyimpanLaporan() {
    Map<String, Object> laporan = new HashMap<>(dataLaporan());
    laporan.put("judul_laporan", "  ");

    ApiException error = assertThrows(ApiException.class,
            () -> controller.buatLaporanJson(laporan, request, response));

    assertEquals(400, error.getStatus());
    verifyNoInteractions(db);
}
```

### Hasil per kasus

| Method uji | Input atau kondisi | Output yang diperiksa | Hasil JUnit |
|---|---|---|---|
| `laporanWargaTanpaFotoDiterimaDanDicatatTertunda` | JSON laporan warga yang valid tanpa foto. | Respons `201` dengan ID laporan dan pemanggilan pencatatan log `Tertunda`. | Lulus |
| `judulKosongDitolakSebelumMenyimpanLaporan` | Judul laporan berisi spasi. | Status `400` sebelum akses database. | Lulus |
| `laporanAktifDuplikatDitolak` | Penyimpanan laporan memicu duplikasi `uq_laporan_aktif`. | Status `409`. Pencatatan log tidak dijalankan. | Lulus |
| `petugasMemverifikasiDanTercatatSebagaiPenanggungJawab [1]` | Petugas menyetujui laporan `Tertunda` di wilayah penugasan. | Pembaruan ke `Belum Ditangani` dengan ID petugas dan alasan `null`. | Lulus |
| `petugasMemverifikasiDanTercatatSebagaiPenanggungJawab [2]` | Petugas menolak laporan `Tertunda` dengan alasan. | Pembaruan ke `Ditolak` dengan ID petugas dan alasan penolakan. | Lulus |
| `petugasTidakBisaMemverifikasiDiLuarProvinsinya` | Petugas memilih laporan dari provinsi lain. | Status `403` dan tidak ada pemanggilan pembaruan JDBC. | Lulus |
| `laporanYangSudahResmiTidakBisaDiverifikasiLagi` | Petugas memverifikasi laporan yang telah disetujui. | Status `409` dan tidak ada pemanggilan pembaruan JDBC. | Lulus |
| `relawanBisaMengubahStatusPenanganan` | Relawan mengubah `Belum Ditangani` ke `Sedang Ditangani`. | Pembaruan status dan pencatatan log perubahan dipanggil. | Lulus |
| `relawanTidakBisaMenutupLaporan` | Relawan mencoba menutup laporan `Selesai Ditangani`. | Status `403` dan tidak ada pemanggilan pembaruan JDBC. | Lulus |
| `petugasBisaMenutupLaporanDariStatusYangDiizinkan [1]` | Petugas menutup laporan `Selesai Ditangani` dengan ringkasan. | Pembaruan ke `Case Closed` dipanggil. | Lulus |
| `petugasBisaMenutupLaporanDariStatusYangDiizinkan [2]` | Petugas menutup laporan `Tidak Memerlukan Tindak Lanjut` dengan ringkasan. | Pembaruan ke `Case Closed` dipanggil. | Lulus |
| `petugasTidakBisaMenutupLaporanYangMasihDitangani` | Petugas menutup laporan `Sedang Ditangani`. | Status `409` dan tidak ada pemanggilan pembaruan JDBC. | Lulus |

## 4. Validasi akun dan data historis

| Method | Tujuan | Input | Output |
|---|---|---|---|
| `accountData()` dan `V.password()` | Memvalidasi data formulir dan menerapkan aturan kata sandi untuk tambah serta edit akun. | Data akun `Map<String, Object>` dan flag `creating`. | Data akun tervalidasi dengan status bawaan `Aktif`, atau `ApiException` berstatus `400` saat input tidak valid. |
| `validateAccount()` | Memeriksa keunikan username dan kelurahan penugasan. | JdbcTemplate, jenis akun, ID akun jika sedang diubah, dan data akun. | Validasi selesai jika data sah. Username yang sudah dipakai menghasilkan `409`. |
| `historyData()` | Memvalidasi tanggal kejadian dan jumlah pada data historis. | Tanggal, kelurahan, kategori, jumlah korban, dan sumber data. | Array data yang telah diperiksa. Jumlah yang kosong menjadi nol. Jumlah negatif atau tanggal masa depan menghasilkan `400`. |

### Potongan kode program yang diuji

**Validasi tambah dan edit akun serta pemeriksaan username**. [`ManagementSupport.java` baris 19–59](../backend/src/main/java/com/appb/management/ManagementSupport.java)

```java
public static Map<String, Object> accountData(Map<String, Object> body, boolean creating) {
    Map<String, Object> input = body == null ? Map.of() : body;
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("nama", V.value(input.get("nama"), "Nama", 3, 150));
    data.put("username", V.value(input.get("username"), "Username", 3, 80));
    String contact = V.value(input.get("kontak"), "Kontak", 0, 30);
    data.put("kontak", contact.isEmpty() ? null : contact);
    data.put("instansi", V.value(input.get("instansi"), "Instansi", 1, 150));
    data.put("id_kelurahan", V.value(input.get("id_kelurahan"), "Kelurahan penugasan", 1, 13));
    Object status = input.get("status");
    if (status == null || "".equals(status)) {
        status = "Aktif";
    }
    data.put("status", V.choice(status, "Status akun", ACCOUNT_STATUS));
    Object password = input.get("password");
    boolean required = creating || password != null && !"".equals(password);
    data.put("password", V.password(password, required ? 8 : 0));
    if (!USERNAME.matcher(String.valueOf(data.get("username"))).matches()) {
        V.fail(400, "Username hanya boleh memakai huruf, angka, titik, garis bawah atau tanda hubung.");
    }
    return data;
}

public static void validateAccount(JdbcTemplate jdbc, String table, Long id, Map<String, Object> data) {
    List<Map<String, Object>> accounts = jdbc.queryForList(
            "SELECT 'admin' AS jenis,id_admin AS id FROM admin WHERE username=?"
                    + " UNION ALL SELECT 'petugas',id_petugas FROM petugas WHERE username=?"
                    + " UNION ALL SELECT 'relawan',id_relawan FROM relawan WHERE username=?",
            data.get("username"), data.get("username"), data.get("username"));
    for (Map<String, Object> account : accounts) {
        if (!table.equals(String.valueOf(account.get("jenis"))) || id == null
                || !String.valueOf(account.get("id")).equals(String.valueOf(id))) {
            V.fail(409, "Username sudah dipakai.");
        }
    }
    List<Map<String, Object>> kelurahan = jdbc.queryForList(
            "SELECT id_kelurahan FROM kelurahan WHERE id_kelurahan=?", data.get("id_kelurahan"));
    if (kelurahan.isEmpty()) {
        V.fail(400, "Kelurahan penugasan tidak ditemukan.");
    }
}
```

**Validasi kata sandi yang dipanggil oleh accountData()**. [`V.java` baris 57–66](../backend/src/main/java/com/appb/V.java)

```java
public static String password(Object input, int min) {
    if (min == 0 && (input == null || "".equals(input))) {
        return "";
    }
    if (!(input instanceof String) || ((String) input).length() < min || ((String) input).length() > 72
            || ((String) input).strip().isEmpty()) {
        fail(400, "Kata sandi harus berisi " + Math.max(1, min) + "–72 karakter.");
    }
    return (String) input;
}
```

**Validasi tanggal dan angka data historis**. [`ManagementSupport.java` baris 77–103](../backend/src/main/java/com/appb/management/ManagementSupport.java)

```java
public static Object[] historyData(Map<String, Object> body) {
    Map<String, Object> input = body == null ? Map.of() : body;
    String date = V.value(input.get("tanggal_kejadian"), "Tanggal kejadian", 10, 10);
    LocalDate parsed;
    try {
        parsed = LocalDate.parse(date);
    } catch (DateTimeParseException error) {
        V.fail(400, "Tanggal kejadian tidak valid.");
        return new Object[0];
    }
    if (parsed.getYear() < 1000) {
        V.fail(400, "Tanggal kejadian tidak valid.");
    }
    if (parsed.isAfter(V.today())) {
        V.fail(400, "Tanggal tidak boleh di masa depan.");
    }
    return new Object[] {
        V.value(input.get("id_kelurahan"), "Kelurahan", 1, 13),
        V.number(input.get("id_bencana"), "Kategori", 1, V.BATAS_ANGKA),
        count(input.get("jumlah_korban"), "Jumlah korban"),
        count(input.get("jumlah_meninggal"), "Meninggal"),
        count(input.get("jumlah_mengungsi"), "Mengungsi"),
        count(input.get("jumlah_rumah_rusak"), "Rumah rusak"),
        V.value(input.get("sumber_data"), "Sumber data", 1, 180),
        date
    };
}
```

### Kode unit test

File lengkap [`ManagementSupportTest.java`](../backend/src/test/java/com/appb/management/ManagementSupportTest.java). Berikut satu method dari kelas tersebut.

```java
@Test
void membuatAkunMemerlukanKataSandi() {
    ApiException error = assertThrows(ApiException.class,
            () -> ManagementSupport.accountData(dataAkun(), true));

    assertEquals(400, error.getStatus());
}
```

Fixture `dataAkun()` untuk skenario ini

```java
private Map<String, Object> dataAkun() {
    return Map.of("nama", "Akun Uji", "username", "akun_uji", "instansi", "Posko Uji",
            "id_kelurahan", "73.71.01.1001");
}
```

### Hasil per kasus

| Method uji | Input atau kondisi | Output yang diperiksa | Hasil JUnit |
|---|---|---|---|
| `membuatAkunMemerlukanKataSandi` | Data akun tanpa kata sandi dengan `creating=true`. | `ApiException` dengan status `400`. | Lulus |
| `mengubahAkunBolehMengosongkanKataSandi` | Data akun tanpa kata sandi dengan `creating=false`. | Data hasil memuat kata sandi kosong dan status bawaan `Aktif`. | Lulus |
| `usernameYangSudahDipakaiPeranLainDitolak` | Username calon relawan sudah dimiliki petugas. | `ApiException` dengan status `409`. | Lulus |
| `jumlahYangKosongPadaDataHistorisDiisiNol` | Data historis bertanggal sah tanpa angka korban dan kerusakan. | Empat angka bawaan bernilai nol dan tanggal tetap sesuai input. | Lulus |
| `tanggalHistorisDiMasaDepanDitolak` | Tanggal kejadian adalah besok. | Status `400` dengan pesan bahwa tanggal tidak boleh berada di masa depan. | Lulus |
| `jumlahKorbanNegatifDitolak` | Jumlah korban bernilai `-1`. | `ApiException` dengan status `400`. | Lulus |

### Visualisasi satu kasus uji

Skenario ini mengirim data akun yang valid tanpa kata sandi dengan flag tambah akun. Validasi melempar `ApiException` berstatus `400`, sesuai dengan dua assertion pada tes.

![Alur pengujian tambah akun tanpa kata sandi](Contoh_White_Box_Tambah_Akun.png)

## 5. Pratinjau dan penyimpanan impor data petugas

| Method | Tujuan | Input | Output |
|---|---|---|---|
| `upload()`, `readRows()`, dan `handleRows()` | Memeriksa peran Admin, memvalidasi CSV petugas per baris, lalu memproses pratinjau atau penyimpanan. | Jenis impor `petugas`, file CSV, flag `pratinjau`, dan sesi pengguna. | Ringkasan jumlah berhasil dan gagal serta rincian tiap baris. Pada mode simpan, aplikasi menyimpan data valid dan mencatat riwayat impor. Kolom wajib yang hilang menghasilkan `400` dan peran Petugas menghasilkan `403`. |

### Potongan kode program yang diuji

**Pemilihan cabang pratinjau atau simpan**. [`ImportController.java` baris 86–110](../backend/src/main/java/com/appb/imports/ImportController.java)

```java
public Map<String, Object> upload(@PathVariable String jenis,
        @RequestParam(value = "berkas", required = false) MultipartFile berkas,
        @RequestParam(value = "pratinjau", required = false) String pratinjau,
        HttpServletRequest request) throws IOException {
    Map<String, Object> user = accounts.current(request);
    V.roles(user, "Admin");
    String kind = kind(jenis);
    List<SheetRow> rows = readRows(readSheet(berkas), ImportExamples.COLUMNS.get(kind));
    if ("1".equals(pratinjau)) {
        return handleRows(db.jdbc(), kind, rows, user, false);
    }
    String filename = V.value(berkas.getOriginalFilename(), "Nama berkas", 1, 255);
    return db.tx(() -> {
        Map<String, Object> summary = handleRows(db.jdbc(), kind, rows, user, true);
        String label = KIND_NAMES.get(kind);
        db.jdbc().update("INSERT INTO riwayat_impor"
                        + " (id_admin,jenis_impor,nama_file,jumlah_berhasil,jumlah_gagal) VALUES (?,?,?,?,?)",
                user.get("id"), label, filename, summary.get("berhasil"), summary.get("gagal"));
        V.audit(db.jdbc(), user, "Impor " + label,
                filename + " - " + summary.get("berhasil") + " berhasil, " + summary.get("gagal")
                        + " gagal.",
                null, null, null, null);
        return summary;
    });
}
```

**Pemeriksaan kolom wajib**. [`ImportController.java` baris 213–226](../backend/src/main/java/com/appb/imports/ImportController.java)

```java
List<Object> first = lines.isEmpty() ? List.of() : lines.get(0);
List<String> header = new ArrayList<>();
for (Object cell : first) {
    header.add(text(cell, false).toLowerCase(Locale.ROOT));
}
List<String> missing = new ArrayList<>();
for (String column : columns) {
    if (!header.contains(column)) {
        missing.add(column);
    }
}
if (!missing.isEmpty()) {
    V.fail(400, "Kolom wajib belum tersedia: " + String.join(", ", missing) + ".");
}
```

**Validasi baris akun, duplikat, dan penyimpanan**. [`ImportController.java` baris 318–342](../backend/src/main/java/com/appb/imports/ImportController.java)

```java
        Map<String, Object> data = ManagementSupport.accountData(input, true);
        String key = String.valueOf(data.get("username")).toLowerCase(Locale.ROOT);
        if (seen.containsKey(key)) {
            V.fail(409, "Username berulang dalam berkas.");
        }
        if (existingAccount(jdbc, kind, data) != null) {
            note = "Akun sudah tersedia.";
        } else if (save) {
            ManagementSupport.saveAccount(jdbc, kind, null, data);
        } else {
            ManagementSupport.validateAccount(jdbc, kind, null, data);
        }
        seen.put(key, Boolean.TRUE);
    }
    results.add(result(row.number(), true, note));
} catch (RuntimeException error) {
    if (!known(error)) {
        throw error;
    }
    if (save) {
        jdbc.execute("ROLLBACK TO SAVEPOINT baris_impor");
    }
    String note = error instanceof ApiException ? error.getMessage()
            : "Data bertentangan dengan aturan basis data.";
    results.add(result(row.number(), false, note));
```

### Kode unit test

File lengkap [`ImportControllerTest.java`](../backend/src/test/java/com/appb/imports/ImportControllerTest.java). Berikut satu method dari kelas tersebut.

```java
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
```

### Hasil per kasus

| Method uji | Input atau kondisi | Output yang diperiksa | Hasil JUnit |
|---|---|---|---|
| `pratinjauMenerimaStatusAktifHurufKecilTanpaMenyimpanData` | CSV berisi status `aktif` dan status `ditunda` dalam mode pratinjau. | Satu baris valid dan satu gagal dengan alasan status tidak valid. Operasi penyimpanan tidak dipanggil. | Lulus |
| `imporMenyimpanBarisValidDanMencatatJumlahBarisGagal` | CSV berisi satu baris valid dan satu baris tidak valid dalam mode simpan. | Akun valid disimpan sebagai `Aktif`, dan riwayat impor mencatat satu berhasil serta satu gagal. | Lulus |
| `usernamePetugasBerulangDalamSatuBerkasDitandaiGagal` | Username yang sama dikirim dua kali dalam satu CSV. | Satu berhasil dan satu gagal karena username berulang. | Lulus |
| `kolomWajibYangHilangDitolakSebelumMengaksesDatabase` | CSV hanya memiliki kolom nama dan username. | Status `400` dengan pesan kolom wajib. Database tidak diakses. | Lulus |
| `akunPetugasTidakBisaMengimporData` | Akun Petugas mengunggah CSV yang valid. | Status `403` sebelum akses database. | Lulus |

