package com.relayai.security.webhook;

import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiAuthentication extends OncePerRequestFilter {
    private static final Set<String> PAGES = Set.of("/", "/index.html", "/workflows.html", "/runs.html", "/approvals.html");
    private final String token;
    private final Json json;

    public ApiAuthentication(@Value("${relay.token}") String token, Json json) {
        this.token = token;
        this.json = json;
    }

    public static boolean matches(String expected, String supplied) {
        return expected != null && !expected.isBlank() && supplied != null &&
            MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean publicAsset = "GET".equals(request.getMethod()) && (PAGES.contains(path) || path.matches("/(css|js)/[a-z]+[.](css|js)"));
        boolean webhook = "POST".equals(request.getMethod()) && path.matches("/hooks/[A-Za-z0-9_-]+");
        if (!publicAsset && !webhook &&
                (token.isBlank() || !matches("Bearer " + token, request.getHeader("Authorization")))) {
            response.setStatus(401);
            response.setContentType("application/json");
            json.mapper().writeValue(response.getOutputStream(),
                new ApiError(401, "unauthorized", "A valid Relay bearer token is required").body());
            return;
        }
        chain.doFilter(request, response);
    }
}
