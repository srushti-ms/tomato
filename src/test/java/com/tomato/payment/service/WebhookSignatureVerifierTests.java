package com.tomato.payment.service;

import com.tomato.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.assertj.core.api.Assertions.*;

class WebhookSignatureVerifierTests {
    static String sign(String secret, String timestamp, byte[] body) throws Exception {
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(mac.doFinal(body));
    }
    @Test void verifiesExactBytes() throws Exception {
        String secret=java.util.UUID.randomUUID().toString();
        var verifier=new WebhookSignatureVerifier(secret);
        byte[] body="{ \"id\": \"evt\" }".getBytes(StandardCharsets.UTF_8);
        String signature=sign(secret,"1234567890",body);
        assertThatCode(() -> verifier.verify(signature,body)).doesNotThrowAnyException();
        assertThatThrownBy(() -> verifier.verify(signature,"{\"id\":\"evt\"}".getBytes(StandardCharsets.UTF_8)))
            .isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }
    @Test void rejectsMissingMalformedAndInvalidSignatures() {
        var verifier=new WebhookSignatureVerifier("test-only");
        for (String header : new String[]{null,"","t=1","t=1,v1=xyz","t=no,v1="+"0".repeat(64),"t=1,v1="+"0".repeat(64)})
            assertThatThrownBy(() -> verifier.verify(header,new byte[0]))
                .isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }
}
