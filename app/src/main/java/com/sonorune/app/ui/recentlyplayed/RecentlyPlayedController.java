package com.sonorune.app.ui.recentlyplayed;

import com.sonorune.app.ui.common.CoverView;
import com.sonorune.app.ui.recentlyplayed.RecentlyPlayedViewModel.State;
import java.util.Objects;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Controller for {@code recently-played.fxml}. Thin: it draws one row per {@link RecentPlayRow},
 * shows the view model's message instead of the list when there is one, and asks the view model to
 * update the "3 min ago" texts every {@value #TIME_REFRESH_SECONDS} seconds.
 *
 * <p>The list is at most five rows, so they are plain nodes in a {@link VBox}, rebuilt when the
 * list changes, rather than a {@code ListView} with selection and scrolling nobody needs.
 */
public final class RecentlyPlayedController {

    /** The row covers' displayed size, in pixels (ADR 0011). */
    static final double COVER_SIZE = 48;

    static final int TIME_REFRESH_SECONDS = 20;

    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");

    private final RecentlyPlayedViewModel viewModel;

    @FXML private VBox rows;
    @FXML private Label message;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the state to show
     */
    public RecentlyPlayedController(RecentlyPlayedViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        message.textProperty().bind(viewModel.messageProperty());
        viewModel.stateProperty().addListener((observable, oldState, state) -> show(state));
        show(viewModel.stateProperty().get());

        viewModel.rows().addListener((ListChangeListener<RecentPlayRow>) change -> drawRows());
        drawRows();

        Timeline refresh =
                new Timeline(
                        new KeyFrame(
                                Duration.seconds(TIME_REFRESH_SECONDS),
                                event -> viewModel.refreshTimes()));
        refresh.setCycleCount(Animation.INDEFINITE);
        refresh.play();
    }

    private void show(State state) {
        boolean showMessage = state != State.CONTENT;
        message.setVisible(showMessage);
        message.setManaged(showMessage);
        message.pseudoClassStateChanged(ERROR, state == State.ERROR);
    }

    private void drawRows() {
        rows.getChildren().setAll(viewModel.rows().stream().map(this::rowNode).toList());
    }

    private Node rowNode(RecentPlayRow row) {
        Label title = new Label(row.title());
        title.getStyleClass().add("row-title");
        Label subtitle = new Label(row.subtitle());
        subtitle.getStyleClass().add("row-subtitle");
        VBox text = new VBox(title, subtitle);
        text.getStyleClass().add("row-text");
        text.setMinWidth(0); // let long titles end in "…" instead of pushing the time away
        HBox.setHgrow(text, Priority.ALWAYS);

        Label time = new Label();
        time.textProperty().bind(row.timeProperty());
        time.getStyleClass().add("row-time");
        time.setMinWidth(Label.USE_PREF_SIZE);

        HBox node = new HBox(new CoverView(COVER_SIZE, row.coverProperty()), text, time);
        node.getStyleClass().add("row");
        return node;
    }
}
