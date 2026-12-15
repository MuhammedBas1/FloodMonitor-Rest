package com.example.floodmonitor.controller;

import com.example.floodmonitor.exception.BadRequestException;
import com.example.floodmonitor.exception.UnauthorizedException;
import com.example.floodmonitor.model.AuthModels.*;
import com.example.floodmonitor.security.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Anmeldung (JWT), Ersteinrichtung und Benutzerinfo fuer VIEWER & ADMIN")
public class AuthController {

    private final UserAccountStore userAccountStore;
    private final JwtService jwtService;
    private final AuditLogService auditLogService;

    public AuthController(UserAccountStore userAccountStore,
                          JwtService jwtService,
                          AuditLogService auditLogService) {
        this.userAccountStore = userAccountStore;
        this.jwtService = jwtService;
        this.auditLogService = auditLogService;
    }

    @GetMapping(value = "/status", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Prueft, ob eine Ersteinrichtung der Passwoerter erforderlich ist")
    public AuthStatusResponse getStatus() {
        return new AuthStatusResponse(
                userAccountStore.isBootstrapRequired(),
                userAccountStore.getAdminUsername(),
                userAccountStore.getViewerUsername()
        );
    }

    @PostMapping(value = "/bootstrap",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE},
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Einmalige Ersteinrichtung fuer Admin- und Viewer-Passwoerter (nur wenn keine Umgebungsvariablen gesetzt)",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Konten eingerichtet und Admin-Token ausgestellt"),
                    @ApiResponse(responseCode = "400", description = "Passwort zu kurz (mind. 8 Zeichen)"),
                    @ApiResponse(responseCode = "409", description = "Konten bereits eingerichtet")
            })
    public ResponseEntity<LoginResponse> bootstrap(@RequestBody BootstrapRequest request) {
        if (request == null) {
            throw new BadRequestException("Request-Body darf nicht leer sein.");
        }
        userAccountStore.bootstrap(request.getAdminPassword(), request.getViewerPassword());
        String adminUser = userAccountStore.getAdminUsername();
        String token = jwtService.generateToken(adminUser, Role.ADMIN);
        auditLogService.record("BOOTSTRAP_ACCOUNTS", "/api/v1/auth/bootstrap",
                "Initiale Passwoerter fuer ADMIN und VIEWER eingerichtet");
        return ResponseEntity.status(HttpStatus.CREATED).body(
                new LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(), adminUser, Role.ADMIN.name())
        );
    }

    @PostMapping(value = "/login",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE},
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Mit Benutzername und Passwort anmelden und JWT Bearer Token erhalten",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Erfolgreich angemeldet"),
                    @ApiResponse(responseCode = "400", description = "Benutzername oder Passwort fehlt"),
                    @ApiResponse(responseCode = "401", description = "Ungueltige Zugangsdaten")
            })
    public LoginResponse login(@RequestBody LoginRequest request) {
        if (request == null || request.getUsername() == null || request.getUsername().isBlank()
                || request.getPassword() == null || request.getPassword().isBlank()) {
            throw new BadRequestException("Benutzername und Passwort sind erforderlich.");
        }
        UserAccountStore.UserRecord user = userAccountStore.authenticate(request.getUsername(), request.getPassword())
                .orElseThrow(() -> new UnauthorizedException("Ungueltige Zugangsdaten."));

        String token = jwtService.generateToken(user.username(), user.role());
        return new LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(), user.username(), user.role().name());
    }

    @GetMapping(value = "/me", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Aktuell angemeldeten Benutzer und Rolle abrufen",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Benutzerinfo"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert")
            })
    public UserInfoResponse me() {
        return new UserInfoResponse(
                SecurityContextHelper.currentUsername(),
                SecurityContextHelper.currentRole().name()
        );
    }
}
