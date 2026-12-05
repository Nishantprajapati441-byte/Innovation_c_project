package com.carejourney.filter;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory Servlet Filter that rate-limits POST /quote submissions
 * to 5 requests per hour per client IP address.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RateLimitFilter implements Filter {

    public static final int MAX_REQUESTS_PER_HOUR = 5;
    private static final long WINDOW_MILLIS = 3_600_000L;

    private final Map<String, Deque<Long>> requestLog = new ConcurrentHashMap<>();

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        if (request instanceof HttpServletRequest httpReq
                && response instanceof HttpServletResponse httpResp
                && "POST".equalsIgnoreCase(httpReq.getMethod())
                && "/quote".equals(httpReq.getRequestURI())) {

            String clientIp = httpReq.getRemoteAddr();
            if (isRateLimited(clientIp)) {
                httpResp.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                httpResp.setContentType("text/html;charset=UTF-8");
                httpResp.getWriter().write(
                        "<html><body style='font-family:sans-serif;padding:2rem;color:#172554;background:#F8FAFC;'>" +
                        "<h1>Too Many Quote Requests</h1>" +
                        "<p>You have reached the limit of 5 quote submissions per hour. Please try again later or reach us on WhatsApp.</p>" +
                        "<a href='/quote'>Back to Quote Form</a></body></html>"
                );
                return;
            }
        }

        chain.doFilter(request, response);
    }

    public boolean isRateLimited(String clientIp) {
        String key = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        long now = Instant.now().toEpochMilli();
        if (requestLog.size() > 1024) {
            pruneExpiredBuckets(now);
        }
        Deque<Long> timestamps = requestLog.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > WINDOW_MILLIS) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_REQUESTS_PER_HOUR) {
                return true;
            }
            timestamps.addLast(now);
            return false;
        }
    }

    private void pruneExpiredBuckets(long now) {
        requestLog.entrySet().removeIf(entry -> {
            Deque<Long> dq = entry.getValue();
            synchronized (dq) {
                while (!dq.isEmpty() && now - dq.peekFirst() > WINDOW_MILLIS) {
                    dq.pollFirst();
                }
                return dq.isEmpty();
            }
        });
    }

    public void clearAll() {
        requestLog.clear();
    }
}
