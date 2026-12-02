package com.appb.management;

import com.appb.V;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

public final class ManagementSupport {
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9._-]+");
    private static final List<String> ACCOUNT_KEYS =
            List.of("nama", "username", "kontak", "instansi", "id_kelurahan", "status", "password");
    private static final List<String> ACCOUNT_STATUS = List.of("Aktif", "Nonaktif");

    private ManagementSupport() {
    }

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
                    || !sameId(account.get("id"), id)) {
                V.fail(409, "Username sudah dipakai.");
            }
        }
        List<Map<String, Object>> kelurahan = jdbc.queryForList(
                "SELECT id_kelurahan FROM kelurahan WHERE id_kelurahan=?", data.get("id_kelurahan"));
        if (kelurahan.isEmpty()) {
            V.fail(400, "Kelurahan penugasan tidak ditemukan.");
        }
    }

    public static void saveAccount(JdbcTemplate jdbc, String table, Long id, Map<String, Object> data) {
        validateAccount(jdbc, table, id, data);
        if (id == null) {
            jdbc.update("INSERT INTO " + table
                            + " (nama,username,kontak,instansi,id_kelurahan,status,password) VALUES (?,?,?,?,?,?,?)",
                    data.get("nama"), data.get("username"), data.get("kontak"), data.get("instansi"),
                    data.get("id_kelurahan"), data.get("status"), data.get("password"));
            return;
        }
        Object password = data.get("password");
        jdbc.update("UPDATE " + table + " SET nama=?,username=?,kontak=?,instansi=?,id_kelurahan=?,status=?,"
                        + "password=COALESCE(?,password) WHERE id_" + table + "=?",
                data.get("nama"), data.get("username"), data.get("kontak"), data.get("instansi"),
                data.get("id_kelurahan"), data.get("status"), "".equals(password) ? null : password, id);
    }

    public static Object[] historyData(Map<String, Object> body) {
        Map<String, Object> input = body == null ? Map.of() : body;
        String date = V.value(input.get("tanggal_kejadian"), "Tanggal kejadian", 10, 10);
        if (!DATE.matcher(date).matches() || date.compareTo("1000") < 0) {
            V.fail(400, "Tanggal kejadian tidak valid.");
        }
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(date);
        } catch (DateTimeParseException error) {
            V.fail(400, "Tanggal kejadian tidak valid.");
            return new Object[0];
        }
        if (parsed.isAfter(V.today())) {
            V.fail(400, "Tanggal tidak boleh di masa depan.");
        }
        return new Object[] {
            V.value(input.get("id_kelurahan"), "Kelurahan", 1, 13),
            V.number(whole(input.get("id_bencana")), "Kategori", 1, V.BATAS_ANGKA),
            count(input.get("jumlah_korban"), "Jumlah korban"),
            count(input.get("jumlah_meninggal"), "Meninggal"),
            count(input.get("jumlah_mengungsi"), "Mengungsi"),
            count(input.get("jumlah_rumah_rusak"), "Rumah rusak"),
            V.value(input.get("sumber_data"), "Sumber data", 1, 180),
            date
        };
    }

    public static void saveHistory(JdbcTemplate jdbc, Object user, Object[] fields) {
        Object id = user instanceof Map<?, ?> map ? map.get("id") : null;
        jdbc.update("INSERT INTO data_historis"
                        + " (id_kelurahan,id_bencana,jumlah_korban,jumlah_meninggal,jumlah_mengungsi,jumlah_rumah_rusak,"
                        + "sumber_data,tanggal_kejadian,id_admin) VALUES (?,?,?,?,?,?,?,?,?)",
                fields[0], fields[1], fields[2], fields[3], fields[4], fields[5], fields[6], fields[7], id);
    }

    private static long count(Object input, String label) {
        Object value = input;
        if (value == null || "".equals(value) || Boolean.FALSE.equals(value)) {
            value = "0";
        }
        return V.number(whole(value), label);
    }

    private static Object whole(Object input) {
        if (input instanceof Number number && !(input instanceof Byte) && !(input instanceof Short)
                && !(input instanceof Integer) && !(input instanceof Long)) {
            double value = number.doubleValue();
            if (Double.isFinite(value) && value == Math.rint(value) && value >= 0 && value <= Long.MAX_VALUE) {
                return Long.toString(number.longValue());
            }
        }
        return input;
    }

    private static boolean sameId(Object stored, Long id) {
        if (stored instanceof Number number) {
            return number.longValue() == id;
        }
        return String.valueOf(stored).equals(String.valueOf(id));
    }
}
