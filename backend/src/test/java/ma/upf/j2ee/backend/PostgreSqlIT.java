package ma.upf.j2ee.backend;

import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class PostgreSqlIT {
    @Test
    void warehouseSchemaPreservesOwnershipQuantitiesAndHistory() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                    postgres.getUsername(), postgres.getPassword());
                 var sql = connection.createStatement();
                 var migration = getClass().getResourceAsStream("/db/migration/V1__warehouse_core.sql")) {
                assertEquals(16, connection.getMetaData().getDatabaseMajorVersion());
                assertNotNull(migration);
                sql.execute(new String(migration.readAllBytes(), StandardCharsets.UTF_8));
                sql.execute("""
                        INSERT INTO client(code, raison_sociale) VALUES ('A','Alpha'),('B','Beta');
                        INSERT INTO article(client_id,reference,designation,longueur_mm,largeur_mm,hauteur_mm,poids_g)
                            VALUES (1,'X','Box',10,10,10,50),(2,'X','Box',10,10,10,50);
                        INSERT INTO lot(article_id,numero) VALUES (1,'L1'),(1,'L2');
                        INSERT INTO entrepot(code,nom) VALUES ('E','Depot');
                        INSERT INTO zone(entrepot_id,code) VALUES (1,'Z');
                        INSERT INTO allee(zone_id,code) VALUES (1,'A');
                        INSERT INTO emplacement(allee_id,code,type_emplacement,capacite_mm3,capacite_g)
                            VALUES (1,'01','RESERVE',100000,10000),(1,'02','PICKING',100000,10000);
                        INSERT INTO stock(lot_id,emplacement_id,quantite,reservee)
                            VALUES (1,1,5,2),(1,2,2,0),(2,1,1,0);
                        """);
                rejected(sql, "23505", "UPDATE article SET client_id=1 WHERE id=2");
                rejected(sql, "23505", "INSERT INTO stock(lot_id,emplacement_id,quantite) VALUES (1,1,3)");
                rejected(sql, "23503", "DELETE FROM lot WHERE id=1");
                rejected(sql, "23514", "UPDATE stock SET reservee=6 WHERE id=1");
                rejected(sql, "23514", "UPDATE stock SET quantite=-1 WHERE id=1");
                String transfer = """
                        INSERT INTO mouvement_stock(lot_id,type_mouvement,quantite,auteur_sub,source_id,destination_id)
                        VALUES (1,'TRANSFERT',1,'picker',1,
                        """;
                rejected(sql, "23514", transfer + "1)");
                sql.execute(transfer + "2)");
                rejected(sql, "23514", "UPDATE mouvement_stock SET quantite=2");
                rejected(sql, "23514", "DELETE FROM mouvement_stock");
                rejected(sql, "23514", "TRUNCATE mouvement_stock");
            }
        }
    }

    private static void rejected(Statement sql, String state, String query) {
        var error = assertThrows(SQLException.class, () -> sql.execute(query), query);
        assertEquals(state, error.getSQLState(), query);
    }
}
