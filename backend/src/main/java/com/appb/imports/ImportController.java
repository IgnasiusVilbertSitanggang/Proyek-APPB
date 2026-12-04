package com.appb.imports;

import com.appb.AccountService;
import com.appb.ApiException;
import com.appb.Db;
import com.appb.V;
import com.appb.management.ManagementSupport;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/admin/impor")
public class ImportController {
    private static final int MAX_ROWS = 1000;
    private static final List<String> LEVELS = List.of("provinsi", "kota", "kecamatan", "kelurahan");
    private static final List<String> ACCOUNT_KEYS =
            List.of("nama", "username", "kontak", "instansi", "id_kelurahan", "status", "password");
    private static final Map<String, String> KIND_NAMES = Map.of(
            "wilayah", "Wilayah", "petugas", "Petugas", "relawan", "Relawan", "historis", "Historis");

    private final Db db;
    private final AccountService accounts;

    public ImportController(Db db, AccountService accounts) {
        this.db = db;
        this.accounts = accounts;
    }

    @GetMapping
    public List<Map<String, Object>> history(HttpServletRequest request) {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        return db.rows("SELECT r.*,a.nama AS nama_admin FROM riwayat_impor r JOIN admin a USING(id_admin)"
                + " ORDER BY r.waktu_impor DESC,r.id_impor DESC LIMIT 100");
    }

