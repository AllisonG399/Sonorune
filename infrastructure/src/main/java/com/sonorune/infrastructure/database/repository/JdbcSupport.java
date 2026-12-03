package com.sonorune.infrastructure.database.repository;

import com.sonorune.core.domain.exception.InvalidMetadataException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Optional;

/** Small helpers shared by the JDBC repositories. */
final class JdbcSupport {

    private JdbcSupport() {}

    /**
     * Returns {@code value} stripped, or throws if it is missing.
     *
     * @throws InvalidMetadataException if {@code value} is null or blank
     */
    static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidMetadataException(field + " must not be blank");
        }
        return value.strip();
    }

    /**
     * Reads a nullable {@code INTEGER} column. {@link ResultSet#getLong} returns 0 for SQL {@code
     * NULL}, so {@link ResultSet#wasNull()} tells the two apart.
     */
    static Optional<Long> optionalLong(ResultSet row, String column) throws SQLException {
        long value = row.getLong(column);
        return row.wasNull() ? Optional.empty() : Optional.of(value);
    }

    /** Reads a nullable {@code TEXT} column. */
    static Optional<String> optionalText(ResultSet row, String column) throws SQLException {
        return Optional.ofNullable(row.getString(column));
    }

    /** Sets a parameter to a number, or to SQL {@code NULL} when absent. */
    static void setOptionalLong(PreparedStatement statement, int index, Optional<Long> value)
            throws SQLException {
        if (value.isPresent()) {
            statement.setLong(index, value.get());
        } else {
            statement.setNull(index, Types.INTEGER);
        }
    }

    /** Sets a parameter to text, or to SQL {@code NULL} when absent. */
    static void setOptionalText(PreparedStatement statement, int index, Optional<String> value)
            throws SQLException {
        if (value.isPresent()) {
            statement.setString(index, value.get());
        } else {
            statement.setNull(index, Types.VARCHAR);
        }
    }
}
