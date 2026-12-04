package com.appb;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.multipart.MultipartFile;

public final class V {
    public static final long BATAS_ANGKA = 4294967295L;
    public static final List<String> PENANGANAN = List.of(
            "Belum Ditangani", "Sedang Ditangani", "Selesai Ditangani", "Tidak Memerlukan Tindak Lanjut");
    public static final List<String> STATUS = List.of(
            "Tertunda", "Ditolak", "Belum Ditangani", "Sedang Ditangani", "Selesai Ditangani",
            "Tidak Memerlukan Tindak Lanjut", "Case Closed");
    public static final List<String> LABEL = List.of("Informasi", "Imbauan", "Peringatan", "Evakuasi");
    public static final List<String> KOLOM_KORBAN = List.of(
            "jumlah_luka", "jumlah_hilang", "jumlah_meninggal", "jumlah_mengungsi", "jumlah_selamat");
    public static final List<String> PERAN = List.of("Warga", "Petugas", "Relawan", "Admin", "Sistem");
    private static final Pattern FORMAT_TOKEN_WARGA = Pattern.compile(
            "[a-f0-9]{64}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}");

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
        long parsed;
        try {
            parsed = new BigDecimal(String.valueOf(input instanceof String text ? text.strip() : input)).longValueExact();
        } catch (NumberFormatException | ArithmeticException error) {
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
        try {
            long id = Long.parseLong(String.valueOf(input));
            if (id > 0) {
                return String.valueOf(id);
            }
        } catch (NumberFormatException ignored) {
        }
        fail(400, "Nomor laporan tidak valid.");
        return null;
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
            Object laporan, String kelurahan, String awal, String akhir) {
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
            String type = file.getContentType();
            String extension = "image/jpeg".equals(type) ? "jpg"
                    : "image/png".equals(type) ? "png"
                    : "image/webp".equals(type) ? "webp" : null;
            if (extension == null) {
                fail(400, "Gunakan foto JPG, PNG, atau WebP.");
                return photos;
            }
            photos.add(new Photo(bytes, UUID.randomUUID() + "." + extension));
        }
        return photos;
    }

    public static void savePhotos(JdbcTemplate db, List<Photo> photos, Long laporan, Long pembaruan,
            Path uploadDir, List<Path> written) {
        try {
            if (!photos.isEmpty()) {
                Files.createDirectories(uploadDir);
            }
            for (Photo photo : photos) {
                Path path = uploadDir.resolve(photo.name());
                Files.write(path, photo.bytes(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                written.add(path);
                db.update("INSERT INTO foto (id_laporan,id_pembaruan,url_foto) VALUES (?,?,?)",
                        laporan, pembaruan, "uploads/" + photo.name());
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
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
                output.append('"').append(text.replace("\"", "\"\"")).append('"');
            }
        }
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/csv; charset=utf-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
        response.getWriter().write("\uFEFF" + output);
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Jakarta"));
    }

    public record Photo(byte[] bytes, String name) {
    }
}
