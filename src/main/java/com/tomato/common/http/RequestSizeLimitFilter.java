package com.tomato.common.http;

import com.tomato.common.exception.ApiException;
import com.tomato.config.HttpLimitProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects oversized request bodies for configured endpoints before any parsing or buffering
 * happens. The declared Content-Length is checked first so oversized requests are refused
 * without reading the body; the request is additionally wrapped with a counting stream so
 * chunked uploads or understated lengths cannot bypass the cap during streaming. Bodies are
 * never consumed or altered here, which keeps raw-body webhook signature verification exact.
 */
public class RequestSizeLimitFilter extends OncePerRequestFilter {
    private final HttpLimitProperties limits;
    private final HttpLimitErrorWriter errors;

    public RequestSizeLimitFilter(HttpLimitProperties limits, HttpLimitErrorWriter errors) {
        this.limits = limits;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Integer max = "POST".equals(request.getMethod()) ? limits.bodyLimit(request.getRequestURI()) : null;
        if (max == null) {
            chain.doFilter(request, response);
            return;
        }
        if (request.getContentLengthLong() > max) {
            errors.write(request, response, 413, "Request body is too large", null);
            return;
        }
        chain.doFilter(new LimitedBodyRequest(request, max), response);
    }

    /** Aborts streaming bodies that exceed the configured cap. */
    static final class LimitedBodyRequest extends HttpServletRequestWrapper {
        private final int max;

        LimitedBodyRequest(HttpServletRequest request, int max) {
            super(request);
            this.max = max;
        }

        @Override
        public ServletInputStream getInputStream() {
            try {
                return new LimitedServletInputStream(super.getInputStream(), max);
            } catch (java.io.IOException unavailable) {
                throw new IllegalStateException("Request body is unavailable", unavailable);
            }
        }
    }

    static final class LimitedServletInputStream extends ServletInputStream {
        private final InputStream source;
        private long remaining;
        private boolean finished;

        LimitedServletInputStream(InputStream source, int max) {
            this.source = source;
            this.remaining = max;
        }

        @Override
        public int read() throws IOException {
            if (remaining == 0) throw ApiException.payloadTooLarge("Request body is too large");
            int value = source.read();
            if (value == -1) finished = true;
            else remaining--;
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (remaining == 0) throw ApiException.payloadTooLarge("Request body is too large");
            int chunk = (int) Math.min(length, remaining);
            int read = source.read(buffer, offset, chunk);
            if (read == -1) finished = true;
            else remaining -= read;
            return read;
        }

        @Override public boolean isFinished() { return finished; }
        @Override public boolean isReady() { return true; }
        @Override public void setReadListener(ReadListener listener) {
            throw new UnsupportedOperationException();
        }
    }
}
