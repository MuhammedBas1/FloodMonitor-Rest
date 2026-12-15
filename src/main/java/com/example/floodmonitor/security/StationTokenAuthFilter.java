package com.example.floodmonitor.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Authentifiziert interne Anfragen der Zentrale an die Messstations-Prozesse (/station/**)
 * ueber den Shared-Secret-Header X-Station-Token.
 */
@Component
public class StationTokenAuthFilter extends OncePerRequestFilter {

    public static final String STATION_TOKEN_HEADER = "X-Station-Token";

    private final SecurityProperties properties;

    public StationTokenAuthFilter(SecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !uri.startsWith("/station/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String expectedToken = properties.getStationToken();
        String providedToken = request.getHeader(STATION_TOKEN_HEADER);

        boolean authorized;
        if (expectedToken != null && !expectedToken.isBlank()) {
            authorized = providedToken != null && MessageDigest.isEqual(
                    expectedToken.getBytes(StandardCharsets.UTF_8),
                    providedToken.getBytes(StandardCharsets.UTF_8)
            );
        } else {
            // Wenn lokal kein Token konfiguriert ist, nur Loopback-Zugriffe zulassen
            String remoteAddr = request.getRemoteAddr();
            authorized = "127.0.0.1".equals(remoteAddr) || "0:0:0:0:0:0:0:1".equals(remoteAddr) || "::1".equals(remoteAddr);
        }

        if (authorized) {
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    "central-service",
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_CENTRAL"))
            );
            SecurityContextHolder.getContext().setAuthentication(auth);
        }

        filterChain.doFilter(request, response);
    }
}
