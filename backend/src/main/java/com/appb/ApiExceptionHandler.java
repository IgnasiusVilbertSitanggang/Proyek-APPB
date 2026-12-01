package com.appb;

import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.multipart.MultipartException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> api(ApiException error) {
        return body(error.getStatus(), error.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> upload(MaxUploadSizeExceededException error) {
        return body(400, "Jumlah atau ukuran berkas melebihi batas.");
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Map<String, Object>> multipart(MultipartException error) {
        return body(400, "Jumlah atau ukuran berkas melebihi batas.");
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Map<String, Object>> duplicate(DuplicateKeyException error) {
        return body(409, "Data yang sama sudah tersedia.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> integrity(DataIntegrityViolationException error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        int code = root instanceof SQLException sqlError ? sqlError.getErrorCode() : 0;
        String message = root.getMessage() == null ? "" : root.getMessage();
        if (code == 1452 || message.contains("FOREIGN KEY constraint fails") || message.contains("foreign key constraint fails")) {
            return body(400, "Data rujukan tidak ditemukan atau wilayahnya berbeda.");
        }
        if (code == 1451) {
            return body(409, "Data masih dipakai oleh tabel lain.");
        }
        if (code == 3819 || message.contains("Check constraint")) {
            return body(400, "Data tidak memenuhi aturan basis data.");
        }
        if (code == 1062) {
            return body(409, "Data yang sama sudah tersedia.");
        }
        return body(400, "Data tidak memenuhi aturan basis data.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, Object>> badRequest(Exception error) {
        return body(400, "Permintaan tidak valid.");
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<Map<String, Object>> notFound(NoHandlerFoundException error, HttpServletRequest request) {
        if (request.getRequestURI().startsWith("/api/")) {
            return body(404, "Alamat API tidak ditemukan.");
        }
        return body(404, "Halaman tidak ditemukan.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> other(Exception error, HttpServletRequest request) {
        log.error("Gagal memproses {}", request.getRequestURI(), error);
        return body(500, "Server gagal memproses permintaan. Periksa kembali konfigurasi MySQL.");
    }

    private ResponseEntity<Map<String, Object>> body(int status, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pesan", message);
        return ResponseEntity.status(HttpStatus.valueOf(status)).body(result);
    }
}
