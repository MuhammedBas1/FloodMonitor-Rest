package com.example.floodmonitor.security;

import com.example.floodmonitor.model.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * Liefert einheitliche 401- und 403-Fehlerantworten in JSON oder XML (je nach Accept-Header).
 */
@Component
public class RestSecurityExceptionHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final XmlMapper xmlMapper;

    public RestSecurityExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.xmlMapper = new XmlMapper();
        this.xmlMapper.registerModule(new JavaTimeModule());
        this.xmlMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        writeError(request, response, HttpStatus.UNAUTHORIZED,
                "Authentifizierung erforderlich. Bitte melden Sie sich mit gueltigen Zugangsdaten (Bearer Token oder Basic Auth) an.");
    }

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        writeError(request, response, HttpStatus.FORBIDDEN,
                "Zugriff verweigert. Ihre Rolle besitzt nicht die erforderliche Berechtigung fuer diese Ressource.");
    }

    private void writeError(HttpServletRequest request,
                            HttpServletResponse response,
                            HttpStatus status,
                            String message) throws IOException {
        ErrorResponse error = new ErrorResponse(
                LocalDateTime.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI()
        );

        String accept = request.getHeader("Accept");
        boolean wantsXml = accept != null
                && accept.toLowerCase().contains(MediaType.APPLICATION_XML_VALUE)
                && !accept.toLowerCase().contains(MediaType.APPLICATION_JSON_VALUE);

        response.setStatus(status.value());
        response.setCharacterEncoding("UTF-8");
        if (wantsXml) {
            response.setContentType(MediaType.APPLICATION_XML_VALUE);
            response.getWriter().write(xmlMapper.writeValueAsString(error));
        } else {
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(objectMapper.writeValueAsString(error));
        }
    }
}
