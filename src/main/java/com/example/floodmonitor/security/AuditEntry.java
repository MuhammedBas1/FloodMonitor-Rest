package com.example.floodmonitor.security;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@JacksonXmlRootElement(localName = "auditEntry")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class AuditEntry {
    private LocalDateTime timestamp;
    private String actor;
    private String action;
    private String resource;
    private String details;
}
