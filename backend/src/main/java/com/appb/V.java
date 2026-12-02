package com.appb;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.multipart.MultipartFile;

public final class V {
    public static final long BATAS_ANGKA = 4294967295L;
    public static final List<String> PENANGANAN = List.of(
            "Belum Ditangani", "Sedang Ditangani", "Selesai Ditangani", "Tidak Memerlukan Tindak Lanjut");
    public static final List<String> STATUS_PUBLIK = List.of(
            "Belum Ditangani", "Sedang Ditangani", "Selesai Ditangani", "Tidak Memerlukan Tindak Lanjut", "Case Closed");
    public static final List<String> STATUS = List.of(
            "Tertunda", "Ditolak", "Belum Ditangani", "Sedang Ditangani", "Selesai Ditangani",
            "Tidak Memerlukan Tindak Lanjut", "Case Closed");
    public static final List<String> LABEL = List.of("Informasi", "Imbauan", "Peringatan", "Evakuasi");
    public static final List<String> KOLOM_KORBAN = List.of(
            "jumlah_luka", "jumlah_hilang", "jumlah_meninggal", "jumlah_mengungsi", "jumlah_selamat");
    public static final List<String> PERAN = List.of("Warga", "Petugas", "Relawan", "Admin", "Sistem");
    private static final Pattern DIGITS = Pattern.compile("^[0-9]+$");
    private static final Pattern REPORT_ID = Pattern.compile("^[1-9][0-9]{0,19}$");
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9._-]+$");
    private static final Pattern WARGA_COOKIE = Pattern.compile("(?:^|;\\s*)appb_warga=([a-f0-9]{64})(?:;|$)");
    private static final Pattern DANGEROUS = Pattern.compile("^\\s*[=+@-]");
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    private static final SecureRandom RANDOM = new SecureRandom();

    private V() {
    }

    public static void fail(int status, String message) {
        throw new ApiException(status, message);
    }

    public static String value(Object input, String label, int min, int max) {
        String result = input instanceof String text ? text.strip() : "";
        if (result.length() < min || result.length() > max) {
            fail(400, label + " harus berisi " + min + "–" + max + " karakter.");
        }
        return result;
    }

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

    public static long number(Object input, String label, long min, long max) {
        String message = label + " harus berupa bilangan bulat antara " + min + " dan " + max + ".";
        if (input instanceof Number number) {
            double decimal = number.doubleValue();
            if (!Double.isFinite(decimal) || decimal != Math.rint(decimal) || decimal < min || decimal > max) {
                fail(400, message);
            }
            return (long) decimal;
        }
        String text = input instanceof String value ? value.strip() : "";
        if (!DIGITS.matcher(text).matches()) {
            fail(400, message);
        }
        long parsed;
        try {
            parsed = Long.parseLong(text);
        } catch (NumberFormatException error) {
            fail(400, message);
            return 0;
        }
        if (parsed < min || parsed > max) {
            fail(400, message);
        }
        return parsed;
    }

    public static long number(Object input, String label) {
        return number(input, label, 0, BATAS_ANGKA);
    }

    public static String reportId(Object input) {
        if (!(input instanceof String text) || !REPORT_ID.matcher(text).matches()
                || new BigInteger(text).compareTo(MAX_ID) > 0) {
            fail(400, "Nomor laporan tidak valid.");
        }
        return (String) input;
    }

    public static String choice(Object input, String label, Collection<String> options) {
        if (!(input instanceof String text) || !options.contains(text)) {
            fail(400, label + " tidak valid.");
        }
        return (String) input;
    }

    public static void roles(Map<String, Object> user, String... allowed) {
        if (user == null) {
            fail(401, "Silakan masuk dahulu.");
        }
        if (!Arrays.asList(allowed).contains(user.get("peran"))) {
            fail(403, "Akun ini tidak memiliki akses.");
        }
    }

    public static String wilayahId(String idKelurahan) {
        String text = idKelurahan == null ? "" : idKelurahan;
        int dot = text.indexOf('.');
        return (dot < 0 ? text : text.substring(0, dot)) + ".";
    }

    public static void scope(Map<String, Object> user, String idKelurahan) {
        if (!"Admin".equals(user.get("peran"))) {
            String assigned = wilayahId(String.valueOf(user.get("id_kelurahan")));
            if (!assigned.equals(wilayahId(idKelurahan))) {
                fail(403, "Data di luar provinsi penugasan.");
            }
        }
    }

    public static void audit(JdbcTemplate db, Map<String, Object> user, String aksi, String detail,
            Long laporan, String kelurahan, String awal, String akhir) {
        String actor = user == null ? "Warga" : String.valueOf(user.get("username"));
        String peran = user == null ? "Warga" : String.valueOf(user.get("peran"));
        db.update("INSERT INTO log_penanganan "
                        + "(id_laporan,id_kelurahan,aktor,peran_aktor,aksi,detail,status_awal,status_akhir) "
                        + "VALUES (?,?,?,?,?,?,?,?)",
                laporan, kelurahan, actor, peran, aksi, detail, awal, akhir);
    }

    public static byte[] browserHash(HttpServletRequest request, HttpServletResponse response) {
        String token = null;
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if ("appb_warga".equals(cookie.getName()) && cookie.getValue() != null
                        && cookie.getValue().matches("[a-f0-9]{64}")) {
                    token = cookie.getValue();
                    break;
                }
            }
        }
        if (token == null && response != null) {
            byte[] raw = new byte[32];
            RANDOM.nextBytes(raw);
            token = HexFormat.of().formatHex(raw);
            ResponseCookie cookie = ResponseCookie.from("appb_warga", token)
                    .httpOnly(true).sameSite("Strict").maxAge(365L * 24 * 60 * 60).path("/").build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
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

    public static List<Photo> validPhotos(MultipartFile[] files) {
        List<Photo> photos = new ArrayList<>();
        if (files == null) {
            return photos;
        }
        if (files.length > 5) {
            fail(400, "Jumlah atau ukuran berkas melebihi batas.");
        }
        for (MultipartFile file : files) {
            if (file == null) {
                continue;
            }
            if (file.getSize() > 5L * 1024 * 1024) {
                fail(400, "Jumlah atau ukuran berkas melebihi batas.");
            }
            byte[] bytes;
            try {
                bytes = file.getBytes();
            } catch (IOException error) {
                fail(400, "Foto tidak dapat dibaca.");
                return photos;
            }
            String extension;
            if (bytes.length >= 3 && (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255) {
                extension = "jpg";
            } else if (bytes.length >= 8 && (bytes[0] & 255) == 137 && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71
                    && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10) {
                extension = "png";
            } else if (bytes.length >= 12 && "RIFF".equals(new String(bytes, 0, 4, StandardCharsets.US_ASCII))
                    && "WEBP".equals(new String(bytes, 8, 4, StandardCharsets.US_ASCII))) {
                extension = "webp";
            } else {
                fail(400, "Gunakan foto JPG, PNG, atau WebP.");
                return photos;
            }
            photos.add(new Photo(bytes, UUID.randomUUID() + "." + extension));
        }
        return photos;
    }

    public static void savePhotos(JdbcTemplate db, List<Photo> photos, Long laporan, Long pembaruan,
            Path uploadDir, List<Path> written) throws IOException {
        if (photos.isEmpty()) {
            return;
        }
        Files.createDirectories(uploadDir);
        for (Photo photo : photos) {
            Path path = uploadDir.resolve(photo.name());
            Files.write(path, photo.bytes(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            written.add(path);
            db.update("INSERT INTO foto (id_laporan,id_pembaruan,url_foto) VALUES (?,?,?)",
                    laporan, pembaruan, "uploads/" + photo.name());
        }
    }

    public static void removePhotos(List<Path> paths) {
        for (Path path : paths) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
            }
        }
    }

    public static void sendCsv(HttpServletResponse response, String filename, List<List<Object>> rows) throws IOException {
        StringBuilder output = new StringBuilder();
        for (List<Object> row : rows) {
            if (output.length() > 0) {
                output.append("\r\n");
            }
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    output.append(',');
                }
                String text = row.get(i) == null ? "" : String.valueOf(row.get(i));
                if (DANGEROUS.matcher(text).find() || text.startsWith("\t") || text.startsWith("\r")) {
                    text = "'" + text;
                }
                output.append('"').append(text.replace("\"", "\"\"")).append('"');
            }
        }
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/csv; charset=utf-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
        response.getWriter().write("\uFEFF" + output);
    }

    public static Map<String, Object> userMap(AccountPrincipal principal, String namaKelurahan) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", principal.getId());
        user.put("nama", principal.getNama());
        user.put("username", principal.getUsername());
        user.put("peran", principal.getPeran());
        user.put("id_kelurahan", principal.getIdKelurahan());
        user.put("nama_kelurahan", namaKelurahan);
        user.put("status", principal.getStatus());
        return user;
    }

    public static String kelurahanName(JdbcTemplate db, String idKelurahan) {
        if (idKelurahan == null) {
            return null;
        }
        return db.query("SELECT nama_kelurahan FROM kelurahan WHERE id_kelurahan=?",
                rs -> rs.next() ? rs.getString(1) : null, idKelurahan);
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Jakarta"));
    }

    public record Photo(byte[] bytes, String name) {
    }
}
