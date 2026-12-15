package com.example.floodmonitor.controller;

import com.example.floodmonitor.security.AuditLogList;
import com.example.floodmonitor.security.AuditLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin Audit", description = "Sicherheits-Audit-Log administrativer Aenderungen (nur ADMIN)")
public class AdminAuditController {

    private final AuditLogService auditLogService;

    public AdminAuditController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping(value = "/audit", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Letzte sicherheitsrelevante Admin-Aktionen abrufen (nur ADMIN)",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Audit-Log Eintraege"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Nur fuer Rolle ADMIN erlaubt")
            })
    public AuditLogList getAuditLogs() {
        return new AuditLogList(auditLogService.getEntries());
    }
}
