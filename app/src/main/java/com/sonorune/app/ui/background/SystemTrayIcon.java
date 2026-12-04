package com.sonorune.app.ui.background;

import com.sonorune.app.ui.common.Logo;
import java.awt.AWTException;
import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sonorune's icon in the system tray (ADR 0012), with the menu "Open Sonorune" and "Quit".
 *
 * <p>JavaFX has no tray, so this uses Java's built-in AWT {@link SystemTray}. Everything AWT runs
 * on the AWT event thread; the callbacks are called there too, so the caller hands them to the
 * JavaFX Application Thread (for example with {@code Platform.runLater}). The icon is added only
 * while Sonorune runs in the background, and must be removed before quitting, or the AWT thread
 * keeps the program alive.
 */
public final class SystemTrayIcon {

    private static final Logger LOG = LoggerFactory.getLogger(SystemTrayIcon.class);
    private static final String TOOLTIP = "Sonorune: recording";
    private static final Color PEACH = new Color(0xE0, 0xC0, 0xB1);
    private static final Color TEAL = new Color(0x27, 0x3A, 0x3E);

    private final Runnable onOpen;
    private final Runnable onQuit;
    private TrayIcon icon; // touched only on the AWT event thread

    /**
     * Creates the tray icon; nothing is shown until {@link #show()}.
     *
     * @param onOpen called on the AWT event thread when the user asks to open the window
     * @param onQuit called on the AWT event thread when the user chooses "Quit"
     * @throws NullPointerException if an argument is null
     */
    public SystemTrayIcon(Runnable onOpen, Runnable onQuit) {
        this.onOpen = Objects.requireNonNull(onOpen, "open action must not be null");
        this.onQuit = Objects.requireNonNull(onQuit, "quit action must not be null");
    }

    /**
     * Tells whether this desktop has a system tray. Starts AWT on first use, so call it off the
     * JavaFX Application Thread.
     *
     * @return true if a tray icon can be shown
     */
    public static boolean isSupported() {
        try {
            return SystemTray.isSupported();
        } catch (RuntimeException | LinkageError e) {
            LOG.warn(
                    "Couldn't check for a system tray; running in the background is unavailable",
                    e);
            return false;
        }
    }

    /** Adds the icon to the tray, if it isn't there yet. */
    public void show() {
        EventQueue.invokeLater(
                () -> {
                    if (icon != null) {
                        return;
                    }
                    TrayIcon created = new TrayIcon(loadImage(), TOOLTIP, menu());
                    created.setImageAutoSize(true);
                    created.addActionListener(event -> onOpen.run()); // double-click
                    try {
                        SystemTray.getSystemTray().add(created);
                        icon = created;
                    } catch (AWTException | RuntimeException e) {
                        LOG.error("Couldn't add Sonorune's icon to the system tray", e);
                    }
                });
    }

    /** Removes the icon from the tray, if it is there. */
    public void hide() {
        EventQueue.invokeLater(this::remove);
    }

    /**
     * Removes the icon and waits until it is gone, so AWT can shut down. For quitting.
     *
     * @throws InterruptedException if interrupted while waiting
     */
    public void hideAndWait() throws InterruptedException {
        if (EventQueue.isDispatchThread()) {
            remove();
            return;
        }
        try {
            EventQueue.invokeAndWait(this::remove);
        } catch (InvocationTargetException e) {
            LOG.warn("Couldn't remove the tray icon", e.getCause());
        }
    }

    /**
     * Shows a notification next to the tray icon, if it is there.
     *
     * @param title the notification title
     * @param message the notification text
     */
    public void notify(String title, String message) {
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(message, "message must not be null");
        EventQueue.invokeLater(
                () -> {
                    if (icon != null) {
                        icon.displayMessage(title, message, TrayIcon.MessageType.INFO);
                    }
                });
    }

    private void remove() {
        if (icon != null) {
            SystemTray.getSystemTray().remove(icon);
            icon = null;
        }
    }

    private PopupMenu menu() {
        MenuItem open = new MenuItem("Open Sonorune");
        open.addActionListener(event -> onOpen.run());
        MenuItem quit = new MenuItem("Quit");
        quit.addActionListener(event -> onQuit.run());
        PopupMenu menu = new PopupMenu();
        menu.add(open);
        menu.addSeparator();
        menu.add(quit);
        return menu;
    }

    /** The logo, or a drawn peach-and-teal record if the logo file is missing or unreadable. */
    private static Image loadImage() {
        URL url = SystemTrayIcon.class.getResource(Logo.RESOURCE);
        if (url != null) {
            try {
                Image logo = ImageIO.read(url);
                if (logo != null) {
                    return logo;
                }
            } catch (IOException e) {
                LOG.warn("Couldn't read the logo for the tray icon; drawing one instead", e);
            }
        }
        BufferedImage drawn = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = drawn.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(PEACH);
            g.fillOval(2, 2, 60, 60);
            g.setColor(TEAL);
            g.fillOval(26, 26, 12, 12);
        } finally {
            g.dispose();
        }
        return drawn;
    }
}
