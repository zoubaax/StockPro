package ma.upf.j2ee.backend;

import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PostgreSqlIT {
    @Test
    void connectsToIsolatedPostgres16() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                    postgres.getUsername(), postgres.getPassword())) {
                assertEquals(16, connection.getMetaData().getDatabaseMajorVersion());
            }
        }
    }
}
