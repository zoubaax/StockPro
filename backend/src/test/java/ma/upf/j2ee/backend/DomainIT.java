package ma.upf.j2ee.backend;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.orders.WaitlistChecks;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DomainIT {
    @Test
    void validatesMappingsAgainstMigrations() throws Exception {
        try (var db = new PostgreSQLContainer("postgres:16-alpine")) {
            db.start();
            try (var connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                 var sql = connection.createStatement()) {
                for (String file : List.of("V1__warehouse_core.sql", "V2__warehouse_assignments.sql", "V3__article_history.sql",
                        "V4__receptions.sql", "V5__outbound_orders.sql", "V6__reservations.sql", "V7__waitlist.sql",
                        "V8__dock_schedule.sql", "V9__picking.sql", "V10__packing.sql", "V11__shipments.sql")) {
                    try (var input = getClass().getResourceAsStream("/db/migration/" + file)) {
                        assertNotNull(input);
                        sql.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
            var config = new Configuration()
                    .setProperty("hibernate.connection.url", db.getJdbcUrl())
                    .setProperty("hibernate.connection.username", db.getUsername())
                    .setProperty("hibernate.connection.password", db.getPassword())
                    .setProperty("hibernate.hbm2ddl.auto", "validate");
            for (var type : List.of(Client.class, ContratClient.class, FamilleArticle.class, Article.class,
                    Lot.class, Entrepot.class, Zone.class, Allee.class, Emplacement.class, Stock.class,
                    DocumentArticle.class, Utilisateur.class, MouvementStock.class, Entree.class,
                    Sortie.class, Transfert.class, Reception.class, LigneReception.class,
                    CommandeSortie.class, LigneCommande.class, Reservation.class, Vague.class, Colis.class, Expedition.class)) {
                config.addAnnotatedClass(type);
            }
            try (var factory = config.buildSessionFactory()) {
                var id = roundTrip(factory);
                WaitlistChecks.run(factory, id);
                competingReservations(factory, id);
            }
        }
    }

    private Long roundTrip(EntityManagerFactory factory) {
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var client = new Client("C", "Client");
            var famille = new FamilleArticle("Boissons");
            var article = new Article(client, famille, "X", "Eau", new Dimensions(10, 20, 30), 500, null);
            var lot = new Lot(article, "L1", LocalDate.of(2030, 1, 1), "MA");
            var depot = new Entrepot("E", "Depot");
            var zone = new Zone(depot, "Z");
            var allee = new Allee(zone, "A");
            var a = new Emplacement(allee, "01", TypeEmplacement.RESERVE, 50000, 5000);
            var b = new Emplacement(allee, "02", TypeEmplacement.PICKING, 50000, 5000);
            var stock = new Stock(lot, b, 1);
            var user = new Utilisateur("picker", null);
            user.affecter(depot);
            var doc = new DocumentArticle(article, "fiche.pdf", "application/pdf", 100);
            em.persist(client);
            em.persist(client.souscrire(20));
            List.of(famille, article, lot, depot, zone, allee, a, b, stock, user, doc,
                    new Entree(lot, a, 2, "picker"), new Transfert(lot, a, b, 2, "picker"),
                    new Sortie(lot, b, 1, "picker")).forEach(em::persist);
            em.getTransaction().commit();
            em.clear();

            var loaded = em.find(Client.class, client.getId());
            assertEquals(client.getId(), loaded.getContrat().getId());
            assertEquals(20, loaded.getContrat().getMaxEmplacements());
            assertEquals(lot.getId(), loaded.getArticles().getFirst().getLots().getFirst().getId());
            var warehouse = em.find(Utilisateur.class, user.getId()).getEntrepots().iterator().next();
            assertEquals(2, warehouse.getZones().getFirst().getAllees().getFirst().getEmplacements().size());
            var fiche = em.find(DocumentArticle.class, doc.getId());
            assertNotNull(fiche.getCreeLe());
            assertEquals(doc.getCleStockage(), fiche.getCleStockage());
            var found = em.createNamedQuery("Article.parReference", Article.class)
                    .setParameter("clientId", client.getId()).setParameter("reference", "X").getSingleResult();
            assertEquals(30, found.getDimensions().getHauteurMm());
            var history = em.createNamedQuery("MouvementStock.historique", MouvementStock.class)
                    .setParameter("articleId", found.getId()).setParameter("clientId", client.getId())
                    .getResultList();
            assertEquals(3, history.size());
            assertInstanceOf(Sortie.class, history.getFirst());
            assertInstanceOf(Transfert.class, history.get(1));
            assertInstanceOf(Entree.class, history.getLast());
            assertNotNull(history.getFirst().getValideLe());
            return stock.getId();
        }
    }

    private void competingReservations(EntityManagerFactory factory, Long id) {
        try (var first = factory.createEntityManager(); var second = factory.createEntityManager()) {
            first.getTransaction().begin();
            second.getTransaction().begin();
            first.find(Stock.class, id).reserver(1);
            second.find(Stock.class, id).reserver(1);
            first.getTransaction().commit();
            assertThrows(OptimisticLockException.class, second::flush);
            second.getTransaction().rollback();
            first.clear();
            assertEquals(0, first.find(Stock.class, id).getDisponible());
        }
    }
}
