package com.ringwatch.cases.controller;

import com.ringwatch.cases.request.LoginRequest;
import com.ringwatch.cases.request.RefreshTokenRequest;
import com.ringwatch.cases.response.AnalystProfileResponse;
import com.ringwatch.cases.response.AuthTokenResponse;
import com.ringwatch.cases.service.AuthService;
import com.ringwatch.cases.utils.AuthenticatedAnalystContext;
import com.ringwatch.cases.utils.CorrelationIdUtils;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Versioned authentication endpoints {@code /v1/auth/*} (spec §10, §12).
 */
@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthTokenResponse> login(
            @Valid @RequestBody LoginRequest body,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(authService.login(body));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthTokenResponse> refresh(
            @Valid @RequestBody RefreshTokenRequest body,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(authService.refresh(body));
    }

    @GetMapping("/me")
    public ResponseEntity<AnalystProfileResponse> me(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        TokenClaims claims = AuthenticatedAnalystContext.require(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(authService.getProfile(claims));
    }
}

