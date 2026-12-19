package com.ringwatch.cases.service;

import com.ringwatch.cases.request.LoginRequest;
import com.ringwatch.cases.request.RefreshTokenRequest;
import com.ringwatch.cases.response.AnalystProfileResponse;
import com.ringwatch.cases.response.AuthTokenResponse;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;

public interface AuthService {

    void ensureDefaultAnalystsSeeded();

    AuthTokenResponse login(LoginRequest request);

    AuthTokenResponse refresh(RefreshTokenRequest request);

    AnalystProfileResponse getProfile(TokenClaims claims);
}

