package com.boxmanager.config;

import com.boxmanager.controller.web.WebPage;
import com.boxmanager.dto.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

import java.time.LocalDateTime;

/**
 * Two security setups:
 * <ol>
 *   <li><b>/api/**</b> (Postman, Swagger): stateless, no CSRF. A request may send HTTP Basic
 *       credentials or the X-User-Id header; the services decide what the user may do.</li>
 *   <li><b>Everything else</b> (web pages): form login with a session and CSRF protection. Each page
 *       is limited to the roles listed in {@link WebPage}; a forbidden page shows the 403 page.</li>
 * </ol>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurity(HttpSecurity http, ObjectMapper objectMapper) throws Exception {
        AuthenticationEntryPoint jsonUnauthorized = (request, response, ex) -> {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("WWW-Authenticate", "Basic realm=\"BoxManager\"");
            objectMapper.writeValue(response.getOutputStream(), new ErrorResponse(LocalDateTime.now(),
                    HttpStatus.UNAUTHORIZED.value(), HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                    "Invalid username or password", request.getRequestURI(), null));
        };
        http.securityMatcher("/api/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Who may do what is checked by the services (they throw UnauthorizedActionException → 403).
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .httpBasic(basic -> basic.authenticationEntryPoint(jsonUnauthorized))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(jsonUnauthorized));
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain webSecurity(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                            .requestMatchers("/login", "/register", "/terms", "/forgot-password", "/reset-password", "/access-denied", "/error",
                                    "/css/**", "/images/**", "/webjars/**", "/favicon.ico",
                                    "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll();
                    for (WebPage page : WebPage.values()) {
                        auth.requestMatchers(page.getPath(), page.getPath() + "/**").hasAnyRole(page.roleNames());
                    }
                    auth.anyRequest().authenticated();
                })
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/dashboard", true)
                        .permitAll())
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll())
                .exceptionHandling(errors -> errors.accessDeniedPage("/access-denied"));
        return http.build();
    }
}