    @GetMapping("/{jenis}/template")
    public void template(@PathVariable String jenis, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        Map<String, Object> user = accounts.current(request);
        V.roles(user, "Admin");
        String kind = kind(jenis);
        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ImportExamples.COLUMNS.get(kind)));
        for (List<String> example : ImportExamples.EXAMPLES.get(kind)) {
            rows.add(new ArrayList<Object>(example));
        }
        V.sendCsv(response, "template_" + kind + ".csv", rows);
    }

    @PostMapping("/{jenis}")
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
        String lock = "petugas".equals(kind) || "relawan".equals(kind) ? ":akun" : ":impor:" + kind;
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
        }, lock);
    }

    private String kind(String input) {
        return V.choice(input, "Jenis impor", ImportExamples.COLUMNS.keySet());
    }

    private List<List<Object>> readSheet(MultipartFile file) throws IOException {
        if (file == null) {
            V.fail(400, "Pilih berkas CSV atau XLSX.");
        }
        String name = file.getOriginalFilename();
        List<List<Object>> lines = new ArrayList<>();
        try {
            if (name != null && name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
                String text = new String(file.getBytes(), StandardCharsets.UTF_8);
                if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                    text = text.substring(1);
                }
                CSVFormat format = CSVFormat.RFC4180.builder()
                        .setTrailingData(false)
                        .setLenientEof(false)
                        .setIgnoreEmptyLines(false)
                        .get();
                lines = new ArrayList<>();
                try (CSVParser parser = CSVParser.parse(new StringReader(text), format)) {
                    for (CSVRecord record : parser) {
                        if (lines.size() >= MAX_ROWS + 2) {
                            break;
                        }
                        List<Object> values = new ArrayList<>();
                        for (String value : record) {
                            values.add(value);
                        }
                        lines.add(values);
                    }
                }
            } else if (name != null && name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(file.getBytes()))) {
                    Sheet sheet = workbook.getSheetAt(0);
                    if (sheet == null) {
                        V.fail(400, "Berkas XLSX tidak memiliki lembar data.");
                    }
                    if (sheet.getLastRowNum() + 1 > MAX_ROWS + 1) {
                        V.fail(400, "Maksimal 1.000 baris per impor.");
                    }
                    lines = new ArrayList<>();
                    for (int index = 0; index <= sheet.getLastRowNum(); index++) {
                        Row row = sheet.getRow(index);
                        List<Object> values = new ArrayList<>();
                        if (row != null) {
                            for (int column = 0; column < row.getLastCellNum(); column++) {
                                values.add(cell(row.getCell(column)));
                            }
                        }
                        lines.add(values);
                    }
                }
            } else {
                V.fail(400, "Gunakan berkas CSV atau XLSX.");
            }
        } catch (ApiException error) {
            throw error;
        } catch (Exception error) {
            Throwable root = error;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            String detail = root.getMessage() == null ? error.getMessage() : root.getMessage();
            if (detail == null) {
                detail = "";
            }
            if (detail.length() > 140) {
                detail = detail.substring(0, 140);
            }
            V.fail(400, "Isi berkas tidak bisa dibaca (" + detail
                    + "). Periksa tanda kutip/kolom dan gunakan template.");
        }
        if (lines.size() > MAX_ROWS + 1) {
            V.fail(400, "Maksimal 1.000 baris per impor.");
        }
        return lines;
    }

    private Object cell(Cell cell) {
        if (cell == null) {
            return null;
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> numericCell(cell);
            case BOOLEAN -> cell.getBooleanCellValue();
            case FORMULA -> switch (cell.getCachedFormulaResultType()) {
                case STRING -> cell.getStringCellValue();
                case NUMERIC -> numericCell(cell);
                case BOOLEAN -> cell.getBooleanCellValue();
                default -> "";
            };
            default -> "";
        };
    }

    private Object numericCell(Cell cell) {
        double value = cell.getNumericCellValue();
        if (DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue().toInstant().atZone(ZoneOffset.UTC).toLocalDate();
        }
        return BigDecimal.valueOf(value).stripTrailingZeros();
    }

    private List<SheetRow> readRows(List<List<Object>> lines, List<String> columns) {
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
        List<String> filled = new ArrayList<>();
        for (String name : header) {
            if (!name.isEmpty()) {
                filled.add(name);
            }
        }
        if (new HashSet<>(filled).size() != filled.size()) {
            V.fail(400, "Nama kolom dalam berkas berulang.");
        }
        List<SheetRow> rows = new ArrayList<>();
        for (int index = 1; index < lines.size(); index++) {
            List<Object> line = lines.get(index);
            boolean present = false;
            for (Object cell : line) {
                if (!text(cell, false).isEmpty()) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                continue;
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            for (String column : columns) {
                int position = header.indexOf(column);
                Object cell = position >= 0 && position < line.size() ? line.get(position) : null;
                String value = text(cell, "password".equals(column));
                if ("status".equals(column)) {
                    if ("Aktif".equalsIgnoreCase(value)) {
                        value = "Aktif";
                    } else if ("Nonaktif".equalsIgnoreCase(value)) {
                        value = "Nonaktif";
                    }
                }
                fields.put(column, value);
            }
            rows.add(new SheetRow(index + 1, fields));
        }
        if (rows.isEmpty()) {
            V.fail(400, "Berkas belum memiliki isi data.");
        }
        return rows;
    }

    private String text(Object cell, boolean preserveSpaces) {
        if (cell instanceof LocalDate date) {
            return date.toString();
        }
        if (cell instanceof java.util.Date date) {
            return date.toInstant().atZone(ZoneOffset.UTC).toLocalDate().toString();
        }
        if (cell instanceof Number number) {
            if (number instanceof BigDecimal decimal) {
                return decimal.stripTrailingZeros().toPlainString();
            }
            if (number instanceof Double || number instanceof Float) {
                return BigDecimal.valueOf(number.doubleValue()).stripTrailingZeros().toPlainString();
            }
            return String.valueOf(number);
        }
        if (cell instanceof String value) {
            return preserveSpaces ? value : value.trim();
        }
        return "";
    }

    private Map<String, Object> handleRows(JdbcTemplate jdbc, String kind, List<SheetRow> rows,
            Map<String, Object> user, boolean save) {
        Map<String, Object> seen = new HashMap<>();
        List<Map<String, Object>> results = new ArrayList<>();
        for (SheetRow row : rows) {
            if (save) {
                jdbc.execute("SAVEPOINT baris_impor");
            }
            try {
                Map<String, Object> input = row.fields();
                String note = "Data valid.";
                if ("wilayah".equals(kind)) {
                    List<RegionAddition> additions = regionRow(jdbc, input, seen);
                    if (save) {
                        for (RegionAddition addition : additions) {
                            saveRegion(jdbc, addition);
                        }
                    }
                } else if ("historis".equals(kind)) {
                    Object[] fields = ManagementSupport.historyData(input);
                    historyReferences(jdbc, fields);
                    if (save) {
                        ManagementSupport.saveHistory(jdbc, user, fields);
                    }
                } else {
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
            }
            if (save) {
                jdbc.execute("RELEASE SAVEPOINT baris_impor");
            }
        }
        int success = 0;
        for (Map<String, Object> entry : results) {
            if (Boolean.TRUE.equals(entry.get("berhasil"))) {
                success++;
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("hasil", results);
        summary.put("berhasil", success);
        summary.put("gagal", results.size() - success);
        return summary;
    }

    private Map<String, Object> result(int number, boolean success, String note) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("baris", number);
        entry.put("berhasil", success);
        entry.put("catatan", note);
        return entry;
    }

    private boolean known(RuntimeException error) {
        if (error instanceof ApiException || error instanceof DuplicateKeyException) {
            return true;
        }
        if (error instanceof DataAccessException) {
            Throwable root = error;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            if (root instanceof SQLException database) {
                int code = database.getErrorCode();
                return code == 1062 || code == 1452 || code == 3819;
            }
        }
        return false;
    }

    private List<RegionAddition> regionRow(JdbcTemplate jdbc, Map<String, Object> body,
            Map<String, Object> seen) {
        List<RegionAddition> additions = new ArrayList<>();
        String parent = null;
        String path = "";
        for (int levelIndex = 0; levelIndex < LEVELS.size(); levelIndex++) {
            String level = LEVELS.get(levelIndex);
            String name = V.value(body.get("nama_" + level), "Nama " + level, 1, 100);
            String idColumn = "id_" + level;
            String nameColumn = "nama_" + level;
            String parentColumn = levelIndex > 0 ? "id_" + LEVELS.get(levelIndex - 1) : null;
            String key = path.isEmpty() ? name.toLowerCase(Locale.ROOT)
                    : path + "|" + name.toLowerCase(Locale.ROOT);
            Map<String, Object> row = null;
            Object cached = seen.get(key);
            if (cached instanceof Map<?, ?> map) {
                row = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    row.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
            if (row == null) {
                List<Map<String, Object>> found;
                if (parent != null) {
                    found = jdbc.queryForList("SELECT " + idColumn + " AS id FROM " + level
                                    + " WHERE " + parentColumn + "=? AND TRIM(" + nameColumn
                                    + ")=? ORDER BY " + idColumn + " LIMIT 1",
                            parent, name);
                } else {
                    found = jdbc.queryForList("SELECT " + idColumn + " AS id FROM " + level
                                    + " WHERE TRIM(" + nameColumn + ")=? ORDER BY " + idColumn
                                    + " LIMIT 1",
                            name);
                }
                if (!found.isEmpty()) {
                    row = found.get(0);
                }
            }
            if (row == null) {
                String id = nextRegionId(jdbc, level, levelIndex, parent);
                Map<String, Object> generated = new LinkedHashMap<>();
                generated.put("id", id);
                generated.put("nama", name);
                row = generated;
                additions.add(new RegionAddition(id, name, level, idColumn, nameColumn, parentColumn, parent));
            }
            seen.put(key, row);
            parent = String.valueOf(row.get("id"));
            path = key;
        }
        return additions;
    }

    private String nextRegionId(JdbcTemplate jdbc, String level, int levelIndex, String parent) {
        if (levelIndex == 0) {
            Long next = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(id_provinsi AS UNSIGNED)),0)+1 AS next"
                    + " FROM provinsi FOR UPDATE", Long.class);
            return pad(next == null ? 1L : next, 2);
        }
        String idColumn = "id_" + level;
        String parentColumn = "id_" + LEVELS.get(levelIndex - 1);
        Long next = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(" + idColumn + ",'"
                        + "." + "',-1) AS UNSIGNED)),0)+1 AS next FROM " + level + " WHERE "
                        + parentColumn + "=? FOR UPDATE",
                Long.class, parent);
        return parent + "." + pad(next == null ? 1L : next, levelIndex == 3 ? 4 : 2);
    }

    private String pad(long value, int width) {
        String result = Long.toString(value);
        while (result.length() < width) {
            result = "0" + result;
        }
        return result;
    }

    private void saveRegion(JdbcTemplate jdbc, RegionAddition addition) {
        List<String> columns = new ArrayList<>();
        columns.add(addition.idColumn());
        columns.add(addition.nameColumn());
        if (addition.parentColumn() != null) {
            columns.add(addition.parentColumn());
        }
        List<Object> values = new ArrayList<>();
        values.add(addition.id());
        values.add(addition.nama());
        if (addition.parentColumn() != null) {
            values.add(addition.parent());
        }
        jdbc.update("INSERT INTO " + addition.table() + " (" + String.join(",", columns) + ") VALUES ("
                + String.join(",", Collections.nCopies(columns.size(), "?")) + ")", values.toArray());
    }

    private void historyReferences(JdbcTemplate jdbc, Object[] fields) {
        List<Map<String, Object>> found = jdbc.queryForList("SELECT 1 FROM kelurahan k JOIN bencana b"
                + " ON b.id_bencana=? WHERE k.id_kelurahan=?", fields[1], fields[0]);
        if (found.isEmpty()) {
            V.fail(400, "Kode kelurahan atau kategori bencana tidak ditemukan.");
        }
    }

    private Map<String, Object> existingAccount(JdbcTemplate jdbc, String table, Map<String, Object> data) {
        List<Map<String, Object>> found = jdbc.queryForList("SELECT nama,username,kontak,instansi,"
                + "id_kelurahan,status,password FROM " + table + " WHERE username=?", data.get("username"));
        if (found.isEmpty()) {
            return null;
        }
        Map<String, Object> row = found.get(0);
        for (String key : ACCOUNT_KEYS) {
            if (!normal(row.get(key)).equals(normal(data.get(key)))) {
                return null;
            }
        }
        return row;
    }

    private String normal(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private record SheetRow(int number, Map<String, Object> fields) {
    }

    private record RegionAddition(String id, String nama, String table, String idColumn,
                                  String nameColumn, String parentColumn, String parent) {
    }
}
