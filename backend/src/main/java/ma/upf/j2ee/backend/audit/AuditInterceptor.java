package ma.upf.j2ee.backend.audit;

import jakarta.annotation.Resource;
import jakarta.ejb.SessionContext;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.InvocationContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

public class AuditInterceptor {
    @Resource private SessionContext session;
    @PersistenceContext(unitName = "stockpro") private EntityManager em;

    @AroundInvoke
    public Object audit(InvocationContext invocation) throws Exception {
        Object result = invocation.proceed();
        var actor = session.getCallerPrincipal();
        if (actor == null || "anonymous".equalsIgnoreCase(actor.getName())) return result;
        Long entityId = result instanceof Number number && number.longValue() > 0 ? number.longValue() : null;
        for (Object argument : invocation.getParameters()) {
            if (entityId == null && argument instanceof Number number && number.longValue() > 0) {
                entityId = number.longValue();
                break;
            }
        }
        String action = invocation.getMethod().getName();
        String target = invocation.getMethod().getDeclaringClass().getSimpleName();
        em.persist(new AuditEntry(actor.getName(), action, target, entityId, AuditRequestContext.ip()));
        return result;
    }
}
