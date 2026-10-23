package com.vn.boltx.gateway.db.connection;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.util.Properties;
import java.util.TimeZone;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PostgreDataSourceFactory {
    public final static Logger log = LoggerFactory.getLogger(PostgreDataSourceFactory.class);

    private PostgreDataSourceFactory() {
    }

    public static HikariDataSource create(Properties properties) {
        TimeZone.setDefault(
                TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));

        HikariConfig config = new HikariConfig();

        log.info("JVM timezone = {}", java.util.TimeZone.getDefault().getID());
        log.info("user.timezone = {}", System.getProperty("user.timezone"));

        config.setPoolName(property(properties, "postgre.pool.name", "db.pool.name", "postgre-pool"));
        config.setJdbcUrl(required(properties, "postgre.url", "db.url"));
        config.setUsername(required(properties, "postgre.username", "db.username"));
        config.setPassword(required(properties, "postgre.password", "db.password"));
        config.setDriverClassName(property(properties, "postgre.driver", "db.driver", "org.postgresql.Driver"));

        config.setMaximumPoolSize(
                intProperty(properties, "postgre.pool.maximumPoolSize", "db.pool.maximumPoolSize", 10));
        config.setMinimumIdle(intProperty(properties, "postgre.pool.minimumIdle", "db.pool.minimumIdle", 2));
        config.setConnectionTimeout(
                longProperty(properties, "postgre.pool.connectionTimeoutMs", "db.pool.connectionTimeoutMs", 30000L));
        config.setIdleTimeout(longProperty(properties, "postgre.pool.idleTimeoutMs", "db.pool.idleTimeoutMs", 300000L));
        config.setMaxLifetime(longProperty(properties, "postgre.pool.maxLifetimeMs", "db.pool.maxLifetimeMs", 600000L));
        config.setConnectionInitSql("SET TIME ZONE 'Asia/Ho_Chi_Minh'");

        return new HikariDataSource(config);
    }

    private static String required(Properties properties, String primaryKey, String fallbackKey) {
        String value = property(properties, primaryKey, fallbackKey, null);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required config: " + primaryKey + " or " + fallbackKey);
        }
        return value.trim();
    }

    private static String property(Properties properties, String primaryKey, String fallbackKey, String defaultValue) {
        String value = properties.getProperty(primaryKey);
        if (value == null || value.isBlank()) {
            value = properties.getProperty(fallbackKey, defaultValue);
        }
        return value == null ? null : value.trim();
    }

    private static int intProperty(Properties properties, String primaryKey, String fallbackKey, int defaultValue) {
        return Integer.parseInt(property(properties, primaryKey, fallbackKey, Integer.toString(defaultValue)));
    }

    private static long longProperty(Properties properties, String primaryKey, String fallbackKey, long defaultValue) {
        return Long.parseLong(property(properties, primaryKey, fallbackKey, Long.toString(defaultValue)));
    }
}
