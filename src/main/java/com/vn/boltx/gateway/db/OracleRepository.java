package com.vn.boltx.gateway.db;

import javax.sql.DataSource;

import com.vn.boltx.gateway.model.ProcedureResult;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;

public class OracleRepository {

    private static final String UPDATE_REQUEST_SQL = """
            BEGIN
                CORE_REQUEST.UPDATE_REQUEST(
                    ?, ?, ?, ?
                );
            END;
            """;

    private final DataSource dataSource;

    public OracleRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public ProcedureResult updateRequest(String cmd, String jsonObjectStr) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             CallableStatement statement = connection.prepareCall(UPDATE_REQUEST_SQL)) {

            statement.setString(1, cmd);
            statement.setString(2, jsonObjectStr);
            statement.registerOutParameter(3, Types.INTEGER);
            statement.registerOutParameter(4, Types.VARCHAR);

            statement.execute();

            int code = statement.getInt(3);
            Integer nullableCode = statement.wasNull() ? null : code;

            return new ProcedureResult(nullableCode, statement.getString(4), null);
        }
    }
}
