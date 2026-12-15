package com.example.floodmonitor.security;

import com.example.floodmonitor.exception.BadRequestException;
import com.example.floodmonitor.exception.ConflictException;
import jakarta.annotation.PostConstruct;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Verwaltet Benutzerkonten fuer die Rollen VIEWER und ADMIN mit BCrypt-Hashes.
 * Passwoerter werden aus Umgebungsvariablen geladen oder beim Erststart einmalig ueber Bootstrap gesetzt.
 */
@Service
public class UserAccountStore implements UserDetailsService {

    private final SecurityProperties properties;
    private final PasswordEncoder passwordEncoder;
    private final Map<String, UserRecord> accounts = new ConcurrentHashMap<>();
    private final AtomicBoolean configured = new AtomicBoolean(false);

    public UserAccountStore(SecurityProperties properties, PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.passwordEncoder = passwordEncoder;
    }

    @PostConstruct
    public void init() {
        boolean hasAdmin = isPresent(properties.getAdminPassword());
        boolean hasViewer = isPresent(properties.getViewerPassword());

        if (hasAdmin) {
            register(properties.getAdminUsername(), properties.getAdminPassword(), Role.ADMIN);
            configured.set(true);
        }
        if (hasViewer) {
            register(properties.getViewerUsername(), properties.getViewerPassword(), Role.VIEWER);
        }
    }

    public boolean isBootstrapRequired() {
        return !configured.get();
    }

    public String getAdminUsername() {
        return sanitizeUsername(properties.getAdminUsername(), "admin");
    }

    public String getViewerUsername() {
        return sanitizeUsername(properties.getViewerUsername(), "viewer");
    }

    /**
     * Einmalige Ersteinrichtung, falls keine Umgebungsvariablen fuer Zugangsdaten gesetzt wurden.
     * Sperrt sich nach erfolgreicher Ausfuehrung dauerhaft.
     */
    public synchronized void bootstrap(String adminPassword, String viewerPassword) {
        if (configured.get()) {
            throw new ConflictException("Benutzerkonten wurden bereits eingerichtet.");
        }
        validatePassword(adminPassword, "adminPassword");
        validatePassword(viewerPassword, "viewerPassword");

        register(getAdminUsername(), adminPassword, Role.ADMIN);
        register(getViewerUsername(), viewerPassword, Role.VIEWER);
        configured.set(true);
    }

    public Optional<UserRecord> authenticate(String username, String rawPassword) {
        if (username == null || rawPassword == null) {
            return Optional.empty();
        }
        UserRecord record = accounts.get(username.trim().toLowerCase());
        if (record == null) {
            return Optional.empty();
        }
        if (!passwordEncoder.matches(rawPassword, record.passwordHash())) {
            return Optional.empty();
        }
        return Optional.of(record);
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username == null) {
            throw new UsernameNotFoundException("Benutzername fehlt");
        }
        UserRecord record = accounts.get(username.trim().toLowerCase());
        if (record == null) {
            throw new UsernameNotFoundException("Benutzer nicht gefunden");
        }
        return new User(
                record.username(),
                record.passwordHash(),
                List.of(new SimpleGrantedAuthority(record.role().authority()))
        );
    }

    private void register(String username, String rawPassword, Role role) {
        String normalized = sanitizeUsername(username, role.name().toLowerCase());
        String hash = passwordEncoder.encode(rawPassword);
        accounts.put(normalized.toLowerCase(), new UserRecord(normalized, hash, role));
    }

    private void validatePassword(String password, String fieldName) {
        if (password == null || password.length() < 8) {
            throw new BadRequestException("Parameter '" + fieldName + "' muss mindestens 8 Zeichen lang sein.");
        }
    }

    private boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }

    private String sanitizeUsername(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    public record UserRecord(String username, String passwordHash, Role role) {}
}
