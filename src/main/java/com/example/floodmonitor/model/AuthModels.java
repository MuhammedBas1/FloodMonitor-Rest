package com.example.floodmonitor.model;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

public final class AuthModels {

    private AuthModels() {}

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginRequest {
        private String username;
        private String password;
    }

    @JacksonXmlRootElement(localName = "loginResponse")
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginResponse {
        private String token;
        private String tokenType;
        private long expiresInSeconds;
        private String username;
        private String role;
    }

    @JacksonXmlRootElement(localName = "authStatus")
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AuthStatusResponse {
        private boolean bootstrapRequired;
        private String adminUsername;
        private String viewerUsername;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BootstrapRequest {
        private String adminPassword;
        private String viewerPassword;
    }

    @JacksonXmlRootElement(localName = "userInfo")
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserInfoResponse {
        private String username;
        private String role;
    }
}
