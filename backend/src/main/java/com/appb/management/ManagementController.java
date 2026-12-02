package com.appb.management;

import com.appb.AccountService;
import com.appb.Db;
import com.appb.V;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ManagementController {
    private static final String LOCATION =
            " JOIN kelurahan k USING (id_kelurahan) JOIN kecamatan c USING (id_kecamatan)"
                    + " JOIN kota ko USING (id_kota) JOIN provinsi p USING (id_provinsi)";
    private static final List<String> ACCOUNT_KINDS = List.of("petugas", "relawan");
    private static final List<String> CATEGORY_STATUS = List.of("Aktif", "Nonaktif");
    private static final Pattern TICKET = Pattern.compile("^APPB-0*([1-9]\\d{0,18})$", Pattern.CASE_INSENSITIVE);

    private final Db db;
    private final AccountService accounts;

    public ManagementController(Db db, AccountService accounts) {
        this.db = db;
        this.accounts = accounts;
    }

    @GetMapping("/admin/akun/{jenis}")
    public List<Map<String, Object>> accountList(@PathVariable String jenis, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        String table = accountTable(jenis);
        return db.rows("SELECT a.id_" + table + " AS id,a.nama,a.username,a.kontak,a.instansi,a.status,"
                + "a.id_kelurahan,k.nama_kelurahan,c.id_kecamatan,ko.id_kota,p.id_provinsi FROM " + table
                + " a" + LOCATION + " ORDER BY a.nama,a.id_" + table);
    }

    @PostMapping("/admin/akun/{jenis}")
    public ResponseEntity<Map<String, Object>> createAccount(@PathVariable String jenis,
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        String table = accountTable(jenis);
        Map<String, Object> data = ManagementSupport.accountData(body, true);
        db.tx(() -> {
            ManagementSupport.saveAccount(db.jdbc(), table, null, data);
            V.audit(db.jdbc(), user, "Tambah Akun", table + " " + data.get("username"),
                    null, null, null, null);
            return null;
        }, ":akun");
        return ResponseEntity.status(201).body(Map.of("pesan", "Akun dibuat."));
    }

    @PatchMapping("/admin/akun/{jenis}/{id}")
    public Map<String, Object> updateAccount(@PathVariable String jenis, @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        String table = accountTable(jenis);
        long accountId = V.number(id, "ID akun", 1, V.BATAS_ANGKA);
        Map<String, Object> data = ManagementSupport.accountData(body, false);
        db.tx(() -> {
            List<Map<String, Object>> old = db.rows("SELECT status FROM " + table + " WHERE id_" + table
                    + "=? FOR UPDATE", accountId);
            if (old.isEmpty()) {
                V.fail(404, "Akun tidak ditemukan.");
            }
            ManagementSupport.saveAccount(db.jdbc(), table, accountId, data);
            String previous = String.valueOf(old.get(0).get("status"));
            String action = previous.equals(data.get("status")) ? "Ubah Akun"
                    : "Aktif".equals(data.get("status")) ? "Aktifkan Akun" : "Nonaktifkan Akun";
            V.audit(db.jdbc(), user, action, table + " " + data.get("username"), null, null, null, null);
            return null;
        }, ":akun");
        return Map.of("pesan", "Akun diperbarui.");
    }

    @PostMapping("/admin/kategori")
    public ResponseEntity<Map<String, Object>> createCategory(
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        Object[] data = category(body);
        db.tx(() -> {
            db.jdbc().update("INSERT INTO bencana (nama_bencana,deskripsi,status) VALUES (?,?,?)", data);
            V.audit(db.jdbc(), user, "Tambah Kategori", String.valueOf(data[0]), null, null, null, null);
            return null;
        });
        return ResponseEntity.status(201).body(Map.of("pesan", "Kategori ditambahkan."));
    }

    @PatchMapping("/admin/kategori/{id}")
    public Map<String, Object> updateCategory(@PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        Object[] data = category(body);
        long categoryId = V.number(id, "ID kategori", 1, V.BATAS_ANGKA);
        db.tx(() -> {
            List<Map<String, Object>> old = db.rows(
                    "SELECT status FROM bencana WHERE id_bencana=? FOR UPDATE", categoryId);
            if (old.isEmpty()) {
                V.fail(404, "Kategori tidak ditemukan.");
            }
            db.jdbc().update("UPDATE bencana SET nama_bencana=?,deskripsi=?,status=? WHERE id_bencana=?",
                    data[0], data[1], data[2], categoryId);
            V.audit(db.jdbc(), user, "Ubah Kategori", data[0] + " menjadi " + data[2],
                    null, null, null, null);
            return null;
        });
        return Map.of("pesan", "Kategori diperbarui.");
    }

    @DeleteMapping("/admin/kategori/{id}")
    public Map<String, Object> deleteCategory(@PathVariable String id, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        long categoryId = V.number(id, "ID kategori", 1, V.BATAS_ANGKA);
        db.tx(() -> {
            List<Map<String, Object>> old = db.rows(
                    "SELECT nama_bencana FROM bencana WHERE id_bencana=? FOR UPDATE", categoryId);
            if (old.isEmpty()) {
                V.fail(404, "Kategori tidak ditemukan.");
            }
            db.jdbc().update("DELETE FROM bencana WHERE id_bencana=?", categoryId);
            V.audit(db.jdbc(), user, "Hapus Kategori", String.valueOf(old.get(0).get("nama_bencana")),
                    null, null, null, null);
            return null;
        });
        return Map.of("pesan", "Kategori dihapus.");
    }

    @GetMapping("/bantuan")
    public Map<String, Object> aid(@RequestParam(value = "kelurahan", required = false) String kelurahan,
            @RequestParam(value = "kelompok", required = false) String kelompok,
            HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Petugas", "Admin");
        List<String> filters = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        if (!"Admin".equals(user.get("peran"))) {
            filters.add("a.id_kelurahan=?");
            parameters.add(user.get("id_kelurahan"));
        }
        if (kelurahan != null && !kelurahan.isEmpty()) {
            filters.add("a.id_kelurahan=?");
            parameters.add(V.value(kelurahan, "Kelurahan", 1, 13));
        }
        String where = filters.isEmpty() ? "" : "WHERE " + String.join(" AND ", filters);
        List<Map<String, Object>> list = db.rows("SELECT a.id_bantuan,a.id_laporan,a.sumber,a.jenis_bantuan,"
                + "a.jumlah,a.waktu_catat,k.nama_kelurahan,COALESCE(ad.nama,pt.nama) AS pencatat"
                + " FROM bantuan a JOIN kelurahan k USING(id_kelurahan)"
                + " LEFT JOIN admin ad USING(id_admin) LEFT JOIN petugas pt USING(id_petugas)"
                + " " + where + " ORDER BY a.waktu_catat DESC,a.id_bantuan DESC LIMIT 100",
                parameters.toArray());
        String group = V.choice(kelompok == null || kelompok.isEmpty() ? "wilayah" : kelompok,
                "Rekap", List.of("wilayah", "laporan"));
        String expression = "wilayah".equals(group) ? "k.nama_kelurahan"
                : "COALESCE(CONCAT('APPB-',LPAD(a.id_laporan,GREATEST(5,LENGTH(a.id_laporan)),'0')),'Tanpa laporan')";
        String key = "wilayah".equals(group) ? "a.id_kelurahan" : "a.id_laporan";
        List<Map<String, Object>> recap = db.rows("SELECT " + key + " AS id, " + expression
                + " AS tujuan,COUNT(*) AS kiriman FROM bantuan a JOIN kelurahan k USING(id_kelurahan) "
                + where + " GROUP BY " + key + "," + expression + " ORDER BY tujuan", parameters.toArray());
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("list", list);
        answer.put("recap", recap);
        return answer;
    }

    @PostMapping("/bantuan")
    public ResponseEntity<Map<String, Object>> recordAid(
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Petugas", "Admin");
        Map<String, Object> input = body == null ? Map.of() : body;
        String kelurahan = "Petugas".equals(user.get("peran"))
                ? String.valueOf(user.get("id_kelurahan"))
                : V.value(input.get("id_kelurahan"), "Kelurahan tujuan", 1, 13);
        String report = null;
        if (truthy(input.get("id_laporan"))) {
            report = V.reportId(input.get("id_laporan"));
        }
        final String reportId = report;
        final String targetKelurahan = kelurahan;
        final String source = V.value(input.get("sumber"), "Sumber bantuan", 1, 150);
        final String kind = V.value(input.get("jenis_bantuan"), "Jenis bantuan", 1, 150);
        final long amount = V.number(whole(input.get("jumlah")), "Jumlah bantuan", 1, V.BATAS_ANGKA);
        db.tx(() -> {
            if (reportId != null) {
                List<Map<String, Object>> found = db.rows("SELECT id_kelurahan FROM laporan_bencana"
                        + " WHERE id_laporan=? AND status NOT IN ('Tertunda','Ditolak')", reportId);
                if (found.isEmpty() || !targetKelurahan.equals(String.valueOf(found.get(0).get("id_kelurahan")))) {
                    V.fail(400, "Pilih laporan resmi di kelurahan tujuan.");
                }
            }
            db.jdbc().update("INSERT INTO bantuan"
                            + " (id_kelurahan,id_laporan,id_admin,id_petugas,sumber,jenis_bantuan,jumlah)"
                            + " VALUES (?,?,?,?,?,?,?)",
                    targetKelurahan, reportId, "Admin".equals(user.get("peran")) ? user.get("id") : null,
                    "Petugas".equals(user.get("peran")) ? user.get("id") : null, source, kind, amount);
            V.audit(db.jdbc(), user, "Catat Bantuan",
                    kind + ", jumlah " + amount + ", dari " + source,
                    reportId == null ? null : Long.valueOf(reportId), reportId == null ? targetKelurahan : null,
                    null, null);
            return null;
        });
        return ResponseEntity.status(201).body(Map.of("pesan", "Bantuan dicatat."));
    }

    @GetMapping("/admin/historis")
    public List<Map<String, Object>> historyList(HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        return db.rows("SELECT h.*,k.nama_kelurahan,c.id_kecamatan,ko.id_kota,p.id_provinsi,b.nama_bencana"
                + " FROM data_historis h" + LOCATION + " JOIN bencana b USING(id_bencana)"
                + " ORDER BY tanggal_kejadian DESC,id_historis DESC LIMIT 200");
    }

    @PostMapping("/admin/historis")
    public ResponseEntity<Map<String, Object>> createHistory(
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        Object[] fields = ManagementSupport.historyData(body);
        db.tx(() -> {
            ManagementSupport.saveHistory(db.jdbc(), user, fields);
            V.audit(db.jdbc(), user, "Tambah Data Historis",
                    "Kejadian " + fields[7] + " dari " + fields[6],
                    null, String.valueOf(fields[0]), null, null);
            return null;
        });
        return ResponseEntity.status(201).body(Map.of("pesan", "Data historis ditambahkan."));
    }

    @PatchMapping("/admin/historis/{id}")
    public Map<String, Object> updateHistory(@PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        Object[] fields = ManagementSupport.historyData(body);
        String historyId = V.reportId(id);
        db.tx(() -> {
            List<Map<String, Object>> old = db.rows(
                    "SELECT id_historis FROM data_historis WHERE id_historis=? FOR UPDATE", historyId);
            if (old.isEmpty()) {
                V.fail(404, "Data historis tidak ditemukan.");
            }
            Object[] parameters = Arrays.copyOf(fields, fields.length + 1);
            parameters[fields.length] = historyId;
            db.jdbc().update("UPDATE data_historis SET id_kelurahan=?,id_bencana=?,jumlah_korban=?,"
                            + "jumlah_meninggal=?,jumlah_mengungsi=?,jumlah_rumah_rusak=?,sumber_data=?,"
                            + "tanggal_kejadian=? WHERE id_historis=?",
                    parameters);
            V.audit(db.jdbc(), user, "Ubah Data Historis",
                    "Kejadian " + fields[7] + " dari " + fields[6],
                    null, String.valueOf(fields[0]), null, null);
            return null;
        });
        return Map.of("pesan", "Data historis diperbarui.");
    }

    @GetMapping("/log")
    public Object log(@RequestParam(value = "id_laporan", required = false) String report,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "peran", required = false) String role,
            @RequestParam(value = "format", required = false) String format,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Petugas", "Relawan", "Admin");
        List<String> filters = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        filters.add("a.aksi<>'Tambah Pembaruan'");
        if (!"Admin".equals(user.get("peran"))) {
            String wilayah = V.wilayahId(String.valueOf(user.get("id_kelurahan"))) + "%";
            String clause = "(a.id_kelurahan LIKE ? OR (l.id_kelurahan LIKE ?"
                    + ("Relawan".equals(user.get("peran"))
                            ? " AND l.status NOT IN ('Tertunda','Ditolak')" : "") + "))";
            filters.add(clause);
            parameters.add(wilayah);
            parameters.add(wilayah);
        }
        if (report != null && !report.isEmpty()) {
            String id = V.reportId(V.value(report, "ID laporan", 1, 30).replaceFirst("(?i)^APPB-0*", ""));
            filters.add("a.id_laporan=?");
            parameters.add(id);
        }
        if (query != null && !query.isEmpty()) {
            String search = V.value(query, "Pencarian", 1, 150);
            Matcher ticket = TICKET.matcher(search);
            if (ticket.matches()) {
                filters.add("a.id_laporan=?");
                parameters.add(ticket.group(1));
            } else {
                filters.add("LOCATE(?,CONCAT_WS(' ',aktor,aksi,detail,a.id_laporan))>0");
                parameters.add(search);
            }
        }
        if (role != null && !role.isEmpty()) {
            filters.add("a.peran_aktor=?");
            parameters.add(V.choice(role, "Peran aktor", V.PERAN));
        }
        boolean csv = "csv".equals(format);
        List<Map<String, Object>> rows = db.rows("SELECT a.id_log,a.id_laporan,a.aktor,a.peran_aktor,"
                + "a.aksi,a.detail,a.waktu_log FROM log_penanganan a"
                + " LEFT JOIN laporan_bencana l USING(id_laporan)"
                + (filters.isEmpty() ? "" : " WHERE " + String.join(" AND ", filters))
                + " ORDER BY waktu_log DESC,id_log DESC" + (csv ? "" : " LIMIT 200"),
                parameters.toArray());
        if (csv) {
            List<List<Object>> output = new ArrayList<>();
            output.add(Arrays.asList("Waktu", "Aktor", "Peran", "Aksi", "ID Laporan", "Detail"));
            for (Map<String, Object> row : rows) {
                output.add(Arrays.asList(row.get("waktu_log"), row.get("aktor"), row.get("peran_aktor"),
                        row.get("aksi"), row.get("id_laporan"), row.get("detail")));
            }
            V.sendCsv(response, "log_appb.csv", output);
            return null;
        }
        return rows;
    }

    private String accountTable(String input) {
        return V.choice(input, "Jenis akun", ACCOUNT_KINDS);
    }

    private Object[] category(Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String description = V.value(input.get("deskripsi"), "Deskripsi kategori", 0, 4000);
        Object status = input.get("status");
        if (status == null || "".equals(status)) {
            status = "Aktif";
        }
        return new Object[] {
            V.value(input.get("nama_bencana"), "Nama kategori", 3, 100),
            description.isEmpty() ? null : description,
            V.choice(status, "Status kategori", CATEGORY_STATUS)
        };
    }

    private boolean truthy(Object input) {
        if (input == null) {
            return false;
        }
        if (input instanceof Boolean value) {
            return value;
        }
        if (input instanceof Number value) {
            return value.doubleValue() != 0;
        }
        if (input instanceof String value) {
            return !value.isEmpty();
        }
        return true;
    }

    private Object whole(Object input) {
        if (input instanceof Number number && !(input instanceof Byte) && !(input instanceof Short)
                && !(input instanceof Integer) && !(input instanceof Long)) {
            double value = number.doubleValue();
            if (Double.isFinite(value) && value == Math.rint(value) && value >= 0 && value <= Long.MAX_VALUE) {
                return Long.toString(number.longValue());
            }
        }
        return input;
    }
}
