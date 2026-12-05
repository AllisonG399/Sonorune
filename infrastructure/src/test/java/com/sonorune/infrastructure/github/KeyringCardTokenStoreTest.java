package com.sonorune.infrastructure.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardTokenStoreException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Uses an in-memory stand-in for the system's keyring: never the real Credential Manager. */
class KeyringCardTokenStoreTest {

    private static final String TOKEN = "github_pat_11AAAAAAA0abcdefghijklmn_0123456789ABCDEFGHIJ";

    private final FakeKeyring keyring = new FakeKeyring();
    private final KeyringCardTokenStore store =
            new KeyringCardTokenStore(
                    keyring, KeyringCardTokenStore.SERVICE, KeyringCardTokenStore.ACCOUNT);

    @Test
    void hasNoTokenAtFirst() {
        assertThat(store.load()).isEmpty();
    }

    @Test
    void savesAndLoadsTheToken() {
        store.save(CardToken.of(TOKEN));

        assertThat(store.load()).contains(CardToken.of(TOKEN));
        assertThat(keyring.entries).containsEntry("Sonorune|GitHub card token", TOKEN);
    }

    @Test
    void replacesAnOlderToken() {
        store.save(CardToken.of("ghp_0123456789abcdefghijklmnopqrstuvwxyz"));

        store.save(CardToken.of(TOKEN));

        assertThat(store.load()).contains(CardToken.of(TOKEN));
        assertThat(keyring.entries).hasSize(1);
    }

    @Test
    void removesTheToken() {
        store.save(CardToken.of(TOKEN));

        store.remove();

        assertThat(store.load()).isEmpty();
        assertThat(keyring.entries).isEmpty();
    }

    @Test
    void removingWhenNoneIsSavedIsHarmless() {
        store.remove();

        assertThat(store.load()).isEmpty();
    }

    @Test
    void treatsAnInvalidStoredValueAsNotSet() {
        keyring.entries.put("Sonorune|GitHub card token", "not a token");

        assertThat(store.load()).isEmpty();
    }

    @Test
    void reportsFailuresWithoutTheTokenOrTheNativeMessage() {
        keyring.failWith = new IllegalStateException("native error mentioning " + TOKEN);

        assertThatThrownBy(() -> store.save(CardToken.of(TOKEN)))
                .isInstanceOf(CardTokenStoreException.class)
                .hasMessageContaining("Couldn't save the GitHub token")
                .hasMessageNotContaining(TOKEN)
                .hasNoCause(); // the native message can't travel along
        assertThatThrownBy(store::load)
                .isInstanceOf(CardTokenStoreException.class)
                .hasMessageNotContaining(TOKEN);
        assertThatThrownBy(store::remove)
                .isInstanceOf(CardTokenStoreException.class)
                .hasMessageNotContaining(TOKEN);
    }

    @Test
    void usesAClearEntryName() {
        assertThat(KeyringCardTokenStore.SERVICE + "|" + KeyringCardTokenStore.ACCOUNT)
                .isEqualTo("Sonorune|GitHub card token");
    }

    /** Stores entries under "service|account", like java-keyring does on Windows. */
    private static final class FakeKeyring implements KeyringCardTokenStore.SecretBackend {
        final Map<String, String> entries = new HashMap<>();
        RuntimeException failWith;

        @Override
        public Optional<String> read(String service, String account) {
            failIfAsked();
            return Optional.ofNullable(entries.get(service + "|" + account));
        }

        @Override
        public void write(String service, String account, String secret) {
            failIfAsked();
            entries.put(service + "|" + account, secret);
        }

        @Override
        public void delete(String service, String account) {
            failIfAsked();
            entries.remove(service + "|" + account);
        }

        private void failIfAsked() {
            if (failWith != null) {
                throw failWith;
            }
        }
    }
}
