package ma.upf.j2ee.backend.orders;

import jakarta.persistence.EntityManagerFactory;
import ma.upf.j2ee.backend.domain.*;
import java.time.*;
import java.util.UUID;

import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.*;
import static org.junit.jupiter.api.Assertions.*;

public final class WaitlistChecks {
    private WaitlistChecks() {}

    public static void run(EntityManagerFactory factory, long stockId) {
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var queue = new Waitlist();
            queue.em = em;
            var stock = em.find(Stock.class, stockId);
            var article = stock.getLot().getArticle();
            var client = article.getClient();
            var site = stock.getEmplacement().getAllee().getZone().getEntrepot();
            var user = new Utilisateur("waiting-client", client);
            em.persist(user);
            var address = new AdresseLivraison("Test", "1 Rue", "Fes", "30000", "Maroc");
            var first = new CommandeSortie(UUID.randomUUID(), client, site, user, address, "Test");
            var next = new CommandeSortie(UUID.randomUUID(), client, site, user, address, "Test");
            first.ajouter(article, 2);
            next.ajouter(article, 1);
            var now = Instant.now();
            first.rejoindreListe(now.minusSeconds(60));
            next.rejoindreListe(now);
            assertThrows(IllegalStateException.class, () -> first.rejoindreListe(now));
            em.persist(next); // The earlier queue entry must win despite its higher order id.
            em.persist(first);
            em.flush();
            long owner = client.getId(), warehouse = site.getId();
            assertTrue(queue.hasPriorityOrder(next));
            queue.promote(owner, warehouse);
            assertEquals(0, stock.getReservee());
            assertEquals(EN_LISTE_ATTENTE, next.getStatut());

            stock.recevoir(1);
            queue.promote(owner, warehouse + 1);
            assertEquals(0, stock.getReservee());
            queue.promote(owner, warehouse);
            queue.promote(owner, warehouse); // JMS redelivery
            assertEquals(RESERVEE, first.getStatut());
            assertEquals(2, stock.getReservee());
            assertEquals(EN_LISTE_ATTENTE, next.getStatut());
            assertEquals(4, Duration.between(now, first.getExpiration()).toHours());
            assertThrows(IllegalStateException.class, () -> first.valider(first.getExpiration()));

            em.createQuery("select r from Reservation r where r.ligne.commande = :order", Reservation.class)
                    .setParameter("order", first).getResultList().forEach(Reservation::liberer);
            first.annuler(first.getExpiration());
            queue.promote(owner, warehouse);
            assertEquals(RESERVEE, next.getStatut());
            assertEquals(1, stock.getReservee());
            next.valider(Instant.now());
            assertEquals(VALIDEE, next.getStatut());
            em.flush();
            em.getTransaction().rollback();
        }
    }
}
