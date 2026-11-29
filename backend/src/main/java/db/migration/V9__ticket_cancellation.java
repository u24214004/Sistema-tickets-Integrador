package db.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Adds the final CANCELADO status and records who cancelled a ticket and when.
 *
 * <p>V1 created the status CHECK without a name, so each database generated its own
 * (PostgreSQL: {@code tickets_status_check}; H2, used by the tests, something else).
 * This migration looks it up in information_schema to replace it on both.
 */
public class V9__ticket_cancellation extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        try (Statement sql = connection.createStatement()) {
            for (String name : statusChecks(connection)) {
                sql.execute("ALTER TABLE tickets DROP CONSTRAINT \"" + name + "\"");
            }
            sql.execute("ALTER TABLE tickets ADD CONSTRAINT tickets_status_check CHECK (status IN"
                    + " ('ABIERTO', 'EN_PROCESO', 'EN_ESPERA', 'RESUELTO', 'CANCELADO'))");
            sql.execute("ALTER TABLE tickets ADD COLUMN cancelled_by BIGINT REFERENCES app_users(id)");
            sql.execute("ALTER TABLE tickets ADD COLUMN cancelled_at TIMESTAMP WITH TIME ZONE");
            // Both are set together, exactly when (and only when) the ticket is cancelled.
            sql.execute("ALTER TABLE tickets ADD CONSTRAINT tickets_cancellation_check CHECK ("
                    + "(status = 'CANCELADO' AND cancelled_by IS NOT NULL AND cancelled_at IS NOT NULL)"
                    + " OR (status <> 'CANCELADO' AND cancelled_by IS NULL AND cancelled_at IS NULL))");
        }
    }

    /** CHECK constraints of {@code tickets} that list the statuses (not the NOT NULL ones PostgreSQL reports too). */
    private static List<String> statusChecks(Connection connection) throws SQLException {
        var names = new ArrayList<String>();
        String query = "SELECT tc.constraint_name FROM information_schema.table_constraints tc"
                + " JOIN information_schema.check_constraints cc"
                + "   ON cc.constraint_schema = tc.constraint_schema AND cc.constraint_name = tc.constraint_name"
                + " WHERE LOWER(tc.table_name) = 'tickets' AND tc.constraint_type = 'CHECK'"
                + "   AND tc.table_schema = CURRENT_SCHEMA"
                + "   AND UPPER(cc.check_clause) LIKE '%RESUELTO%'";
        try (Statement sql = connection.createStatement(); var rows = sql.executeQuery(query)) {
            while (rows.next()) {
                names.add(rows.getString(1));
            }
        }
        if (names.isEmpty()) {
            throw new IllegalStateException("No se encontró la restricción de estados de la tabla tickets");
        }
        return names;
    }
}
