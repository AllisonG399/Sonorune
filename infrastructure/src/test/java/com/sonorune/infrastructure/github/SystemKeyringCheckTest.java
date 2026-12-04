package com.sonorune.infrastructure.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.core.domain.model.CardToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * A manual check against the REAL system keyring (ADR 0017), off by default so normal builds never
 * touch it. Run it on purpose with:
 *
 * <pre>./gradlew :infrastructure:test --tests "*SystemKeyringCheckTest" -PkeyringCheck</pre>
 *
 * <p>It uses its own throwaway entry, "Sonorune check|throwaway", never the real token's entry, and
 * removes it again. Set {@code -PkeyringCheckKeep} to leave it in place for a look in Credential
 * Manager.
 */
@EnabledIfSystemProperty(named = "sonorune.keyringCheck", matches = "true")
class SystemKeyringCheckTest {

    private static final String SERVICE = "Sonorune check";
    private static final String ACCOUNT = "throwaway";
    // Made up; not a real credential.
    private static final CardToken TOKEN =
            CardToken.of("github_pat_THROWAWAY_check_0123456789abcdefghij");

    @Test
    void savesReadsAndRemovesAnEntryInTheRealKeyring() {
        KeyringCardTokenStore store =
                new KeyringCardTokenStore(KeyringCardTokenStore.systemBackend(), SERVICE, ACCOUNT);
        boolean keep = Boolean.getBoolean("sonorune.keyringCheckKeep");

        store.save(TOKEN);
        try {
            assertThat(store.load()).contains(TOKEN);
        } finally {
            if (!keep) {
                store.remove();
            }
        }
        if (!keep) {
            assertThat(store.load()).isEmpty();
        }
    }
}
