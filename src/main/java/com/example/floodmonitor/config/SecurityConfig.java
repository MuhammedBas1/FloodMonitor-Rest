package com.example.floodmonitor.config;

import com.example.floodmonitor.security.JwtAuthenticationFilter;
import com.example.floodmonitor.security.RestSecurityExceptionHandler;
import com.example.floodmonitor.security.StationTokenAuthFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final StationTokenAuthFilter stationTokenAuthFilter;
    private final RestSecurityExceptionHandler securityExceptionHandler;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          StationTokenAuthFilter stationTokenAuthFilter,
                          RestSecurityExceptionHandler securityExceptionHandler) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.stationTokenAuthFilter = stationTokenAuthFilter;
        this.securityExceptionHandler = securityExceptionHandler;
    }

    /**
     * Filterkette 1: Interne Endpunkte der Messstations-Prozesse (/station/**).
     * Geschuetzt ueber Shared-Secret-Header X-Station-Token.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain stationSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/station/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(securityExceptionHandler)
                        .accessDeniedHandler(securityExceptionHandler))
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().hasRole("CENTRAL"))
                .addFilterBefore(stationTokenAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Filterkette 2: Zentrale REST-API (/api/v1/**), OpenAPI/Swagger und Webclient.
     * Unterstuetzt zustandslose JWT Bearer Tokens und HTTP Basic Auth.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(securityExceptionHandler)
                        .accessDeniedHandler(securityExceptionHandler))
                .httpBasic(basic -> basic.authenticationEntryPoint(securityExceptionHandler))
                .authorizeHttpRequests(auth -> auth
                        // Oeffentliche Ressourcen: Webclient, OpenAPI/Swagger, Login/Bootstrap
                        .requestMatchers("/", "/index.html", "/favicon.ico", "/error").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/status").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/bootstrap").permitAll()

                        // Admin-exklusive Endpunkte (Schreibzugriffe, Zentrale-Steuerung, Audit-Log)
                        .requestMatchers(HttpMethod.POST, "/api/v1/stations").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/stations/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/stations/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/central/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")

                        // Lesezugriffe fuer VIEWER und ADMIN
                        .requestMatchers(HttpMethod.GET, "/api/v1/**").hasAnyRole("VIEWER", "ADMIN")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
