package com.renaissancestreet.security;

import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.account.StreetUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Turns away uploads we will not accept before their body is read. It must run ahead of the CSRF
 * check: looking for the CSRF token in a multipart form makes the server save the whole upload to
 * disk, which would otherwise happen for anyone, signed in or not.
 */
class UploadGate extends OncePerRequestFilter {

    private final AccountRepository accounts;
    private final long maxBytes;

    UploadGate(AccountRepository accounts, long maxBytes) {
        this.accounts = accounts;
        this.maxBytes = maxBytes;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String type = request.getContentType();
        return type == null || !type.regionMatches(true, 0, "multipart/", 0, "multipart/".length());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof StreetUser user)
                || !accounts.isArtist(user.account().id())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        } else if (request.getContentLengthLong() > maxBytes) {
            response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        } else {
            chain.doFilter(request, response);
        }
    }
}
