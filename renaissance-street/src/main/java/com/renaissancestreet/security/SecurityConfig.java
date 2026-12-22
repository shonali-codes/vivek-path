package com.renaissancestreet.security;

import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.account.StreetUser;
import com.renaissancestreet.account.StreetUserService;
import java.util.function.LongPredicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.unit.DataSize;

@Configuration
class SecurityConfig {

    private static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'", "object-src 'none'", "base-uri 'none'",
            "form-action 'self'", "frame-ancestors 'none'");
    /** Only reviewers' pages may embed Bunny's player; the public never sees it. */
    private static final String REVIEW_CONTENT_SECURITY_POLICY =
            CONTENT_SECURITY_POLICY + "; frame-src https://iframe.mediadelivery.net";

    @Bean
    SecurityFilterChain web(HttpSecurity http, StreetUserService users, AccountRepository accounts,
                            @Value("${spring.servlet.multipart.max-request-size}") DataSize maxUpload)
            throws Exception {
        var reviews = PathPatternRequestMatcher.withDefaults().matcher("/admin/reviews/**");
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/", "/error", "/actuator/health", "/css/**", "/img/**", "/js/**").permitAll()
                        .requestMatchers("/studio/**").access(accountThat(accounts::isArtist))
                        .requestMatchers("/admin/**").access(accountThat(accounts::isAdmin))
                        .anyRequest().authenticated())
                .oauth2Login(login -> login
                        .loginPage("/")
                        .defaultSuccessUrl("/home", true)
                        .failureUrl("/?signin=failed")
                        .authorizedClientRepository(new NoStoredTokens())
                        .userInfoEndpoint(info -> info.oidcUserService(users)))
                .logout(logout -> logout.logoutSuccessUrl("/"))
                .addFilterBefore(new UploadGate(accounts, maxUpload.toBytes()), CsrfFilter.class)
                .exceptionHandling(errors -> errors.accessDeniedHandler(studioIsForArtists()))
                // Sign-in always lands on the two entrances, so there is no request to remember.
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .headers(headers -> headers
                        .addHeaderWriter((request, response) -> response.setHeader("Content-Security-Policy",
                                reviews.matches(request) ? REVIEW_CONTENT_SECURITY_POLICY : CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
                .build();
    }

    /** Looked up on every request, so gaining or losing a role takes effect at once. */
    private static AuthorizationManager<RequestAuthorizationContext> accountThat(LongPredicate hasRole) {
        return (authentication, context) -> new AuthorizationDecision(
                authentication.get() != null
                        && authentication.get().getPrincipal() instanceof StreetUser user
                        && hasRole.test(user.account().id()));
    }

    /** Someone who is not an artist goes back to the entrances, where they can become one. */
    private static AccessDeniedHandler studioIsForArtists() {
        var studio = PathPatternRequestMatcher.withDefaults().matcher("/studio/**");
        var forbidden = new AccessDeniedHandlerImpl();
        return (request, response, denied) -> {
            if (studio.matches(request) && !(denied instanceof CsrfException)) {
                response.sendRedirect(request.getContextPath() + "/home");
            } else {
                forbidden.handle(request, response, denied);
            }
        };
    }
}
