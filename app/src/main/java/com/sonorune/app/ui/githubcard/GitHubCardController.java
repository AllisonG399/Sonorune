package com.sonorune.app.ui.githubcard;

import java.util.Objects;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/**
 * Controller for {@code github-card.fxml}. Thin: it fills and reads the fields and forwards the
 * clicks; the {@link GitHubCardViewModel} decides and saves everything.
 */
public final class GitHubCardController {

    private static final PseudoClass PROBLEM = PseudoClass.getPseudoClass("problem");

    private final GitHubCardViewModel viewModel;

    @FXML private CheckBox enabled;
    @FXML private TextField owner;
    @FXML private TextField repository;
    @FXML private TextField path;
    @FXML private TextField branch;
    @FXML private Label repositoryMessage;
    @FXML private PasswordField token;
    @FXML private Label tokenMessage;
    @FXML private Hyperlink removeToken;
    @FXML private Label status;

    /**
     * Creates the controller. Called by the FXML loader's controller factory.
     *
     * @param viewModel the card's settings
     */
    public GitHubCardController(GitHubCardViewModel viewModel) {
        this.viewModel = Objects.requireNonNull(viewModel, "view model must not be null");
    }

    /** Called by the FXML loader once the controls exist. */
    @FXML
    void initialize() {
        enabled.setSelected(viewModel.enabledProperty().get());
        viewModel.enabledProperty().addListener((observable, was, is) -> enabled.setSelected(is));
        enabled.selectedProperty().addListener((observable, was, is) -> viewModel.setEnabled(is));

        follow(owner, viewModel.ownerProperty().get());
        viewModel.ownerProperty().addListener((observable, was, is) -> follow(owner, is));
        viewModel.repositoryProperty().addListener((observable, was, is) -> follow(repository, is));
        viewModel.pathProperty().addListener((observable, was, is) -> follow(path, is));
        viewModel.branchProperty().addListener((observable, was, is) -> follow(branch, is));
        follow(repository, viewModel.repositoryProperty().get());
        follow(path, viewModel.pathProperty().get());
        follow(branch, viewModel.branchProperty().get());

        repositoryMessage.textProperty().bind(viewModel.repositoryMessageProperty());
        tokenMessage.textProperty().bind(viewModel.tokenMessageProperty());
        removeToken.visibleProperty().bind(viewModel.tokenSavedProperty());
        removeToken.managedProperty().bind(viewModel.tokenSavedProperty());
        status.textProperty().bind(viewModel.statusProperty());
        viewModel
                .problemProperty()
                .addListener((observable, was, is) -> status.pseudoClassStateChanged(PROBLEM, is));
    }

    @FXML
    void onSaveRepository() {
        viewModel.saveRepository(
                owner.getText(), repository.getText(), path.getText(), branch.getText());
    }

    @FXML
    void onSaveToken() {
        viewModel.saveToken(token.getText());
        token.clear(); // the secret doesn't stay in the window
    }

    @FXML
    void onRemoveToken() {
        viewModel.removeToken();
    }

    @FXML
    void onTokenHelp() {
        viewModel.openTokenHelp();
    }

    @FXML
    void onPublishNow() {
        viewModel.publishNow();
    }

    @FXML
    void onPreview() {
        viewModel.openPreview();
    }

    private static void follow(TextField field, String value) {
        if (!field.isFocused()) {
            field.setText(value); // never overwrite what the user is typing
        }
    }
}
