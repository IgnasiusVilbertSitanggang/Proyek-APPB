package com.appb;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class Db {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public Db(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public List<Map<String, Object>> rows(String sql, Object... parameters) {
        return jdbc.queryForList(sql, parameters);
    }

    public Map<String, Object> one(String sql, Object... parameters) {
        List<Map<String, Object>> found = rows(sql, parameters);
        return found.isEmpty() ? null : found.get(0);
    }

    public long scalar(String sql, Object... parameters) {
        Long value = jdbc.queryForObject(sql, Long.class, parameters);
        return value == null ? 0L : value;
    }

    public long insert(String sql, Object... parameters) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            return statement;
        }, key);
        Number generated = key.getKey();
        return generated == null ? jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class) : generated.longValue();
    }

    public <T> T tx(Supplier<T> work, String lock) {
        return transaction.execute(status -> {
            if (lock != null && !lock.isBlank()) {
                List<Integer> acquired = jdbc.query(
                        "SELECT GET_LOCK(SHA2(CONCAT(DATABASE(),?),256), 8)",
                        (rs, row) -> rs.getInt(1), lock);
                if (acquired.isEmpty() || acquired.get(0) != 1) {
                    V.fail(409, "Data sedang dipakai. Coba kembali.");
                }
                AtomicBoolean released = new AtomicBoolean(false);
                Runnable release = () -> {
                    if (released.compareAndSet(false, true)) {
                        jdbc.query("SELECT RELEASE_LOCK(SHA2(CONCAT(DATABASE(),?),256))",
                                (rs, row) -> rs.getInt(1), lock);
                    }
                };
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        release.run();
                    }

                    @Override
                    public void afterCompletion(int status) {
                        release.run();
                    }
                });
            }
            return work.get();
        });
    }

    public <T> T tx(Supplier<T> work) {
        return tx(work, null);
    }
}
