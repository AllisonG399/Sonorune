package com.sonorune.app.ui.errors;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;

/**
 * The banner shown at the top of the window after an unexpected error in the window itself. It says
 * what happened, that recording continues, and where the details are. It stays until the user
 * dismisses it; more errors while it is shown don't change it.
 *
 * <p>Changes happen on the JavaFX Application Thread.
 */
public final class ErrorBannerViewModel {

    /** The banner's text. */
    public static final String MESSAGE =
            "Something went wrong in the window. Sonorune is still recording. If the window looks"
                    + " wrong, restart Sonorune; Settings → Open log folder has the details.";

    private final ReadOnlyBooleanWrapper visible = new ReadOnlyBooleanWrapper(false);

    /** Shows the banner. */
    public void show() {
        visible.set(true);
    }

    /** Hides the banner: the user's "Dismiss". */
    public void dismiss() {
        visible.set(false);
    }

    /** Whether the banner is shown. */
    public ReadOnlyBooleanProperty visibleProperty() {
        return visible.getReadOnlyProperty();
    }
}
