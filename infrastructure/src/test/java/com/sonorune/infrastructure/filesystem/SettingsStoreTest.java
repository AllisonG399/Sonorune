package com.sonorune.infrastructure.filesystem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookSettings;
import com.sonorune.infrastructure.webscrobbler.receiver.WebhookToken;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SettingsStoreTest {

    private static final String VALID_TOKEN = "9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a";

    @TempDir Path tempDir;

    private Path file;
    private SettingsStore store;

    @BeforeEach
    void setUp() {
        file = tempDir.resolve("data").resolve(SettingsStore.FILE_NAME);
        store = new SettingsStore(file);
    }

    // --- first start ---

    @Test
    void createsTheFileWithANewTokenAndTheDefaultPort() throws IOException {
        WebhookSettings settings = store.loadWebhookSettings();

        assertThat(file).exists();
        assertThat(settings.port()).isEqualTo(WebhookSettings.DEFAULT_PORT);
        assertThat(stored().getProperty(SettingsStore.TOKEN_KEY))
                .isEqualTo(settings.token().value());
    }

    @Test
    void keepsTheSameTokenOnLaterStarts() {
        String first = store.loadWebhookSettings().token().value();

        // A new store instance stands for a restart of the app.
        String afterRestart = new SettingsStore(file).loadWebhookSettings().token().value();

        assertThat(afterRestart).isEqualTo(first);
    }

    @Test
    void readsValuesWrittenByHand() throws IOException {
        write(
                SettingsStore.TOKEN_KEY
                        + "="
                        + VALID_TOKEN
                        + "\n"
                        + SettingsStore.PORT_KEY
                        + "=50000\n");

        WebhookSettings settings = store.loadWebhookSettings();

        assertThat(settings.token().value()).isEqualTo(VALID_TOKEN);
        assertThat(settings.port()).isEqualTo(50000);
    }

    @Test
    void ignoresSurroundingWhitespaceInValues() throws IOException {
        write(
                SettingsStore.TOKEN_KEY
                        + "="
                        + VALID_TOKEN
                        + "  \n"
                        + SettingsStore.PORT_KEY
                        + "= 50000 \n");

        WebhookSettings settings = store.loadWebhookSettings();

        assertThat(settings.token().value()).isEqualTo(VALID_TOKEN);
        assertThat(settings.port()).isEqualTo(50000);
    }

    // --- repairing invalid values ---

    @Test
    void replacesAnInvalidTokenAndSavesTheNewOne() throws IOException {
        write(SettingsStore.TOKEN_KEY + "=not-a-token\n" + SettingsStore.PORT_KEY + "=50000\n");

        WebhookSettings settings = store.loadWebhookSettings();

        assertThat(settings.token().value()).matches("[0-9a-f]{32}");
        assertThat(stored().getProperty(SettingsStore.TOKEN_KEY))
                .isEqualTo(settings.token().value());
        assertThat(settings.port()).isEqualTo(50000); // valid values are kept
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "", "0", "80", "1023", "65536", "-1"})
    void fallsBackToTheDefaultPortAndSavesIt(String invalidPort) throws IOException {
        write(
                SettingsStore.TOKEN_KEY
                        + "="
                        + VALID_TOKEN
                        + "\n"
                        + SettingsStore.PORT_KEY
                        + "="
                        + invalidPort
                        + "\n");

        WebhookSettings settings = store.loadWebhookSettings();

        assertThat(settings.port()).isEqualTo(WebhookSettings.DEFAULT_PORT);
        assertThat(stored().getProperty(SettingsStore.PORT_KEY)).isEqualTo("47321");
        assertThat(settings.token().value()).isEqualTo(VALID_TOKEN);
    }

    @Test
    void keepsKeysItDoesNotKnow() throws IOException {
        write("card.watermark=AG\n");

        store.loadWebhookSettings();

        assertThat(stored().getProperty("card.watermark")).isEqualTo("AG");
    }

    // --- regenerating ---

    @Test
    void regenerateReplacesTheTokenAndKeepsThePort() throws IOException {
        write(
                SettingsStore.TOKEN_KEY
                        + "="
                        + VALID_TOKEN
                        + "\n"
                        + SettingsStore.PORT_KEY
                        + "=50000\n");

        WebhookSettings regenerated = store.regenerateWebhookToken();

        assertThat(regenerated.token().value()).isNotEqualTo(VALID_TOKEN);
        assertThat(regenerated.port()).isEqualTo(50000);
        assertThat(new SettingsStore(file).loadWebhookSettings().token().value())
                .isEqualTo(regenerated.token().value());
    }

    // --- safe writing ---

    @Test
    void leavesNoTemporaryFileBehind() {
        store.loadWebhookSettings();

        assertThat(file.resolveSibling(SettingsStore.FILE_NAME + ".tmp")).doesNotExist();
    }

    @Test
    void makesTheFileReadableOnlyByItsOwnerWhereSupported() throws IOException {
        store.loadWebhookSettings();
        assumeTrue(
                Files.getFileAttributeView(file, PosixFileAttributeView.class) != null,
                "POSIX permissions aren't supported here (Windows)");

        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
                .isEqualTo("rw-------");
    }

    @Test
    void reportsAFileThatCannotBeRead() throws IOException {
        Files.createDirectories(file); // a directory where the file should be

        assertThatThrownBy(store::loadWebhookSettings)
                .isInstanceOf(UncheckedIOException.class)
                .hasMessageContaining("settings file");
    }

    @Test
    void settingsToStringNeverRevealsTheToken() {
        WebhookSettings settings = new WebhookSettings(WebhookToken.of(VALID_TOKEN), 47321);

        assertThat(settings.toString()).doesNotContain(VALID_TOKEN).contains("47321");
    }

    // --- background settings (ADR 0012) ---

    @Test
    void backgroundSettingsStartWithTheDefaults() {
        assertThat(store.loadBackgroundSettings()).isEqualTo(BackgroundSettings.DEFAULTS);
        assertThat(BackgroundSettings.DEFAULTS.runInBackground()).isFalse(); // off by default
        assertThat(BackgroundSettings.DEFAULTS.remindOnClose()).isTrue();
        assertThat(BackgroundSettings.DEFAULTS.trayHintShown()).isFalse();
    }

    @Test
    void savedBackgroundSettingsSurviveARestart() {
        BackgroundSettings changed =
                BackgroundSettings.DEFAULTS
                        .withRunInBackground(true)
                        .withRemindOnClose(false)
                        .withTrayHintShown();

        store.saveBackgroundSettings(changed);

        assertThat(new SettingsStore(file).loadBackgroundSettings()).isEqualTo(changed);
    }

    @Test
    void savingBackgroundSettingsKeepsTheWebhookSettings() {
        WebhookSettings webhook = store.loadWebhookSettings();

        store.saveBackgroundSettings(BackgroundSettings.DEFAULTS.withRunInBackground(true));

        WebhookSettings afterSave = new SettingsStore(file).loadWebhookSettings();
        assertThat(afterSave.token().value()).isEqualTo(webhook.token().value());
        assertThat(afterSave.port()).isEqualTo(webhook.port());
    }

    @Test
    void readsBackgroundValuesWrittenByHandIgnoringCaseAndWhitespace() throws IOException {
        write("background.enabled =  TRUE\nbackground.remindOnClose=False\n");

        BackgroundSettings settings = store.loadBackgroundSettings();

        assertThat(settings.runInBackground()).isTrue();
        assertThat(settings.remindOnClose()).isFalse();
        assertThat(settings.trayHintShown()).isFalse();
    }

    @Test
    void repairsAnInvalidBackgroundValueWithItsDefaultAndSavesIt() throws IOException {
        write("background.enabled=yes please\nbackground.remindOnClose=false\n");

        BackgroundSettings settings = store.loadBackgroundSettings();

        assertThat(settings.runInBackground()).isFalse();
        assertThat(settings.remindOnClose()).isFalse(); // the valid value is kept
        assertThat(stored().getProperty(SettingsStore.RUN_IN_BACKGROUND_KEY)).isEqualTo("false");
    }

    @Test
    void rejectsMissingBackgroundSettings() {
        assertThatThrownBy(() -> store.saveBackgroundSettings(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void reportsASettingsFileThatCantBeWritten() throws IOException {
        Path blocker = Files.writeString(tempDir.resolve("blocker"), "a file, not a folder");
        SettingsStore unwritable = new SettingsStore(blocker.resolve("sonorune.properties"));

        assertThatThrownBy(() -> unwritable.saveBackgroundSettings(BackgroundSettings.DEFAULTS))
                .isInstanceOf(UncheckedIOException.class);
    }

    // --- the GitHub card (ADR 0007) ---

    @Test
    void theCardIsOffAndUnsetAtFirst() {
        assertThat(store.loadCardSetup()).isEqualTo(CardSetup.OFF);
    }

    @Test
    void savedCardSettingsSurviveARestart() {
        CardSetup setup =
                new CardSetup(
                        true,
                        Optional.of(
                                new CardDestination(
                                        "AllisonG399", "AllisonG399", "assets/card.svg", "main")));

        store.saveCardSetup(setup);

        assertThat(new SettingsStore(file).loadCardSetup()).isEqualTo(setup);
    }

    @Test
    void savingCardSettingsKeepsTheOtherSettings() {
        WebhookSettings webhook = store.loadWebhookSettings();
        store.saveBackgroundSettings(BackgroundSettings.DEFAULTS.withRunInBackground(true));

        store.saveCardSetup(new CardSetup(true, Optional.of(CardDestination.of("a", "b"))));

        SettingsStore afterRestart = new SettingsStore(file);
        assertThat(afterRestart.loadWebhookSettings().token().value())
                .isEqualTo(webhook.token().value());
        assertThat(afterRestart.loadBackgroundSettings().runInBackground()).isTrue();
    }

    @Test
    void forgetsTheRepositoryWhenItIsCleared() throws IOException {
        store.saveCardSetup(new CardSetup(true, Optional.of(CardDestination.of("a", "b"))));

        store.saveCardSetup(new CardSetup(false, Optional.empty()));

        assertThat(store.loadCardSetup()).isEqualTo(CardSetup.OFF);
        assertThat(stored().getProperty(SettingsStore.CARD_OWNER_KEY)).isNull();
    }

    @Test
    void ignoresAnInvalidRepositoryWrittenByHand() throws IOException {
        write("card.enabled=true\ncard.owner=../evil\ncard.repository=x\n");

        CardSetup setup = store.loadCardSetup();

        assertThat(setup.enabled()).isTrue();
        assertThat(setup.destination()).isEmpty();
    }

    @Test
    void neverStoresTheToken() throws IOException {
        store.saveCardSetup(new CardSetup(true, Optional.of(CardDestination.of("a", "b"))));

        assertThat(Files.readString(file)).doesNotContainIgnoringCase("token=github_pat");
    }

    // --- helpers ---

    private void write(String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private Properties stored() throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }
}
