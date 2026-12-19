package com.ringwatch.ingestion.utils;

import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.ingestion.exception.PayloadTooLargeException;
import com.ringwatch.ingestion.response.ApiErrorResponse;
import com.ringwatch.ingestion.service.RateLimiterService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Enforces ingestion rate limits (429) and strict request payload size caps (413)
 * on {@code /v1/events} before JSON deserialization (spec §6.1, §12).
 */
public class PayloadGuardFilter extends OncePerRequestFilter {

    private final int maxPayloadBytes;
    private final RateLimiterService rateLimiterService;

    public PayloadGuardFilter(int maxPayloadBytes, RateLimiterService rateLimiterService) {
        this.maxPayloadBytes = maxPayloadBytes;
        this.rateLimiterService = rateLimiterService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String corrId = CorrelationIdUtils.resolve(request);
        response.setHeader(CorrelationIdUtils.HEADER_NAME, corrId);

        String clientKey = request.getRemoteAddr() != null ? request.getRemoteAddr() : "default";
        if (!rateLimiterService.tryAcquire(clientKey)) {
            response.setHeader("Retry-After", "1");
            writeError(response, HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMIT_EXCEEDED", "Ingestion rate limit exceeded", corrId);
            return;
        }

        long contentLength = request.getContentLengthLong();
        if (contentLength > maxPayloadBytes) {
            writeError(response, HttpStatus.PAYLOAD_TOO_LARGE,
                    "PAYLOAD_TOO_LARGE",
                    "Payload exceeds maximum allowed size of " + maxPayloadBytes + " bytes",
                    corrId);
            return;
        }

        try {
            filterChain.doFilter(new BoundedBodyRequestWrapper(request, maxPayloadBytes), response);
        } catch (ServletException se) {
            if (hasCause(se, PayloadTooLargeException.class)) {
                writeError(response, HttpStatus.PAYLOAD_TOO_LARGE,
                        "PAYLOAD_TOO_LARGE",
                        "Payload exceeds maximum allowed size of " + maxPayloadBytes + " bytes",
                        corrId);
                return;
            }
            throw se;
        } catch (PayloadTooLargeException ptle) {
            writeError(response, HttpStatus.PAYLOAD_TOO_LARGE,
                    "PAYLOAD_TOO_LARGE",
                    "Payload exceeds maximum allowed size of " + maxPayloadBytes + " bytes",
                    corrId);
        }
    }

    private static boolean hasCause(Throwable t, Class<? extends Throwable> target) {
        Throwable curr = t;
        while (curr != null) {
            if (target.isInstance(curr)) {
                return true;
            }
            curr = curr.getCause();
        }
        return false;
    }

    private static void writeError(
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String message,
            String corrId
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse body = new ApiErrorResponse(code, message, corrId, Instant.now(), List.of());
        ContractsJson.mapper().writeValue(response.getOutputStream(), body);
    }

    private static final class BoundedBodyRequestWrapper extends HttpServletRequestWrapper {

        private final int maxBytes;

        BoundedBodyRequestWrapper(HttpServletRequest request, int maxBytes) {
            super(request);
            this.maxBytes = maxBytes;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            ServletInputStream delegate = super.getInputStream();
            return new ServletInputStream() {
                private long bytesRead = 0L;

                @Override
                public int read() throws IOException {
                    int b = delegate.read();
                    if (b != -1 && ++bytesRead > maxBytes) {
                        throw new PayloadTooLargeException("Request body exceeded " + maxBytes + " bytes");
                    }
                    return b;
                }

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    int n = delegate.read(b, off, len);
                    if (n > 0) {
                        bytesRead += n;
                        if (bytesRead > maxBytes) {
                            throw new PayloadTooLargeException("Request body exceeded " + maxBytes + " bytes");
                        }
                    }
                    return n;
                }

                @Override
                public boolean isFinished() {
                    return delegate.isFinished();
                }

                @Override
                public boolean isReady() {
                    return delegate.isReady();
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    delegate.setReadListener(readListener);
                }
            };
        }
    }
}

