package com.example.floodmonitor.central;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
@ConfigurationProperties(prefix = "central")
@Data
public class CentralProperties {

    private Polling polling = new Polling();
    private List<String> stations = new ArrayList<>();
    private List<String> allowedStationHosts = new ArrayList<>(List.of("localhost", "127.0.0.1"));

    public Set<String> getAllowedHostsSet() {
        Set<String> hosts = new LinkedHashSet<>();
        if (allowedStationHosts != null) {
            for (String h : allowedStationHosts) {
                if (h != null && !h.isBlank()) {
                    hosts.add(h.trim().toLowerCase());
                }
            }
        }
        if (hosts.isEmpty()) {
            hosts.add("localhost");
            hosts.add("127.0.0.1");
        }
        return hosts;
    }

    @Data
    public static class Polling {
        private boolean enabled = false;
        private long interval = 5000;
    }
}
