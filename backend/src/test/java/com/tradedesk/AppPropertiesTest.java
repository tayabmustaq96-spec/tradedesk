package com.tradedesk;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AppPropertiesTest {

    AppProperties withAllowed(String codes) {
        return new AppProperties(false, BigDecimal.ZERO, true, codes);
    }

    @Test
    void emptyListAllowsAnyoneForLocalUse() {
        assertThat(withAllowed("").mayLogInLive("A123")).isTrue();
        assertThat(withAllowed(null).mayLogInLive("A123")).isTrue();
    }

    @Test
    void onlyListedCodesMayLogInIgnoringCaseAndSpaces() {
        AppProperties p = withAllowed(" a123 , B456");
        assertThat(p.mayLogInLive("A123")).isTrue();
        assertThat(p.mayLogInLive("b456")).isTrue();
        assertThat(p.mayLogInLive("C789")).isFalse();
        assertThat(withAllowed("CHANGE_ME").mayLogInLive("A123")).isFalse();
    }
}
