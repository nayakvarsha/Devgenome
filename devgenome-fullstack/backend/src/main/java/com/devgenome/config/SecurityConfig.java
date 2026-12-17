package com.devgenome.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    private final OAuth2SuccessHandler oAuth2SuccessHandler;

    public SecurityConfig(OAuth2SuccessHandler oAuth2SuccessHandler) {
        this.oAuth2SuccessHandler = oAuth2SuccessHandler;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/login/**", "/oauth2/**", "/api/webhooks/**", "/api/auth/me", "/error").permitAll()
                // Link analysis: paste a public GitHub URL, no login needed. Returns DTOs only.
                .requestMatchers("/api/public/**").permitAll()
                // SockJS/STOMP handshake, so guests get live progress for a link analysis.
                // Topics only carry short status strings ("Cloning repository...").
                // Remove this line if you'd rather guests rely on polling alone.
                .requestMatchers("/ws/**").permitAll()
                .anyRequest().authenticated()
            )
            .oauth2Login(oauth2 -> oauth2
                .successHandler(oAuth2SuccessHandler)
            )
            // Webhooks come from GitHub, not a browser session — disable CSRF for that path.
            // The rest still uses session-cookie CSRF protection by default.
            // This is a single-page app calling JSON APIs with session-cookie auth,
            // not a server-rendered app with CSRF-token forms — so we exempt the
            // whole API surface from CSRF rather than wiring token exchange for
            // every POST call the frontend makes.
            .logout(logout -> logout
                    .logoutUrl("/api/logout")
                    .logoutSuccessHandler(new org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler()))
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"));

        return http.build();
    }

    /**
     * Allows the Vite dev server (localhost:5173) to call the API and
     * carry the session cookie set during OAuth2 login (withCredentials
     * on the frontend's axios client requires this).
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("http://localhost:5173"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
