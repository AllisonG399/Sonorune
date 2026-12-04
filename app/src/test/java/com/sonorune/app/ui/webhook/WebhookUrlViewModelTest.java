package com.sonorune.app.ui.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.Test;

/**
 * The view model is plain Java with JavaFX properties, so it is tested without starting JavaFX or
 * opening a window. That's one of the main benefits of MVVM.
 */
class WebhookUrlViewModelTest {

    private static final URI URL =
            URI.create(
                    "http://127.0.0.1:47321/webhook/webscrobbler/9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a");

    private final WebhookUrlViewModel viewModel = new WebhookUrlViewModel();

    @Test
    void startsInTheStartingStateWithCopyDisabled() {
        assertThat(viewModel.urlProperty().get()).isEmpty();
        assertThat(viewModel.statusProperty().get()).isEqualTo(WebhookUrlViewModel.STARTING);
        assertThat(viewModel.copyDisabledProperty().get()).isTrue();
        assertThat(viewModel.failedProperty().get()).isFalse();
    }

    @Test
    void showsTheUrlReadyToCopy() {
        viewModel.showUrl(URL);

        assertThat(viewModel.urlProperty().get()).isEqualTo(URL.toString());
        assertThat(viewModel.statusProperty().get()).isEqualTo(WebhookUrlViewModel.READY);
        assertThat(viewModel.copyDisabledProperty().get()).isFalse();
    }

    @Test
    void copyReturnsTheUrlAndConfirms() {
        viewModel.showUrl(URL);

        assertThat(viewModel.copy()).isEqualTo(URL.toString());
        assertThat(viewModel.statusProperty().get()).isEqualTo(WebhookUrlViewModel.COPIED);
    }

    @Test
    void showsAnErrorWithNothingToCopy() {
        viewModel.showError("port in use");

        assertThat(viewModel.urlProperty().get()).isEmpty();
        assertThat(viewModel.statusProperty().get()).isEqualTo("port in use");
        assertThat(viewModel.copyDisabledProperty().get()).isTrue();
        assertThat(viewModel.failedProperty().get()).isTrue();
    }

    @Test
    void copyIsRefusedWhenThereIsNoUrl() {
        assertThatThrownBy(viewModel::copy).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void propertiesNotifyListenersSoBoundControlsUpdate() {
        StringBuilder seen = new StringBuilder();
        viewModel.urlProperty().addListener((observable, before, after) -> seen.append(after));

        viewModel.showUrl(URL);

        assertThat(seen.toString()).isEqualTo(URL.toString());
    }

    // --- opening and closing ---

    @Test
    void startsClosed() {
        assertThat(viewModel.expandedProperty().get()).isFalse();
    }

    @Test
    void theUserOpensAndClosesIt() {
        viewModel.toggle();
        assertThat(viewModel.expandedProperty().get()).isTrue();

        viewModel.toggle();
        assertThat(viewModel.expandedProperty().get()).isFalse();
    }

    @Test
    void opensOnFirstStart() {
        viewModel.open();

        assertThat(viewModel.expandedProperty().get()).isTrue();
    }

    @Test
    void opensWhenTheReceiverCantStart() {
        viewModel.showError("The port is already in use.");

        assertThat(viewModel.expandedProperty().get()).isTrue();
    }

    @Test
    void neverClosesByItself() {
        viewModel.open();

        viewModel.showUrl(URL);
        viewModel.copy();
        viewModel.open();

        assertThat(viewModel.expandedProperty().get()).isTrue();
    }

    @Test
    void staysClosedWhenTheReceiverStartsNormally() {
        viewModel.showUrl(URL);

        assertThat(viewModel.expandedProperty().get()).isFalse();
    }
}
