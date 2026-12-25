package ma.upf.j2ee.backend.receiving;

import jakarta.annotation.Resource;
import jakarta.ejb.*;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.domain.DockSlot;
import ma.upf.j2ee.backend.domain.Reception;
import java.time.Instant;
import java.util.Properties;
import java.util.logging.Logger;

@Stateless
public class CarrierReminders {
    private static final Logger LOG = Logger.getLogger(CarrierReminders.class.getName());
    @PersistenceContext private EntityManager em;
    @Resource private SessionContext context;

    @Schedule(hour = "*", minute = "*", second = "0", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void check() {
        var now = Instant.now();
        var ids = em.createQuery("""
                select r.id from Reception r where r.controleLe is null and r.slot.sent is null
                and r.slot.start > :now and r.slot.start <= :limit order by r.slot.start, r.id
                """, Long.class).setParameter("now", now).setParameter("limit", now.plus(DockSlot.LEAD))
                .getResultList();
        var worker = context.getBusinessObject(CarrierReminders.class);
        for (long id : ids) {
            try {
                worker.send(id);
            } catch (EJBException failed) {
                LOG.warning("Reminder transaction failed for receipt " + id);
            }
        }
    }

    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void send(long id) {
        var receipt = em.find(Reception.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (receipt == null || receipt.getControleLe() != null) return;
        var slot = receipt.getSlot();
        if (slot == null || !slot.reminderDue(Instant.now())) return;
        var smtp = new Properties();
        smtp.setProperty("mail.smtp.host", System.getenv().getOrDefault("STOCKPRO_SMTP_HOST", "127.0.0.1"));
        smtp.setProperty("mail.smtp.port", System.getenv().getOrDefault("STOCKPRO_SMTP_PORT", "1025"));
        smtp.setProperty("mail.smtp.connectiontimeout", "3000");
        smtp.setProperty("mail.smtp.timeout", "5000");
        smtp.setProperty("mail.smtp.writetimeout", "5000");
        try {
            var mail = new MimeMessage(Session.getInstance(smtp));
            mail.setFrom(new InternetAddress("receiving@stockpro.test"));
            mail.setRecipient(Message.RecipientType.TO, new InternetAddress(slot.email(), true));
            mail.setSubject("StockPro | Delivery reminder #" + id);
            mail.setText("""
                    Hello %s,

                    Delivery %s is scheduled at %s, dock %s.
                    Date: %s
                    Time: %s to %s (Africa/Casablanca)

                    Please present your delivery reference on arrival.
                    """.formatted(slot.carrier(), receipt.getReference(), receipt.getEntrepot().getNom(),
                    slot.dock(), slot.day(), slot.from(), slot.to()), "UTF-8");
            Transport.send(mail);
            slot.markSent(Instant.now());
        } catch (MessagingException failure) {
            LOG.warning("SMTP failed for receipt " + id + ". Will retry before arrival.");
        }
    }
}
