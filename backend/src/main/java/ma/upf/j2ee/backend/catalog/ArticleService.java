package ma.upf.j2ee.backend.catalog;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;
import java.util.List;

import static ma.upf.j2ee.backend.catalog.Catalog.*;
import static ma.upf.j2ee.backend.catalog.CatalogException.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@TransactionAttribute(TransactionAttributeType.REQUIRED)
@RolesAllowed("ADMIN")
public class ArticleService {
    @PersistenceContext
    private EntityManager em;
    @EJB
    private AccessService access;

    public List<Option> clients() {
        access.requireAdmin();
        return em.createQuery("select c from Client c order by c.raisonSociale", Client.class)
                .getResultList().stream().map(c -> new Option(c.getId(), c.getRaisonSociale())).toList();
    }

    public long create(@NotNull @Valid ArticleInput input) {
        access.requireAdmin();
        var client = em.find(Client.class, input.clientId(), LockModeType.PESSIMISTIC_WRITE);
        require(client != null, "Unknown client.");
        checkReference(input, null);
        var article = new Article(client, null, input.reference().strip(), input.designation().strip(),
                dimensions(input), input.weightG(), input.hazard(), input.reorderPoint());
        em.persist(article);
        em.persist(new Lot(article, input.lot().strip(), input.expiry(), input.origin()));
        return article.getId();
    }

    public void update(long id, @NotNull @Valid ArticleInput input) {
        access.requireAdmin();
        var article = lock(id, input.version());
        require(article.getClient().getId() == input.clientId(), "The owner cannot be changed.");
        em.lock(article.getClient(), LockModeType.PESSIMISTIC_WRITE);
        checkReference(input, id);
        var lot = input.lotId() == null ? null : em.find(Lot.class, input.lotId());
        require(lot != null && lot.getArticle().getId() == id, "Invalid article lot.");
        checkVersion(lot.getVersion(), input.lotVersion());
        checkLot(article, input.lot(), lot.getId());
        if (hasStock(id) && dimensionsChanged(article, input)) {
            throw new CatalogException(409, "Empty the stock before changing physical dimensions or weight.");
        }
        article.modifier(input.reference().strip(), input.designation().strip(), dimensions(input),
                input.weightG(), input.hazard(), input.reorderPoint());
        lot.modifier(input.lot().strip(), input.expiry(), input.origin());
    }

    public void addLot(long id, @NotNull @Valid LotInput input) {
        access.requireAdmin();
        var article = lock(id, input.version());
        checkLot(article, input.lot(), null);
        em.persist(new Lot(article, input.lot().strip(), input.expiry(), input.origin()));
    }

    public void archive(long id, Long version) {
        access.requireAdmin();
        var article = lock(id, version);
        if (hasStock(id)) throw new CatalogException(409, "This article still has stock.");
        article.archiver();
    }

    private Article lock(long id, Long version) {
        var article = em.find(Article.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (article == null) throw new CatalogException(404, "Article not found.");
        checkVersion(article.getVersion(), version);
        if (article.getArchiveLe() != null) throw new CatalogException(409, "Article is archived.");
        return article;
    }

    private boolean hasStock(long id) {
        return !em.createQuery("select s.id from Stock s where s.lot.article.id=:id and s.quantite>0", Long.class)
                .setParameter("id", id).setMaxResults(1).getResultList().isEmpty();
    }

    private void checkReference(ArticleInput input, Long id) {
        var matches = em.createNamedQuery("Article.parReference", Article.class)
                .setParameter("clientId", input.clientId()).setParameter("reference", input.reference().strip())
                .getResultList();
        if (matches.stream().anyMatch(a -> !a.getId().equals(id))) {
            throw new CatalogException(409, "This client already has that reference.");
        }
    }

    private void checkLot(Article article, String number, Long id) {
        if (article.getLots().stream().anyMatch(l -> !l.getId().equals(id) && l.getNumero().equals(number.strip()))) {
            throw new CatalogException(409, "Lot number already exists.");
        }
    }

    private Dimensions dimensions(ArticleInput input) {
        return new Dimensions(input.lengthMm(), input.widthMm(), input.heightMm());
    }

    private boolean dimensionsChanged(Article article, ArticleInput input) {
        var d = article.getDimensions();
        return d.getLongueurMm() != input.lengthMm() || d.getLargeurMm() != input.widthMm()
                || d.getHauteurMm() != input.heightMm() || article.getPoidsG() != input.weightG();
    }
}
