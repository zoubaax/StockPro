package ma.upf.j2ee.backend.security;

import jakarta.ejb.ApplicationException;

@ApplicationException
public class AccessDenied extends RuntimeException {}
