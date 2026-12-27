package ma.upf.j2ee.backend.catalog;

import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.inject.Inject;
import jakarta.persistence.*;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import ma.upf.j2ee.backend.domain.DocumentArticle;
import ma.upf.j2ee.backend.security.AccessDenied;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.logging.Logger;
import static ma.upf.j2ee.backend.catalog.Catalog.Document;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CLIENT"})
public class DocumentService {
    @Inject
    private ArticleScope scope;
    @PersistenceContext
    private EntityManager em;
    @Resource
    private TransactionSynchronizationRegistry transactions;

    public record Download(Document metadata, byte[] bytes) {}

    public List<Document> list(long article) {
        scope.owned(article);
        return em.createQuery("select d from DocumentArticle d where d.article.id=:id order by d.id desc",
                DocumentArticle.class).setParameter("id", article).getResultList().stream().map(this::dto).toList();
    }

    @RolesAllowed("ADMIN")
    public Document upload(long id, String name, String mime, byte[] bytes) {
        var article = scope.owned(id);
        if (article.getArchiveLe() != null) throw new CatalogException(409, "Article is archived.");
        var document = new DocumentArticle(article, name, DocumentContent.validate(name, mime, bytes), bytes.length);
        Path path = path(document);
        try {
            Files.createDirectories(path.getParent());
            Files.createFile(path);
            transactions.registerInterposedSynchronization(new Synchronization() {
                public void beforeCompletion() {}
                public void afterCompletion(int status) {
                    if (status == Status.STATUS_ROLLEDBACK) {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ex) {
                            Logger.getLogger(DocumentService.class.getName()).warning("Failed to remove rolled-back document");
                        }
                    }
                }
            });
            Files.write(path, bytes, StandardOpenOption.WRITE);
            em.persist(document);
            return dto(document);
        } catch (IOException ex) {
            throw new CatalogException(503, "Document storage unavailable.");
        }
    }

    public Download download(long article, long id) {
        scope.owned(article);
        var document = em.find(DocumentArticle.class, id);
        if (document == null || document.getArticle().getId() != article) throw new AccessDenied();
        try {
            return new Download(dto(document), Files.readAllBytes(path(document)));
        } catch (IOException ex) {
            throw new CatalogException(404, "Document unavailable.");
        }
    }

    private Document dto(DocumentArticle d) {
        return new Document(d.getId(), d.getNomOriginal(), d.getTypeMime(), d.getTailleOctets());
    }

    private Path path(DocumentArticle d) {
        String configured = System.getenv("STOCKPRO_DOCUMENT_DIR");
        Path root = configured == null || configured.isBlank()
                ? Path.of(System.getProperty("user.home"), ".stockpro", "documents") : Path.of(configured);
        return root.resolve(d.getCleStockage().toString());
    }
}
