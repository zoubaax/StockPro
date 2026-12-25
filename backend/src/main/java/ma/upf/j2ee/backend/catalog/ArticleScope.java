package ma.upf.j2ee.backend.catalog;

import jakarta.ejb.EJB;
import jakarta.enterprise.context.Dependent;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.domain.Article;
import ma.upf.j2ee.backend.security.*;

@Dependent
class ArticleScope {
    @EJB
    private AccessService access;
    @PersistenceContext
    private EntityManager em;

    Article owned(long id) {
        var article = em.find(Article.class, id);
        if (article == null) throw new AccessDenied();
        var caller = access.current();
        if (!caller.roles().contains("ADMIN")) access.requireClient(article.getClient().getId());
        return article;
    }
}
