package com.example.floodmonitor.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "floodmonitor.security")
@Data
public class SecurityProperties {
    private String viewerUsername = "viewer";
    private String viewerPassword = "";
    private String adminUsername = "admin";
    private String adminPassword = "";
    private String jwtSecret = "";
    private long jwtExpirationSeconds = 3600;
    private String stationToken = "";
}
