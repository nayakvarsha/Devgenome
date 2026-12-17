package com.devgenome.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

import java.util.Arrays;

/** Only GitHub usernames listed in RECRUITERS may use /api/recruiter/**. An empty list allows nobody. */
@Configuration
@EnableScheduling
public class RecruiterAccessConfig implements WebMvcConfigurer {

    @Value("${devgenome.recruiters:}") private String recruiters;
    @Value("${devgenome.admins:}") private String admins;

    private final com.devgenome.repository.RecruiterAccessRepository requests;

    public RecruiterAccessConfig(com.devgenome.repository.RecruiterAccessRepository requests) {
        this.requests = requests;
    }

    public boolean isAdmin(String login) {
        return listed(admins, login);
    }

    /** Listed in RECRUITERS ("*" opens it to everyone), an admin, or approved by an admin. */
    public boolean isRecruiter(String login) {
        return listed(recruiters, "*") || listed(recruiters, login) || isAdmin(login)
                || requests.findByLoginIgnoreCase(login).map(r -> "APPROVED".equals(r.status)).orElse(false);
    }

    private static boolean listed(String list, String login) {
        return Arrays.stream(list.split(",")).anyMatch(r -> r.trim().equalsIgnoreCase(login));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(jakarta.servlet.http.HttpServletRequest request,
                                     jakarta.servlet.http.HttpServletResponse response, Object handler) throws java.io.IOException {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                String login = auth != null && auth.getPrincipal() instanceof OAuth2User u ? u.getAttribute("login") : null;
                if (login != null && isRecruiter(login)) return true;
                response.sendError(403);
                return false;
            }
        }).addPathPatterns("/api/recruiter/**");
    }
}
