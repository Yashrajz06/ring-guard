package com.ringwatch.cases.utils;

import com.ringwatch.cases.exception.UnauthorizedException;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
import jakarta.servlet.http.HttpServletRequest;

public final class AuthenticatedAnalystContext {

    public static final String ATTR_NAME = "ringwatch.authenticated.analyst";

    public static TokenClaims require(HttpServletRequest request) {
        if (request != null && request.getAttribute(ATTR_NAME) instanceof TokenClaims claims) {
            return claims;
        }
        throw new UnauthorizedException("Authentication required");
    }

    private AuthenticatedAnalystContext() {
    }
}

