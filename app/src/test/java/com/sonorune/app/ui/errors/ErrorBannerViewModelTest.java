package com.sonorune.app.ui.errors;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ErrorBannerViewModelTest {

    private final ErrorBannerViewModel viewModel = new ErrorBannerViewModel();

    @Test
    void isHiddenAtFirst() {
        assertThat(viewModel.visibleProperty().get()).isFalse();
    }

    @Test
    void showsAndStaysUntilDismissed() {
        viewModel.show();
        viewModel.show(); // a second error while shown changes nothing

        assertThat(viewModel.visibleProperty().get()).isTrue();

        viewModel.dismiss();
        assertThat(viewModel.visibleProperty().get()).isFalse();
    }

    @Test
    void showsAgainForALaterError() {
        viewModel.show();
        viewModel.dismiss();

        viewModel.show();

        assertThat(viewModel.visibleProperty().get()).isTrue();
    }

    @Test
    void theMessageSaysRecordingContinuesAndWhereTheDetailsAre() {
        assertThat(ErrorBannerViewModel.MESSAGE)
                .contains("still recording")
                .contains("Open log folder");
    }
}
