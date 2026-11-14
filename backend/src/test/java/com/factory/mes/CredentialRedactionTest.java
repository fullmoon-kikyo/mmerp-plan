package com.factory.mes;

import com.factory.mes.technical.dto.TechnicalDtos;
import com.factory.mes.platform.web.ApiResponse;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CredentialRedactionTest {
    @Test void diagnosticRepresentationsDoNotExposeCredentials() {
        assertThat(new TechnicalDtos.Login("validator","test-password-marker").toString()).doesNotContain("test-password-marker");
        assertThat(ApiResponse.ok(new TechnicalDtos.Token("test-token-marker")).toString()).doesNotContain("test-token-marker");
    }
}
