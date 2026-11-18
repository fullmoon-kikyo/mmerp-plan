package com.factory.mes;

import com.factory.mes.system.domain.PasswordHash;
import com.factory.mes.system.dto.SystemDtos;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SystemPasswordTest {
    @Test void passwordDerivationUsesIndependentSaltsAndRejectsWrongInputs(){
        String first=PasswordHash.encode("public-test-password"),second=PasswordHash.encode("public-test-password");
        assertThat(first).isNotEqualTo(second);
        assertThat(PasswordHash.matches("public-test-password",first)).isTrue();
        assertThat(PasswordHash.matches("different-password",first)).isFalse();
        assertThat(PasswordHash.matches("public-test-password","invalid")).isFalse();
    }
    @Test void systemCredentialDtosNeverPrintValues(){
        assertThat(new SystemDtos.SystemLogin("account","private-input-fixture").toString()).doesNotContain("private-input-fixture");
        assertThat(new SystemDtos.CreateUser("account","name","private-input-fixture",List.of()).toString()).doesNotContain("private-input-fixture");
        assertThat(new SystemDtos.SystemToken("session-input-fixture").toString()).doesNotContain("session-input-fixture");
    }
}
