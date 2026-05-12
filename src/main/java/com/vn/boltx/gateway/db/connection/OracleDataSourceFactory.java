package com.vn.boltx.gateway.db.connection;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.util.Properties;

public final class OracleDataSourceFactory {

    private OracleDataSourceFactory() {
    }

    public static HikariDataSource create(Properties properties) {
        HikariConfig config = new HikariConfig();

        config.setPoolName(properties.getProperty("db.pool.name", "oracle-pool"));
        config.setJdbcUrl(required(properties, "db.url"));
        config.setUsername(required(properties, "db.username"));
        config.setPassword(required(properties, "db.password"));
        config.setDriverClassName(properties.getProperty("db.driver", "oracle.jdbc.OracleDriver"));

        config.setMaximumPoolSize(intProperty(properties, "db.pool.maximumPoolSize", 10));
        config.setMinimumIdle(intProperty(properties, "db.pool.minimumIdle", 2));
        config.setConnectionTimeout(longProperty(properties, "db.pool.connectionTimeoutMs", 30000L));
        config.setIdleTimeout(longProperty(properties, "db.pool.idleTimeoutMs", 600000L));
        config.setMaxLifetime(longProperty(properties, "db.pool.maxLifetimeMs", 1800000L));

        return new HikariDataSource(config);
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required config: " + key);
        }
        return value.trim();
    }

    private static int intProperty(Properties properties, String key, int defaultValue) {
        return Integer.parseInt(properties.getProperty(key, Integer.toString(defaultValue)));
    }

    private static long longProperty(Properties properties, String key, long defaultValue) {
        return Long.parseLong(properties.getProperty(key, Long.toString(defaultValue)));
    }
}
