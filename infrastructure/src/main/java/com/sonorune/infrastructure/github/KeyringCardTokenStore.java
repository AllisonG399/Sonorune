package com.sonorune.infrastructure.github;

import com.github.javakeyring.BackendNotSupportedException;
import com.github.javakeyring.Keyring;
import com.github.javakeyring.PasswordAccessException;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardTokenStore;
import com.sonorune.core.ports.CardTokenStoreException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the GitHub card's token in the operating system's secure storage through {@code
 * java-keyring} (ADR 0017): Windows Credential Manager, the macOS Keychain, or the Linux Secret
 * Service.
 *
 * <p>On Windows the entry appears in Credential Manager under <em>Windows Credentials → Generic
 * Credentials</em> as {@value #SERVICE}|{@value #ACCOUNT}, where the user can see and remove it.
 *
 * <p>The token never appears in a log or an exception message.
 */
public final class KeyringCardTokenStore implements CardTokenStore {

    /** The service name of the stored entry. */
    public static final String SERVICE = "Sonorune";

    /** The account name of the stored entry. */
    public static final String ACCOUNT = "GitHub card token";

    private static final Logger LOG = LoggerFactory.getLogger(KeyringCardTokenStore.class);

    private final SecretBackend backend;
    private final String service;
    private final String account;

    /**
     * Where secrets are actually kept: the system's keyring in the app, an in-memory stand-in in
     * tests. A missing entry reads as empty; every other failure throws.
     */
    interface SecretBackend {
        Optional<String> read(String service, String account) throws Exception;

        void write(String service, String account, String secret) throws Exception;

        void delete(String service, String account) throws Exception;
    }

    KeyringCardTokenStore(SecretBackend backend, String service, String account) {
        this.backend = Objects.requireNonNull(backend, "backend must not be null");
        this.service = Objects.requireNonNull(service, "service must not be null");
        this.account = Objects.requireNonNull(account, "account must not be null");
    }

    /**
     * The store for this computer's secure storage, under {@value #SERVICE}|{@value #ACCOUNT}.
     *
     * @return the store; it opens the system's storage only when used
     */
    public static KeyringCardTokenStore forThisComputer() {
        return new KeyringCardTokenStore(systemBackend(), SERVICE, ACCOUNT);
    }

    /** The system's keyring, for the opt-in manual check. */
    static SecretBackend systemBackend() {
        return new SystemKeyring();
    }

    @Override
    public void save(CardToken token) {
        Objects.requireNonNull(token, "token must not be null");
        try {
            backend.write(service, account, token.value());
            LOG.info("Saved the GitHub card token in the system's secure storage");
        } catch (Exception e) {
            throw failure("Couldn't save the GitHub token in the system's secure storage", e);
        }
    }

    @Override
    public Optional<CardToken> load() {
        Optional<String> stored;
        try {
            stored = backend.read(service, account);
        } catch (Exception e) {
            throw failure("Couldn't read the GitHub token from the system's secure storage", e);
        }
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(CardToken.of(stored.get()));
        } catch (IllegalArgumentException e) {
            LOG.warn("The saved GitHub card token isn't a valid token; treating it as not set");
            return Optional.empty();
        }
    }

    @Override
    public void remove() {
        try {
            backend.delete(service, account);
            LOG.info("Removed the GitHub card token from the system's secure storage");
        } catch (Exception e) {
            throw failure("Couldn't remove the GitHub token from the system's secure storage", e);
        }
    }

    /**
     * Wraps a failure without passing on its message, which comes from native code: only the
     * exception type is kept, so nothing secret can travel along.
     */
    private static CardTokenStoreException failure(String message, Exception cause) {
        LOG.warn("{} ({})", message, cause.getClass().getSimpleName());
        return new CardTokenStoreException(message + " (" + cause.getClass().getSimpleName() + ")");
    }

    /**
     * The real system keyring; opened for each use and closed again. java-keyring declares {@code
     * close()} as throwing any exception, which the {@code try} warning points out; every method
     * here already passes exceptions on.
     */
    @SuppressWarnings("try")
    private static final class SystemKeyring implements SecretBackend {

        @Override
        public Optional<String> read(String service, String account) throws Exception {
            try (Keyring keyring = open()) {
                return Optional.of(keyring.getPassword(service, account));
            } catch (PasswordAccessException e) {
                if (isMissing(e)) {
                    return Optional.empty();
                }
                throw e;
            }
        }

        @Override
        public void write(String service, String account, String secret) throws Exception {
            try (Keyring keyring = open()) {
                keyring.setPassword(service, account, secret);
            }
        }

        @Override
        public void delete(String service, String account) throws Exception {
            try (Keyring keyring = open()) {
                keyring.deletePassword(service, account);
            } catch (PasswordAccessException e) {
                if (!isMissing(e)) {
                    throw e; // a missing entry is already removed
                }
            }
        }

        private static Keyring open() throws BackendNotSupportedException {
            return Keyring.create();
        }

        /** java-keyring reports a missing entry as an exception; recognised by its message. */
        private static boolean isMissing(PasswordAccessException e) {
            String message = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
            return message.contains("not found")
                    || message.contains("element not found")
                    || message.contains("error code 1168"); // ERROR_NOT_FOUND on Windows
        }
    }
}
