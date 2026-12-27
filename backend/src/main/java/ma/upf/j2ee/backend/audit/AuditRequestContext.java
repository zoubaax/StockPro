package ma.upf.j2ee.backend.audit;

final class AuditRequestContext {
    private static final ThreadLocal<String> IP = new ThreadLocal<>();
    private AuditRequestContext() {}
    static void setIp(String ip) { IP.set(ip); }
    static String ip() { return IP.get() == null ? "unknown" : IP.get(); }
    static void clear() { IP.remove(); }
}
