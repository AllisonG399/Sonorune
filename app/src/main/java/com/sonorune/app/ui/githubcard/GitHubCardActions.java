package com.sonorune.app.ui.githubcard;

import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardToken;
import java.net.URI;
import java.nio.file.Path;

/**
 * What the card's settings can do, so the view model stays testable. In the app, these go to {@code
 * AppServices} and the system's browser. The methods marked "blocks" are run on a background thread
 * by the view model.
 */
public interface GitHubCardActions {

    /** Saves and applies the settings. Blocks. */
    void apply(CardSetup setup);

    /** Saves the token in the system's secure storage. Blocks. */
    void saveToken(CardToken token);

    /** Removes the token from the system's secure storage. Blocks. */
    void removeToken();

    /** Publishes the card now. Returns at once. */
    void publishNow();

    /** Draws the card as it would look now, into a file, without publishing it. Blocks. */
    Path renderPreview() throws Exception;

    /** Opens a web page or a file in the system's browser. Called on the JavaFX thread. */
    void open(URI uri);
}
