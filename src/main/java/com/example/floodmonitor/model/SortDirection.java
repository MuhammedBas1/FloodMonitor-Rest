package com.example.floodmonitor.model;

public enum SortDirection {
    ASC,
    DESC;

    public String toLower() {
        return name().toLowerCase();
    }
}
