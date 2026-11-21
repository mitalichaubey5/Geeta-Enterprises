package com.geeta.enterprises.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.ApiError;
import com.geeta.enterprises.exception.ApiException;
import com.geeta.enterprises.exception.ForbiddenException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.exception.UnauthorizedException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.service.OwnerAuthorizationService;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@Component
public class FirebaseTokenFilter extends OncePerRequestFilter {

    private final FirebaseAdmin firebase;
    private final OwnerAuthorizationService ownerAuthorization;
    private final ObjectMapper objectMapper;

    public FirebaseTokenFilter(FirebaseAdmin firebase, OwnerAuthorizationService ownerAuthorization, ObjectMapper objectMapper) {
        this.firebase = firebase;
        this.ownerAuthorization = ownerAuthorization;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "OPTIONS".equalsIgnoreCase(request.getMethod())
                || !path.startsWith("/api/")
                || path.equals("/api/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            if (!firebase.isAvailable()) {
                throw new ServiceUnavailableException("The API cannot verify sign-in tokens. Check Firebase Admin configuration.");
            }

            String header = request.getHeader("Authorization");
            if (header == null || !header.startsWith("Bearer ")) {
                throw new UnauthorizedException("Sign in is required.");
            }

            String idToken = header.substring("Bearer ".length()).trim();
            if (idToken.isEmpty() || idToken.length() > 10000) {
                throw new UnauthorizedException("A valid sign-in token is required.");
            }

            FirebaseToken token;
            try {
                token = firebase.auth().verifyIdToken(idToken, true);
            } catch (FirebaseAuthException exception) {
                throw new UnauthorizedException("Your sign-in session is invalid or has expired. Please sign in again.");
            }

            AuthenticatedOwner owner = ownerAuthorization.requireOwner(token);
            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    owner,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_OWNER"))
            );
            SecurityContextHolder.getContext().setAuthentication(authentication);
            chain.doFilter(request, response);
        } catch (ApiException exception) {
            SecurityContextHolder.clearContext();
            writeError(request, response, exception);
        } catch (Exception exception) {
            SecurityContextHolder.clearContext();
            writeError(request, response, new ServiceUnavailableException("The server could not verify sign-in.", exception));
        }
    }

    private void writeError(HttpServletRequest request, HttpServletResponse response, ApiException exception) throws IOException {
        HttpStatus status = exception.getStatus();
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader("WWW-Authenticate", "Bearer");
        }
        ApiError body = new ApiError(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                exception.getMessage(),
                request.getRequestURI(),
                null
        );
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
