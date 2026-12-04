package com.sonorune.app.ui.recentlyplayed;

import com.sonorune.app.ui.common.CoverView;
import com.sonorune.app.ui.recentlyplayed.NowPlayingViewModel.State;
import java.util.Objects;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * Controller for {@code now-playing.fxml}. Thin: it binds the panel to the {@link
 * NowPlayingViewModel} and asks it to refresh once a second, which only reads memory.
 */
public final class NowPlayingController {

    /** The cover's displayed size, in pixels (ADR 0011: about 140). */
    static final double COVER_SIZE = 140;

    private static final Duration REFRESH_INTERVAL = Duration.seconds(1);
    private static final PseudoClass LIVE = PseudoClass.getPseudoClass("live");
    private static final PseudoClass PAUSED = PseudoClass.getPseudoClass("paused");

    private final NowPlayingViewModel viewModel;

    @FXML private HBox panel;
    @FXML private StackPane coverSlot;
    @FXML private Label dot;
    @FXML private Label label;
    @FXML private Label title;
    @FXML private Label subtitle;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the state to show
     */
    public NowPlayingController(NowPlayingViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        coverSlot.getChildren().setAll(new CoverView(COVER_SIZE, viewModel.coverProperty()));
        label.textProperty().bind(viewModel.labelProperty());
        title.textProperty().bind(viewModel.titleProperty());
        subtitle.textProperty().bind(viewModel.subtitleProperty());
        viewModel.stateProperty().addListener((observable, oldState, state) -> show(state));
        show(viewModel.stateProperty().get());

        viewModel.refresh();
        Timeline refresh =
                new Timeline(new KeyFrame(REFRESH_INTERVAL, event -> viewModel.refresh()));
        refresh.setCycleCount(Animation.INDEFINITE);
        refresh.play();
    }

    private void show(State state) {
        boolean visible = state != State.NOTHING;
        panel.setVisible(visible);
        panel.setManaged(visible);
        // The dot is only for a live song: accent while playing, muted while paused.
        boolean live = state == State.PLAYING || state == State.PAUSED;
        dot.setVisible(live);
        dot.setManaged(live);
        dot.pseudoClassStateChanged(LIVE, state == State.PLAYING);
        dot.pseudoClassStateChanged(PAUSED, state == State.PAUSED);
    }
}
