package com.geeta.enterprises.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.geeta.enterprises.dto.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import java.time.Instant;

/**
 * Isolated security chain for the Render free test deployment.
 * Only GET /api/health is reachable; every other route returns a generic 404.
 */
@Configuration
@Profile("render-test")
public class RenderTestSecurityConfig {

    @Bean
    public SecurityFilterChain renderTestSecurityFilterChain(
            HttpSecurity http,
            ObjectMapper objectMapper
    ) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .httpBasic(httpBasic -> httpBasic.disable())
                .formLogin(formLogin -> formLogin.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                writeNotFound(response, objectMapper, request.getRequestURI()))
                        .accessDeniedHandler((request, response, exception) ->
                                writeNotFound(response, objectMapper, request.getRequestURI())));

        return http.build();
    }

    private void writeNotFound(HttpServletResponse response, ObjectMapper objectMapper, String path) throws java.io.IOException {
        HttpStatus status = HttpStatus.NOT_FOUND;
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), new ApiError(
                Instant.now(), status.value(), status.getReasonPhrase(), "Not found.", path, null
        ));
    }
}
