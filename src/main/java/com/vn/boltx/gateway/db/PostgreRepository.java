package com.vn.boltx.gateway.db;

import java.sql.Array;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.postgresql.util.PGobject;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.vn.boltx.gateway.utils.JsonUtils;

public class PostgreRepository {
    private static final String INSERT_CUSTOMER_INFO_SQL = """
            INSERT INTO analysis.customer_info (
                external_id,
                source_system,
                payload,
                received_at
            )
            VALUES (
                ?,
                ?,
                ?::jsonb,
                CURRENT_TIMESTAMP
            )
            ON CONFLICT (external_id)
            DO UPDATE
            SET
                payload = EXCLUDED.payload,
                received_at = CURRENT_TIMESTAMP;
            """;

    private static final String INSERT_ASSET_SQL = """
            INSERT INTO analysis.asset (
                external_id,
                source_system,
                payload,
                received_at
            )
            VALUES (
                ?,
                ?,
                ?::jsonb,
                CURRENT_TIMESTAMP
            )
            ON CONFLICT (external_id)
            DO UPDATE
            SET
                payload = EXCLUDED.payload,
                received_at = CURRENT_TIMESTAMP;
            """;

    private static final String CALL_SP_PROCESS_COMMAND_SQL = """
            CALL asset_management.sp_process_command(?, ?::jsonb, ?, ?)
            """;
    private static final String CALL_APPROVAL_SP_PROCESS_COMMAND_SQL = """
            CALL approval.sp_process_command(?, ?::jsonb, ?, ?)
            """;

    private final DataSource dataSource;

    public PostgreRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public int upsertSummaryReport(String tableName, LocalDate rptDate, String jsonData) throws SQLException {
        return upsertSummaryReport(tableName, rptDate, null, jsonData);
    }

