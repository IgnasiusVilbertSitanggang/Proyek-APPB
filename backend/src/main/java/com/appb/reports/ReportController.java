package com.appb.reports;

import com.appb.AccountService;
import com.appb.Db;
import com.appb.V;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class ReportController {
    private static final String GEOGRAPHIC = " JOIN kelurahan kd USING (id_kelurahan)"
            + " JOIN kecamatan kc USING (id_kecamatan) JOIN kota ko USING (id_kota)"
            + " JOIN provinsi pv USING (id_provinsi)";
    private static final String GEO_NAMES = "kd.nama_kelurahan,kc.nama_kecamatan,ko.nama_kota,pv.nama_provinsi";
    private static final String KNOWN = "l.status NOT IN ('Tertunda','Ditolak')";
    private static final Pattern USABLE_PHOTO = Pattern.compile("^uploads/([a-f0-9-]{36}\\.(?:jpg|png|webp))$");
    private static final Set<String> HIDDEN_FIELDS = Set.of(
            "token_pelapor_hash", "nama_pelapor", "no_hp_pelapor", "alasan_penolakan");
    private static final List<String> VICTIM_NAMES = List.of(
            "Luka-luka", "Hilang", "Meninggal", "Mengungsi", "Selamat");
    private static final Map<String, Region> REGIONS = Map.of(
            "provinsi", new Region("id_provinsi", "nama_provinsi", null),
            "kota", new Region("id_kota", "nama_kota", "id_provinsi"),
            "kecamatan", new Region("id_kecamatan", "nama_kecamatan", "id_kota"),
            "kelurahan", new Region("id_kelurahan", "nama_kelurahan", "id_kecamatan"));

    private final Db db;
    private final AccountService accounts;
    private final Path uploadDir;

    public ReportController(Db db, AccountService accounts,
            @Value("${appb.upload-dir:uploads}") Path uploadDir) {
        this.db = db;
        this.accounts = accounts;
        this.uploadDir = uploadDir;
    }

    @GetMapping("/wilayah/{tingkat}")
    public List<Map<String, Object>> wilayah(@PathVariable String tingkat,
            @RequestParam Map<String, String> query) {
        String level = V.choice(tingkat, "Tingkat wilayah", REGIONS.keySet());
        Region region = REGIONS.get(level);
        String select = "SELECT " + region.id() + " AS id," + region.name() + " AS nama FROM " + level;
        String order = " ORDER BY " + region.name() + "," + region.id();
        if (region.parent() == null) {
            return db.rows(select + order);
        }
        String induk = V.value(query.get("induk"), "Kode wilayah induk", 1, 13);
        return db.rows(select + " WHERE " + region.parent() + "=?" + order, induk);
    }

    @GetMapping("/kategori")
    public List<Map<String, Object>> kategori(@RequestParam Map<String, String> query,
            HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        boolean all = "1".equals(query.get("semua")) && user != null && "Admin".equals(user.get("peran"));
        return db.rows("SELECT id_bencana,nama_bencana,deskripsi,status FROM bencana "
                + (all ? "" : "WHERE status='Aktif' ") + "ORDER BY nama_bencana");
    }

    @GetMapping("/ringkasan")
    public Map<String, Object> ringkasan(@RequestParam Map<String, String> query,
            HttpServletRequest request) {
        String mode = mode(query.get("mode"), List.of("publik", "wilayah", "admin"));
        Visibility visibility = visibility(mode, accounts.current(request), request);
        String sql = "SELECT COUNT(*) AS semua,"
                + " COALESCE(SUM(" + KNOWN + "),0) AS resmi,"
                + " COALESCE(SUM(l.status='Tertunda'),0) AS tertunda,"
                + " COALESCE(SUM(l.status='Sedang Ditangani'),0) AS sedang,"
                + " COALESCE(SUM(l.status='Case Closed'),0) AS tutup"
                + " FROM laporan_bencana l WHERE " + visibility.where();
        return db.one(sql, visibility.parameters().toArray());
    }

    @GetMapping("/laporan")
    public Map<String, Object> laporan(@RequestParam Map<String, String> query,
            HttpServletRequest request) {
        String mode = mode(query.get("mode"), List.of("publik", "saya", "wilayah", "admin"));
        Visibility visibility = visibility(mode, accounts.current(request), request);
        List<String> filters = new ArrayList<>();
        List<Object> parameters = new ArrayList<>(visibility.parameters());
        filters.add(visibility.where());
        Map<String, String> columns = new LinkedHashMap<>();
        columns.put("provinsi", "pv.id_provinsi");
        columns.put("kota", "ko.id_kota");
        columns.put("kecamatan", "kc.id_kecamatan");
        columns.put("kelurahan", "l.id_kelurahan");
        columns.put("kategori", "l.id_bencana");
        for (Map.Entry<String, String> filter : columns.entrySet()) {
            String raw = query.get(filter.getKey());
            if (truthy(raw)) {
                filters.add(filter.getValue() + "=?");
                parameters.add(V.value(raw, "Filter", 1, 13));
            }
        }
        String status = query.get("status");
        if (truthy(status)) {
            filters.add("l.status=?");
            parameters.add(V.choice(status, "Status", V.STATUS));
        }
        if ("1".equals(query.get("resmi"))) {
            filters.add(KNOWN);
        }
        String search = query.get("q");
        if (truthy(search)) {
            String q = V.value(search, "Pencarian", 1, 180);
            filters.add("(LOCATE(?,l.judul_laporan)>0 OR LOCATE(?,kd.nama_kelurahan)>0 OR l.id_laporan=?)");
            String id = q.replaceFirst("(?i)^APPB-", "");
            parameters.add(q);
            parameters.add(q);
            parameters.add(id.matches("[0-9]{1,15}") ? id : "0");
        }
        String rawPage = query.get("halaman");
        long page = V.number(rawPage == null ? "1" : rawPage, "Halaman", 1, 1000000);
        String from = "FROM laporan_bencana l" + GEOGRAPHIC
                + " JOIN bencana b USING (id_bencana) WHERE " + String.join(" AND ", filters);
        Map<String, Object> counted = db.one("SELECT COUNT(*) AS total " + from, parameters.toArray());
        int total = counted == null || counted.get("total") == null ? 0
                : Math.toIntExact(((Number) counted.get("total")).longValue());
        String direction = "wilayah".equals(mode) && "Tertunda".equals(query.get("status")) ? "ASC" : "DESC";
        List<Object> listParameters = new ArrayList<>(parameters);
        listParameters.add((page - 1) * 20L);
        List<Map<String, Object>> list = db.rows("SELECT l.id_laporan,l.judul_laporan,l.status,l.waktu_laporan,"
                + "b.nama_bencana," + GEO_NAMES + " " + from + " ORDER BY l.waktu_laporan " + direction
                + ",l.id_laporan " + direction + " LIMIT 20 OFFSET ?", listParameters.toArray());
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("list", list);
        answer.put("total", total);
        answer.put("halaman", Math.toIntExact(page));
        return answer;
    }

    @PostMapping(value = "/laporan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> buatLaporan(
            @RequestParam Map<String, String> form,
            @RequestParam(value = "foto", required = false) MultipartFile[] foto,
            HttpServletRequest request, HttpServletResponse response) {
        return createReport(input(form, null), foto, request, response);
    }

    @PostMapping(value = "/laporan", consumes = MediaType.APPLICATION_JSON_VALUE)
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
        String nama = V.value(input.get("nama_pelapor"), "Nama pelapor", 0, 150);
        String hp = V.value(input.get("no_hp_pelapor"), "Nomor HP", 0, 30).replaceAll("[\\s-]", "");
        if (!hp.isEmpty() && !hp.matches("0[0-9]{9,12}")) {
            V.fail(400, "Nomor HP harus diawali 0 dan berisi 10–13 digit.");
        }
        List<V.Photo> photos = V.validPhotos(foto);
        List<Path> written = new ArrayList<>();
        byte[] hash = V.browserHash(request, response);
        try {
            String id = transaction(() -> {
                Map<String, Object> active = db.one(
                        "SELECT id_bencana FROM bencana WHERE id_bencana=? AND status='Aktif' FOR SHARE",
                        kategori);
                if (active == null) {
                    V.fail(400, "Pilih kategori bencana yang aktif.");
                }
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

    @GetMapping("/laporan/{id}")
    public Map<String, Object> detail(@PathVariable String id,
            @RequestParam Map<String, String> query, HttpServletRequest request) {
        String reportId = V.reportId(id);
        Map<String, Object> report = db.one("SELECT l.*,b.nama_bencana,p.nama AS nama_petugas," + GEO_NAMES
                + " FROM laporan_bencana l" + GEOGRAPHIC
                + " JOIN bencana b USING (id_bencana) LEFT JOIN petugas p USING (id_petugas)"
                + " WHERE l.id_laporan=?", reportId);
        if (report == null) {
            V.fail(404, "Laporan tidak ditemukan.");
        }
        Map<String, Object> user = accounts.current(request);
        Access access = checkAccess(request, report, user, "1".equals(query.get("internal")));
        List<Map<String, Object>> timeline = db.rows("SELECT aksi,waktu_log,status_awal,status_akhir,id_log"
                + " FROM log_penanganan WHERE id_laporan=? AND status_akhir IS NOT NULL"
                + " ORDER BY waktu_log,id_log", reportId);
        List<Map<String, Object>> storedPhotos = db.rows("SELECT f.id_foto,f.id_pembaruan,f.url_foto FROM foto f"
                + " LEFT JOIN pembaruan_laporan p USING (id_pembaruan)"
                + " WHERE f.id_laporan=? OR p.id_laporan=? ORDER BY f.id_foto", reportId, reportId);
        List<Map<String, Object>> updates = db.rows("SELECT id_pembaruan,nama_pengirim,deskripsi,waktu_pembaruan"
                + " FROM pembaruan_laporan WHERE id_laporan=? ORDER BY waktu_pembaruan DESC,id_pembaruan DESC",
                reportId);
        Map<String, Object> answer = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : report.entrySet()) {
            if (!HIDDEN_FIELDS.contains(entry.getKey())) {
                answer.put(entry.getKey(), entry.getValue());
            }
        }
        answer.put("nama_pelapor", access.staff() || access.self() ? report.get("nama_pelapor") : null);
        answer.put("no_hp_pelapor", access.staff() || access.self() ? report.get("no_hp_pelapor") : null);
        answer.put("alasan_penolakan", access.staff() || access.self() ? report.get("alasan_penolakan") : null);
        List<Map<String, Object>> photos = new ArrayList<>();
        for (Map<String, Object> photo : storedPhotos) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id_foto", photo.get("id_foto"));
            item.put("id_pembaruan", photo.get("id_pembaruan"));
            item.put("tersedia", usableName(photo.get("url_foto")) != null);
            photos.add(item);
        }
        answer.put("pembaruan", updates);
        answer.put("foto", photos);
        answer.put("riwayat", timeline);
        boolean tertunda = "Tertunda".equals(text(report.get("status")));
        answer.put("boleh_susulan", (access.self() && tertunda)
                || (canWork(user, report) && V.PENANGANAN.contains(text(report.get("status")))));
        return answer;
    }

    @GetMapping("/foto/{id}")
    public ResponseEntity<byte[]> foto(@PathVariable String id, HttpServletRequest request) {
        String photoId = V.reportId(id);
        Map<String, Object> photo = db.one("SELECT f.url_foto,l.id_kelurahan,l.status,l.token_pelapor_hash"
                + " FROM foto f LEFT JOIN pembaruan_laporan p USING (id_pembaruan)"
                + " JOIN laporan_bencana l ON l.id_laporan=COALESCE(f.id_laporan,p.id_laporan)"
                + " WHERE f.id_foto=?", photoId);
        if (photo == null) {
            V.fail(404, "Foto tidak ditemukan.");
        }
        checkAccess(request, photo, accounts.current(request), false);
        String fileName = usableName(photo.get("url_foto"));
        if (fileName == null) {
            V.fail(404, "Foto ini hanya contoh pada data dummy.");
        }
        byte[] content;
        try {
            content = Files.readAllBytes(uploadDir.resolve(fileName));
        } catch (IOException error) {
            V.fail(404, "Foto tidak ditemukan.");
            return null;
        }
        return ResponseEntity.ok().header("X-Content-Type-Options", "nosniff")
                .contentType(photoType(fileName)).body(content);
    }

    @PostMapping(value = "/laporan/{id}/susulan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> susulan(@PathVariable String id,
            @RequestParam Map<String, String> form,
            @RequestParam(value = "foto", required = false) MultipartFile[] foto,
            HttpServletRequest request) {
        return createFollowUp(id, input(form, null), foto, request);
    }

    @PostMapping(value = "/laporan/{id}/susulan", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> susulanJson(@PathVariable String id,
            @RequestBody(required = false) Map<String, Object> json,
            HttpServletRequest request) {
        return createFollowUp(id, json == null ? Map.of() : json, null, request);
    }

    private ResponseEntity<Map<String, Object>> createFollowUp(String id, Map<String, Object> input,
            MultipartFile[] foto, HttpServletRequest request) {
        String reportId = V.reportId(id);
        String isi = V.value(input.get("deskripsi"), "Isi pembaruan", 10, 500);
        String nama = V.value(input.get("nama_pengirim"), "Nama pengirim", 0, 150);
        List<V.Photo> photos = V.validPhotos(foto);
        if (photos.size() > 3) {
            V.fail(400, "Pembaruan dapat memuat paling banyak 3 foto.");
        }
        List<Path> written = new ArrayList<>();
        try {
            transaction(() -> {
                Map<String, Object> report = lockedReport(reportId);
                Map<String, Object> user = accounts.current(request);
                boolean byStaff = canWork(user, report) && V.PENANGANAN.contains(text(report.get("status")));
                boolean byOwner = V.owner(request, report.get("token_pelapor_hash"))
                        && "Tertunda".equals(text(report.get("status")));
                if (!byStaff && !byOwner) {
                    V.fail(403, "Pembaruan tidak dibuka untuk laporan ini.");
                }
                String pengirim = byStaff && user != null ? firstPresent(text(user.get("nama")), nama)
                        : nullable(nama);
                long updateId = db.insert(
                        "INSERT INTO pembaruan_laporan (id_laporan,nama_pengirim,deskripsi) VALUES (?,?,?)",
                        reportId, pengirim, isi);
                V.savePhotos(db.jdbc(), photos, null, updateId, uploadDir, written);
                return null;
            });
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("pesan", "Pembaruan tersimpan."));
        } catch (RuntimeException error) {
            V.removePhotos(written);
            throw error;
        }
    }

    @PostMapping("/verifikasi")
    public Map<String, Object> verifikasi(@RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Petugas");
        Map<String, Object> input = body == null ? Map.of() : body;
        Object raw = input.get("id_laporan");
        List<?> submitted;
        if (raw instanceof List<?> found && !found.isEmpty() && found.size() <= 20) {
            submitted = found;
        } else {
            V.fail(400, "Pilih hingga 20 laporan.");
            return Map.of();
        }
        TreeSet<String> ids = new TreeSet<>();
        for (Object item : submitted) {
            ids.add(V.reportId(item));
        }
        String action = V.choice(input.get("aksi"), "Aksi verifikasi", List.of("setujui", "tolak"));
        boolean setujui = "setujui".equals(action);
        String status = setujui ? "Belum Ditangani" : "Ditolak";
        String alasan = setujui ? null : V.value(input.get("alasan"), "Alasan penolakan", 10, 1000);
        transaction(() -> {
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
    }

    @PostMapping("/laporan/{id}/tindakan")
    public Map<String, Object> tindakan(@PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin", "Petugas", "Relawan");
        String reportId = V.reportId(id);
        Map<String, Object> input = body == null ? Map.of() : body;
        String action = V.choice(input.get("aksi"), "Tindakan",
                List.of("status", "catatan", "korban", "tutup", "koreksi"));
        transaction(() -> {
            Map<String, Object> report = lockedReport(reportId);
            V.scope(user, text(report.get("id_kelurahan")));
            String awal = text(report.get("status"));
            if ("koreksi".equals(action)) {
                if (!"Admin".equals(user.get("peran"))) {
                    V.fail(403, "Koreksi hanya untuk Admin.");
                }
                if (!"Case Closed".equals(awal)) {
                    V.fail(409, "Koreksi hanya untuk laporan Case Closed.");
                }
                String alasan = V.value(input.get("alasan"), "Alasan koreksi", 15, 1000);
                String ringkasan = V.value(input.get("ringkasan"), "Ringkasan", 30, 4000);
                long[] counts = counts(input);
                List<String> changes = victimChanges(report, counts);
                if (!ringkasan.equals(text(report.get("ringkasan_penutupan")))) {
                    changes.add("Ringkasan penutupan diperbarui");
                }
                if (changes.isEmpty()) {
                    V.fail(400, "Tidak ada data yang berubah.");
                }
                updateCounts(reportId, counts, ringkasan);
                audit(user, "Koreksi Laporan", String.join(". ", changes) + ". Alasan: " + alasan,
                        reportId, null, null, null);
                return null;
            }
            if ("Admin".equals(user.get("peran"))) {
                V.fail(403, "Tindakan penanganan untuk Petugas atau Relawan.");
            }
            if (!V.PENANGANAN.contains(awal)) {
                V.fail(409, "Laporan belum resmi atau sudah terkunci.");
            }
            if ("status".equals(action)) {
                String status = V.choice(input.get("status"), "Status penanganan", V.PENANGANAN);
                if (status.equals(awal)) {
                    V.fail(400, "Status masih sama.");
                }
                db.jdbc().update("UPDATE laporan_bencana SET status=? WHERE id_laporan=?", status, reportId);
                audit(user, "Ubah Status", awal + " menjadi " + status, reportId, null, awal, status);
            } else if ("catatan".equals(action)) {
                audit(user, "Catatan Lapangan",
                        V.value(input.get("catatan"), "Catatan lapangan", 1, 2000),
                        reportId, null, null, null);
            } else if ("korban".equals(action)) {
                long[] counts = counts(input);
                List<String> changes = victimChanges(report, counts);
                if (changes.isEmpty()) {
                    V.fail(400, "Jumlah korban masih sama.");
                }
                updateCounts(reportId, counts, null);
                audit(user, "Ubah Jumlah Korban", String.join(". ", changes),
                        reportId, null, null, null);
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
        });
        return Map.of("pesan", "Perubahan tersimpan.");
    }

    @GetMapping("/laporan/{id}/log")
    public List<Map<String, Object>> log(@PathVariable String id, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin", "Petugas", "Relawan");
        String reportId = V.reportId(id);
        Map<String, Object> report = db.one(
                "SELECT id_kelurahan,status FROM laporan_bencana WHERE id_laporan=?", reportId);
        if (report == null) {
            V.fail(404, "Laporan tidak ditemukan.");
        }
        if (!canWork(user, report) && !"Admin".equals(user.get("peran"))) {
            V.fail(403, "Akses log laporan ditolak.");
        }
        return db.rows("SELECT id_log,aksi,detail,aktor,peran_aktor,waktu_log FROM log_penanganan"
                + " WHERE id_laporan=? AND aksi<>'Tambah Pembaruan'"
                + " ORDER BY waktu_log DESC,id_log DESC", reportId);
    }

    @GetMapping("/pengumuman")
    public List<Map<String, Object>> pengumuman(@RequestParam Map<String, String> query) {
        List<String> conditions = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        String label = query.get("label");
        if (truthy(label)) {
            conditions.add("p.label=?");
            parameters.add(V.choice(label, "Label", V.LABEL));
        }
        Map<String, String> columns = new LinkedHashMap<>();
        columns.put("provinsi", "pv.id_provinsi");
        columns.put("kota", "ko.id_kota");
        columns.put("kecamatan", "kc.id_kecamatan");
        columns.put("kelurahan", "p.id_kelurahan");
        columns.put("kategori", "p.id_bencana");
        for (Map.Entry<String, String> filter : columns.entrySet()) {
            String raw = query.get(filter.getKey());
            if (truthy(raw)) {
                conditions.add(filter.getValue() + "=?");
                parameters.add(V.value(raw, "Filter", 1, 13));
            }
        }
        String sql = "SELECT p.id_pengumuman,p.id_laporan,p.label,p.judul,p.deskripsi,p.waktu_diumumkan,"
                + "b.nama_bencana," + GEO_NAMES + " FROM pengumuman p" + GEOGRAPHIC
                + " JOIN bencana b USING (id_bencana)"
                + (conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions))
                + " ORDER BY p.waktu_diumumkan DESC,p.id_pengumuman DESC LIMIT 100";
        return db.rows(sql, parameters.toArray());
    }

    @PostMapping("/pengumuman")
    public ResponseEntity<Map<String, Object>> terbitkan(@RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Petugas");
        Map<String, Object> input = body == null ? Map.of() : body;
        Object rawId = input.get("id_laporan");
        String id = truthy(rawId) ? V.reportId(rawId) : null;
        long kategori = V.number(input.get("id_bencana"), "Jenis bencana", 1, V.BATAS_ANGKA);
        String label = V.choice(input.get("label"), "Label", V.LABEL);
        String judul = V.value(input.get("judul"), "Judul", 8, 180);
        String isi = V.value(input.get("deskripsi"), "Isi pengumuman", 20, 10000);
        transaction(() -> {
            if (id != null) {
                Map<String, Object> report = lockedReport(id);
                V.scope(user, text(report.get("id_kelurahan")));
                if (!V.PENANGANAN.contains(text(report.get("status")))
                        || asNumber(report.get("id_bencana")) != (double) kategori) {
                    V.fail(400, "Pilih laporan resmi aktif dengan kategori yang sesuai.");
                }
            }
            db.jdbc().update("INSERT INTO pengumuman"
                            + " (id_kelurahan,id_laporan,id_bencana,id_petugas,label,judul,deskripsi)"
                            + " VALUES (?,?,?,?,?,?,?)",
                    user.get("id_kelurahan"), id, kategori, user.get("id"), label, judul, isi);
            Object kelurahan = user.get("id_kelurahan");
            audit(user, "Terbitkan Pengumuman", judul, id,
                    id == null && kelurahan != null ? text(kelurahan) : null, null, null);
            return null;
        });
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("pesan", "Pengumuman diterbitkan."));
    }

    private Visibility visibility(String mode, Map<String, Object> user, HttpServletRequest request) {
        if ("saya".equals(mode)) {
            if (user != null) {
                V.fail(403, "Laporan Saya hanya untuk warga. Keluar dari akun untuk memantau laporan/browser ini.");
            }
            List<Object> parameters = new ArrayList<>();
            parameters.add(V.browserHash(request, null));
            return new Visibility("l.token_pelapor_hash=?", parameters);
        }
        if ("admin".equals(mode)) {
            if (user == null) {
                V.fail(401, "Akses khusus Admin.");
            } else if (!"Admin".equals(user.get("peran"))) {
                V.fail(403, "Akses khusus Admin.");
            }
            return new Visibility("TRUE", List.of());
        }
        if ("wilayah".equals(mode)) {
            if (user == null) {
                V.fail(401, "Akses khusus Petugas dan Relawan.");
            } else if (!List.of("Petugas", "Relawan").contains(user.get("peran"))) {
                V.fail(403, "Akses khusus Petugas dan Relawan.");
            }
            String peran = text(user.get("peran"));
            String where = "l.id_kelurahan LIKE ?"
                    + ("Relawan".equals(peran) ? " AND " + KNOWN : "");
            return new Visibility(where, List.of(V.wilayahId(text(user.get("id_kelurahan"))) + "%"));
        }
        return new Visibility(KNOWN, List.of());
    }

    private Access checkAccess(HttpServletRequest request, Map<String, Object> report,
            Map<String, Object> user, boolean inside) {
        boolean self = V.owner(request, report.get("token_pelapor_hash"));
        boolean staff = canWork(user, report) || (user != null && "Admin".equals(user.get("peran")));
        String status = text(report.get("status"));
        if ((inside && !staff) || (!staff && !self && ("Tertunda".equals(status) || "Ditolak".equals(status)))) {
            V.fail(404, "Laporan tidak ditemukan atau belum dipublikasikan.");
        }
        return new Access(self, staff);
    }

    private static boolean canWork(Map<String, Object> user, Map<String, Object> report) {
        if (user == null) {
            return false;
        }
        String peran = text(user.get("peran"));
        String status = text(report.get("status"));
        boolean roleAllowed = "Petugas".equals(peran)
                || ("Relawan".equals(peran) && !"Tertunda".equals(status) && !"Ditolak".equals(status));
        return roleAllowed && V.wilayahId(text(user.get("id_kelurahan")))
                .equals(V.wilayahId(text(report.get("id_kelurahan"))));
    }

    private Map<String, Object> lockedReport(String id) {
        Map<String, Object> report = db.one("SELECT * FROM laporan_bencana WHERE id_laporan=? FOR UPDATE", id);
        if (report == null) {
            V.fail(404, "Laporan tidak ditemukan.");
        }
        return report;
    }

    private void audit(Map<String, Object> user, String aksi, String detail, Object laporan,
            String kelurahan, String awal, String akhir) {
        String actor = user == null || !truthy(user.get("username")) ? "Warga" : text(user.get("username"));
        String peran = user == null || !truthy(user.get("peran")) ? "Warga" : text(user.get("peran"));
        db.jdbc().update("INSERT INTO log_penanganan "
                        + "(id_laporan,id_kelurahan,aktor,peran_aktor,aksi,detail,status_awal,status_akhir)"
                        + " VALUES (?,?,?,?,?,?,?,?)",
                laporan, kelurahan, actor, peran, aksi, detail, awal, akhir);
    }

    private static long[] counts(Map<String, Object> input) {
        long[] result = new long[V.KOLOM_KORBAN.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = V.number(input.get(V.KOLOM_KORBAN.get(i)), VICTIM_NAMES.get(i));
        }
        return result;
    }

    private static List<String> victimChanges(Map<String, Object> report, long[] counts) {
        List<String> changes = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            String column = V.KOLOM_KORBAN.get(i);
            if (asNumber(report.get(column)) != (double) counts[i]) {
                changes.add(VICTIM_NAMES.get(i) + " " + text(report.get(column)) + " menjadi " + counts[i]);
            }
        }
        return changes;
    }

    private void updateCounts(String reportId, long[] counts, String ringkasan) {
        StringBuilder sql = new StringBuilder("UPDATE laporan_bencana SET ");
        List<Object> parameters = new ArrayList<>();
        for (int i = 0; i < V.KOLOM_KORBAN.size(); i++) {
            if (i > 0) {
                sql.append(',');
            }
            sql.append(V.KOLOM_KORBAN.get(i)).append("=?");
            parameters.add(counts[i]);
        }
        if (ringkasan != null) {
            sql.append(",ringkasan_penutupan=?");
            parameters.add(ringkasan);
        }
        sql.append(" WHERE id_laporan=?");
        parameters.add(reportId);
        db.jdbc().update(sql.toString(), parameters.toArray());
    }

    private <T> T transaction(Work<T> work) {
        return db.tx(() -> {
            try {
                return work.run();
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        });
    }

    private static boolean activeDuplicate(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.contains("uq_laporan_aktif")) {
                if (!(current instanceof SQLException)) {
                    return true;
                }
                SQLException sqlError = (SQLException) current;
                if (sqlError.getErrorCode() == 1062) {
                    return true;
                }
            }
            Throwable cause = current.getCause();
            current = cause == current ? null : cause;
        }
        return false;
    }

    private static String usableName(Object url) {
        if (url == null) {
            return null;
        }
        Matcher matcher = USABLE_PHOTO.matcher(String.valueOf(url));
        return matcher.matches() ? matcher.group(1) : null;
    }

    private static MediaType photoType(String fileName) {
        if (fileName.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (fileName.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }

    private static String mode(String raw, List<String> allowed) {
        return V.choice(raw == null || raw.isEmpty() ? "publik" : raw, "Lingkup", allowed);
    }

    private static boolean truthy(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) {
            return false;
        }
        if (value instanceof String text) {
            return !text.isEmpty();
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0;
        }
        return true;
    }

    private static Map<String, Object> input(Map<String, String> form, Map<String, Object> json) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (form != null) {
            result.putAll(form);
        }
        if (json != null) {
            result.putAll(json);
        }
        return result;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String nullable(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static String firstPresent(String value, String fallback) {
        return value == null || value.isEmpty() ? nullable(fallback) : value;
    }

    private static double asNumber(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return 0;
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException error) {
            return Double.NaN;
        }
    }

    private interface Work<T> {
        T run() throws IOException;
    }

    private record Region(String id, String name, String parent) {
    }

    private record Visibility(String where, List<Object> parameters) {
    }

    private record Access(boolean self, boolean staff) {
    }
}
