package com.example.floodmonitor.util;

import com.example.floodmonitor.exception.BadRequestException;
import com.example.floodmonitor.model.SortDirection;
import com.example.floodmonitor.model.WarningLevel;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public final class RequestUtils {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 1000;

    private RequestUtils() {}

    public static WarningLevel parseWarningLevel(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return WarningLevel.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(
                    "Ungültige Warnstufe: '" + value + "'. Erlaubt: NORMAL, WARNING, CRITICAL, UNKNOWN");
        }
    }

    public static SortDirection parseSortDirection(String value, SortDirection defaultDirection) {
        if (value == null || value.isBlank()) {
            return defaultDirection;
        }
        String normalized = value.trim().toUpperCase();
        if ("ASC".equals(normalized)) {
            return SortDirection.ASC;
        }
        if ("DESC".equals(normalized)) {
            return SortDirection.DESC;
        }
        throw new BadRequestException(
                "Ungültige Sortierrichtung: '" + value + "'. Erlaubt: asc, desc");
    }

    public static int resolvePage(Integer page) {
        if (page == null) {
            return DEFAULT_PAGE;
        }
        if (page < 0) {
            throw new BadRequestException("Parameter 'page' muss größer oder gleich 0 sein.");
        }
        return page;
    }

    public static int resolveSize(Integer size, Integer limit) {
        validatePositiveBounded(size, "size");
        validatePositiveBounded(limit, "limit");
        if (size != null && limit != null && !size.equals(limit)) {
            throw new BadRequestException(
                    "Parameter 'size' (" + size + ") und 'limit' (" + limit + ") dürfen sich nicht widersprechen.");
        }
        if (size != null) {
            return size;
        }
        if (limit != null) {
            return limit;
        }
        return DEFAULT_SIZE;
    }

    private static void validatePositiveBounded(Integer value, String name) {
        if (value == null) {
            return;
        }
        if (value <= 0) {
            throw new BadRequestException("Parameter '" + name + "' muss größer als 0 sein.");
        }
        if (value > MAX_SIZE) {
            throw new BadRequestException(
                    "Parameter '" + name + "' darf maximal " + MAX_SIZE + " betragen. Angegeben: " + value);
        }
    }

    public static <T> List<T> slicePage(List<T> items, int page, int size) {
        int fromIndex = page * size;
        if (fromIndex < 0 || fromIndex >= items.size()) {
            return Collections.emptyList();
        }
        int toIndex = Math.min(fromIndex + size, items.size());
        return items.subList(fromIndex, toIndex);
    }

    /**
     * Validiert eine Stations-URL gegen erlaubte Schemata (http/https) und erlaubte Hosts (SSRF-Schutz).
     */
    public static String validateStationUrl(String url, Set<String> allowedHosts) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                throw new BadRequestException("Ungültiges URL-Schema für stationUrl. Erlaubt: http, https");
            }
            if (host == null || host.isBlank()) {
                throw new BadRequestException("Ungültige stationUrl: Host fehlt.");
            }
            boolean hostAllowed = allowedHosts.stream().anyMatch(h -> h.equalsIgnoreCase(host));
            if (!hostAllowed) {
                throw new BadRequestException(
                        "Host '" + host + "' ist für stationUrl nicht freigegeben (Allowlist).");
            }
            String normalized = uri.toString();
            return normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
        } catch (URISyntaxException e) {
            throw new BadRequestException("Ungültige URL-Syntax für stationUrl.");
        }
    }
}