    public int upsertSummaryReport(String tableName, LocalDate rptDate, String extraCode, String jsonData) throws SQLException {

        String conflictClause;
        String extraColumn;
        String extraPlaceholder;

        if (extraCode == null) {
            conflictClause = "rpt_date";
            extraColumn = "";
            extraPlaceholder = "";
        } else {
            String extraColumnName = getExtraColumnName(tableName);
            conflictClause = "rpt_date, " + extraColumnName;
            extraColumn = extraColumnName + ",";
            extraPlaceholder = "?::text,";
        }

        String sql = """
                INSERT INTO analysis.%s (
                    rpt_date,
                    %s payload,
                    loaded_at,
                    status
                )
                VALUES (
                    ?::date,
                    %s ?::jsonb,
                    NOW(),
                    'INSERTED'
                )
                ON CONFLICT (%s)
                DO UPDATE SET
                    payload    = EXCLUDED.payload,
                    loaded_at  = NOW(),
                    status     = 'UPDATED';
                """.formatted(tableName, extraColumn, extraPlaceholder, conflictClause);

        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setObject(1, rptDate);
            int paramIndex = 2;
            if (extraCode != null) {
                statement.setString(paramIndex++, extraCode);
            }
            statement.setString(paramIndex, jsonData);

            return statement.executeUpdate();
        }
    }

    private static String getExtraColumnName(String tableName) {
        return switch (tableName) {
            case "summary_report_branch" -> "c_branch_code";
            case "summary_report_product" -> "c_product_code";
            case "summary_report_term" -> "c_term";
            case "summary_report_invest_apartment" -> "apartment_code";
            case "summary_report_finra_shield" -> "apartment_code";
            case "summary_report_invest_partner" -> "partner_code";
            case "summary_report_debt_group" -> "dept_group_code";
            default -> throw new IllegalArgumentException("Table has no extra column: " + tableName);
        };
    }

    public int insertCustomerInfo(String cccd, String source, String jsonData) throws SQLException {
        return insert(INSERT_CUSTOMER_INFO_SQL, cccd, source, jsonData);
    }

    public int insertAsset(String cccd, String source, String jsonData) throws SQLException {
        return insert(INSERT_ASSET_SQL, cccd, source, jsonData);
    }

    private int insert(String sql, String cccd, String source, String jsonData) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, cccd);
            statement.setString(2, source);
            statement.setString(3, jsonData);

            return statement.executeUpdate();
        }
    }

    public List<Map<String, Object>> callSpProcessCommand(
            String command,
            String jsonInput,
            String email) throws SQLException {

        try {
            return executeSpProcessCommand(CALL_SP_PROCESS_COMMAND_SQL, command, jsonInput, email);
        } catch (SQLException e) {
            if (!isUnsupportedCommand(e)) {
                throw e;
            }
            return executeSpProcessCommand(CALL_APPROVAL_SP_PROCESS_COMMAND_SQL, command, jsonInput, email);
        }
    }

    private List<Map<String, Object>> executeSpProcessCommand(
            String sql,
            String command,
            String jsonInput,
            String email) throws SQLException {

        try (Connection connection = dataSource.getConnection()) {

            connection.setAutoCommit(false);

            try (CallableStatement statement = connection.prepareCall(sql)) {

                statement.setString(1, command);

                if (jsonInput == null) {
                    statement.setNull(2, Types.OTHER);
                } else {
                    statement.setObject(2, jsonInput, Types.OTHER);
                }

                if (email == null) {
                    statement.setNull(3, Types.VARCHAR);
                } else {
                    statement.setString(3, email);
                }

                statement.registerOutParameter(4, Types.OTHER);

                statement.execute();

                try (ResultSet resultSet = (ResultSet) statement.getObject(4)) {

                    List<Map<String, Object>> rows = extractRows(resultSet);

                    connection.commit();

                    return rows;
                }

            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    private static boolean isUnsupportedCommand(SQLException exception) {
        return "P0001".equals(exception.getSQLState())
                && exception.getMessage() != null
                && exception.getMessage().contains("Lệnh không được hỗ trợ");
    }

    public List<String> findEmployeeEmails(Object... employeeIds) throws SQLException {
        LinkedHashSet<java.util.UUID> ids = new LinkedHashSet<>();
        if (employeeIds != null) {
            for (Object employeeId : employeeIds) {
                if (employeeId == null || employeeId.toString().isBlank()) {
                    continue;
                }
                try {
                    ids.add(employeeId instanceof java.util.UUID uuid
                            ? uuid
                            : java.util.UUID.fromString(employeeId.toString()));
                } catch (IllegalArgumentException e) {
                    throw new SQLException("Invalid employee id returned by stored procedure", e);
                }
            }
        }
        if (ids.isEmpty()) {
            return List.of();
        }

        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        String sql = "SELECT DISTINCT email FROM asset_management.employee WHERE id IN (" + placeholders + ")";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (java.util.UUID id : ids) {
                statement.setObject(index++, id);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                List<String> emails = new ArrayList<>();
                while (resultSet.next()) {
                    String email = resultSet.getString("email");
                    if (email != null && !email.isBlank() && !emails.contains(email.trim())) {
                        emails.add(email.trim());
                    }
                }
                return emails;
            }
        }
    }

    private static List<Map<String, Object>> extractRows(ResultSet resultSet) throws SQLException {
        ResultSetMetaData metaData = resultSet.getMetaData();
        int columnCount = metaData.getColumnCount();

        List<Map<String, Object>> rows = new ArrayList<>();
        while (resultSet.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= columnCount; i++) {
                Object value = resultSet.getObject(i);

                if (value instanceof PGobject pgObject
                        && "jsonb".equalsIgnoreCase(pgObject.getType())) {

                    try {
                        value = JsonUtils.readValue(pgObject.getValue(), Object.class);
                    } catch (JsonProcessingException e) {
                        throw new SQLException(
                                "Cannot parse jsonb column: "
                                        + metaData.getColumnLabel(i),
                                e);
                    }
                } else if (value instanceof Array sqlArray) {
                    try {
                        value = Arrays.asList((Object[]) sqlArray.getArray());
                    } finally {
                        sqlArray.free();
                    }
                }
                row.put(metaData.getColumnLabel(i), value);
            }
            rows.add(row);
        }
        return rows;
    }
}
