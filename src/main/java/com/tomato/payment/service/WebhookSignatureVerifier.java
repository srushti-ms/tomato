package com.tomato.payment.service;





import com.tomato.payment.service.*;
import com.tomato.payment.repository.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import com.tomato.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class WebhookSignatureVerifier {
    private static final Pattern HEADER=Pattern.compile("t=([0-9]{1,12}),v1=([0-9a-fA-F]{64})");
    private final String secret;
    private final long freshnessSeconds;
    public WebhookSignatureVerifier(@Value("${tomato.payment.webhook-secret:}") String secret,
            @Value("${tomato.payment.webhook-freshness-seconds:300}") long freshnessSeconds) {
        this.secret=secret;
        this.freshnessSeconds=freshnessSeconds;
        if (freshnessSeconds <= 0) throw new IllegalArgumentException("Webhook freshness window must be positive");
    }

    public void verify(String header, byte[] body) {
        if (secret == null || secret.isBlank())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Webhook is not configured");
        var match=HEADER.matcher(header == null ? "" : header);
        if (!match.matches()) throw invalid();
        try {
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((match.group(1) + ".").getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(match.group(2)))) throw invalid();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Webhook signature verification unavailable");
        }
        // Freshness is checked only after the MAC, so unauthenticated callers learn nothing
        // beyond an unspecific rejection. Both replayed timestamps and far-future ones are
        // refused with the same response as any other invalid signature.
        long timestamp=Long.parseLong(match.group(1));
        long drift=Math.abs(java.time.Instant.now().getEpochSecond()-timestamp);
        if (drift > freshnessSeconds) throw invalid();
    }
    private ApiException invalid() { return ApiException.unauthorized("Invalid webhook signature"); }
}
