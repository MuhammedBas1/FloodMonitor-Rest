package com.example.floodmonitor.security;

public enum Role {
    VIEWER,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}
