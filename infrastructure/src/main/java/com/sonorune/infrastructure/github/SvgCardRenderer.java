package com.sonorune.infrastructure.github;

import com.sonorune.core.domain.model.MusicCard;
import com.sonorune.core.domain.model.MusicCard.Song;
import com.sonorune.core.domain.model.MusicCard.State;
import com.sonorune.core.domain.model.MusicCard.Top;
import com.sonorune.core.ports.CardRenderer;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Draws the GitHub music card as an SVG in Sonorune's design (ADR 0007, ADR 0011): the logo and
 * wordmark on the record-gray frame, then cream paper with the teal panel for the song on top and
 * the recently played list with thumbnail covers and thin peach lines.
 *
 * <p>Everything the card needs is inside the file: covers and the logo are embedded as shrunk
 * {@code data:} images, because GitHub's image proxy doesn't load external images in an SVG. All
 * text is made safe by {@link CardText}. The same card always gives exactly the same SVG, so an
 * unchanged card is never published again.
 *
 * <p>Fonts are the reader's: GitHub shows the card in the viewer's browser, so the stacks fall back
 * to common fonts.
 */
public final class SvgCardRenderer implements CardRenderer {

    // The six colors of ADR 0011, by role.
    private static final String RECORD_GRAY = "#97867f"; // the frame
    private static final String CREAM = "#f6f2e7"; // paper; text on teal; the wordmark
    private static final String TEAL = "#273a3e"; // the panel; main text on paper
    private static final String BROWN = "#56453b"; // secondary text on paper; cover placeholder
    private static final String PEACH = "#e0c0b1"; // lines; secondary text on teal; thumbnails
    private static final String ORANGE = "#b06419"; // only the live dot

    private static final String SANS = "'Segoe UI', 'Helvetica Neue', Helvetica, Arial, sans-serif";
    private static final String SERIF = "Georgia, 'Times New Roman', serif";

    static final int WIDTH = 900;
    static final int HEIGHT = 620;
    private static final int COVER_SIZE = 144;
    private static final int THUMB_SIZE = 32;
    private static final int LOGO_SIZE = 56;
    private static final int ROW_TOP = 366;
    private static final int ROW_HEIGHT = 44;

    // Text limits, in characters (code points), so text never runs past its column.
    static final int TITLE_MAX = 32;
    static final int TOP_DETAILS_MAX = 52;
    static final int ROW_TITLE_MAX = 40;
    static final int ROW_DETAILS_MAX = 46;

    private final Function<URI, Optional<byte[]>> coverLookup;
    private final Optional<String> logo;

    /**
     * Creates the renderer.
     *
     * @param coverLookup returns the cached cover file's bytes for an artwork URL, or empty; never
     *     downloads (the card uses what Sonorune already has)
     * @param logoPng the Sonorune logo as PNG bytes, or empty to leave it out
     * @throws NullPointerException if an argument is null
     */
    public SvgCardRenderer(Function<URI, Optional<byte[]>> coverLookup, Optional<byte[]> logoPng) {
        this.coverLookup = Objects.requireNonNull(coverLookup, "cover lookup must not be null");
        this.logo =
                Objects.requireNonNull(logoPng, "logo must not be null; use Optional.empty()")
                        .flatMap(bytes -> CardImages.logoDataUri(bytes, LOGO_SIZE * 2));
    }

    /**
     * Draws the card.
     *
     * @param card what to show
     * @return the SVG document
     * @throws NullPointerException if {@code card} is null
     */
    @Override
    public String render(MusicCard card) {
        Objects.requireNonNull(card, "card must not be null");
        StringBuilder svg = new StringBuilder(64 * 1024);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"")
                .append(WIDTH)
                .append("\" height=\"")
                .append(HEIGHT)
                .append("\" viewBox=\"0 0 ")
                .append(WIDTH)
                .append(' ')
                .append(HEIGHT)
                .append("\" role=\"img\">\n");
        svg.append("<title>").append(CardText.escape(describe(card))).append("</title>\n");
        defs(svg, card);
        frame(svg);
        top(svg, card.top());
        recent(svg, card.recent());
        svg.append("</svg>\n");
        return svg.toString();
    }

    // --- parts ---

    private void defs(StringBuilder svg, MusicCard card) {
        svg.append("<defs>\n");
        clip(svg, "cover", 60, 152, COVER_SIZE, 6);
        for (int i = 0; i < card.recent().size(); i++) {
            clip(svg, "thumb" + i, 40, rowTop(i) + 6, THUMB_SIZE, 4);
        }
        svg.append("</defs>\n");
    }

    private void frame(StringBuilder svg) {
        rect(svg, 0, 0, WIDTH, HEIGHT, 24, RECORD_GRAY);
        int wordmarkX = 28;
        if (logo.isPresent()) {
            image(svg, logo.get(), 28, 20, LOGO_SIZE, null);
            wordmarkX = 96;
        }
        text(svg, wordmarkX, 62, SERIF, 34, "700", CREAM, "Sonorune");
        line(svg, 28, 92, 872, 92, CREAM, 1);
        line(svg, 28, 96, 872, 96, CREAM, 1);
        rect(svg, 20, 112, 860, 488, 14, CREAM); // the paper
    }

    private void top(StringBuilder svg, Optional<Top> top) {
        rect(svg, 40, 132, 820, 184, 10, TEAL);
        if (top.isEmpty()) {
            coverPlaceholder(svg, 60, 152, COVER_SIZE, 6, BROWN, PEACH, 56);
            text(svg, 228, 232, SANS, 30, "700", CREAM, "Nothing played yet");
            text(
                    svg,
                    228,
                    268,
                    SANS,
                    18,
                    "400",
                    PEACH,
                    "Songs appear here as Sonorune records them.");
            return;
        }
        Song song = top.get().song();
        svg.append("<a href=\"")
                .append(CardText.escape(CardText.youTubeMusicSearch(song.title(), song.artist())))
                .append("\" target=\"_blank\">\n");
        Optional<String> cover = cover(song, COVER_SIZE * 2);
        if (cover.isPresent()) {
            image(svg, cover.get(), 60, 152, COVER_SIZE, "cover");
        } else {
            coverPlaceholder(svg, 60, 152, COVER_SIZE, 6, BROWN, PEACH, 56);
        }
        State state = top.get().state();
        int labelX = 228;
        if (state != State.LAST_PLAYED) {
            text(
                    svg,
                    228,
                    186,
                    SANS,
                    14,
                    "400",
                    state == State.LISTENING_NOW ? ORANGE : PEACH,
                    "●");
            labelX = 246;
        }
        text(svg, labelX, 186, SANS, 16, "700", PEACH, label(state));
        textRaw(svg, 228, 232, SANS, 30, "700", CREAM, CardText.forSvg(song.title(), TITLE_MAX));
        textRaw(
                svg,
                228,
                268,
                SANS,
                18,
                "400",
                PEACH,
                CardText.forSvg(details(song), TOP_DETAILS_MAX));
        svg.append("</a>\n");
    }

    private void recent(StringBuilder svg, List<Song> recent) {
        text(svg, 40, 352, SANS, 20, "700", TEAL, "Recently played");
        if (recent.isEmpty()) {
            text(svg, 40, 392, SANS, 14, "400", BROWN, "No other songs yet.");
            return;
        }
        for (int i = 0; i < recent.size(); i++) {
            Song song = recent.get(i);
            int top = rowTop(i);
            svg.append("<a href=\"")
                    .append(
                            CardText.escape(
                                    CardText.youTubeMusicSearch(song.title(), song.artist())))
                    .append("\" target=\"_blank\">\n");
            Optional<String> thumb = cover(song, THUMB_SIZE * 2);
            if (thumb.isPresent()) {
                image(svg, thumb.get(), 40, top + 6, THUMB_SIZE, "thumb" + i);
            } else {
                coverPlaceholder(svg, 40, top + 6, THUMB_SIZE, 4, PEACH, BROWN, 16);
            }
            textRaw(
                    svg,
                    86,
                    top + 27,
                    SANS,
                    15,
                    "700",
                    TEAL,
                    CardText.forSvg(song.title(), ROW_TITLE_MAX));
            textRaw(
                    svg,
                    470,
                    top + 27,
                    SANS,
                    14,
                    "400",
                    BROWN,
                    CardText.forSvg(details(song), ROW_DETAILS_MAX));
            svg.append("</a>\n");
            line(svg, 40, top + ROW_HEIGHT, 860, top + ROW_HEIGHT, PEACH, 1);
        }
    }

    // --- content ---

    private Optional<String> cover(Song song, int pixels) {
        return song.artworkUrl()
                .flatMap(coverLookup)
                .flatMap(bytes -> CardImages.coverDataUri(bytes, pixels));
    }

    private static String label(State state) {
        return switch (state) {
            case LISTENING_NOW -> "Listening now";
            case PAUSED -> "Paused";
            case LAST_PLAYED -> "Last played";
        };
    }

    /** "Artist · Album", or just the artist, as in the app. */
    private static String details(Song song) {
        return song.album().map(album -> song.artist() + " · " + album).orElse(song.artist());
    }

    /** A plain-text description for screen readers and as the image's tooltip. */
    private static String describe(MusicCard card) {
        return card.top()
                .map(
                        top ->
                                label(top.state())
                                        + ": "
                                        + CardText.removeInvalidXml(top.song().title())
                                        + " by "
                                        + CardText.removeInvalidXml(top.song().artist()))
                .orElse("Sonorune: nothing played yet");
    }

    private static int rowTop(int index) {
        return ROW_TOP + ROW_HEIGHT * index;
    }

    // --- SVG elements; every value written here is already safe ---

    private static void clip(StringBuilder svg, String id, int x, int y, int size, int radius) {
        svg.append(
                String.format(
                        Locale.ROOT,
                        "<clipPath id=\"%s\"><rect x=\"%d\" y=\"%d\" width=\"%d\" height=\"%d\""
                                + " rx=\"%d\"/></clipPath>%n",
                        id,
                        x,
                        y,
                        size,
                        size,
                        radius));
    }

    private static void rect(
            StringBuilder svg, int x, int y, int w, int h, int radius, String fill) {
        svg.append(
                String.format(
                        Locale.ROOT,
                        "<rect x=\"%d\" y=\"%d\" width=\"%d\" height=\"%d\" rx=\"%d\""
                                + " fill=\"%s\"/>%n",
                        x,
                        y,
                        w,
                        h,
                        radius,
                        fill));
    }

    private static void line(
            StringBuilder svg, int x1, int y1, int x2, int y2, String stroke, int width) {
        svg.append(
                String.format(
                        Locale.ROOT,
                        "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" stroke=\"%s\""
                                + " stroke-width=\"%d\"/>%n",
                        x1,
                        y1,
                        x2,
                        y2,
                        stroke,
                        width));
    }

    private static void image(
            StringBuilder svg, String dataUri, int x, int y, int size, String clipId) {
        svg.append("<image href=\"")
                .append(CardText.escape(dataUri))
                .append(
                        String.format(
                                Locale.ROOT,
                                "\" x=\"%d\" y=\"%d\" width=\"%d\" height=\"%d\""
                                        + " preserveAspectRatio=\"xMidYMid slice\"",
                                x,
                                y,
                                size,
                                size));
        if (clipId != null) {
            svg.append(" clip-path=\"url(#").append(clipId).append(")\"");
        }
        svg.append("/>\n");
    }

    private static void coverPlaceholder(
            StringBuilder svg,
            int x,
            int y,
            int size,
            int radius,
            String fill,
            String glyph,
            int glyphSize) {
        rect(svg, x, y, size, size, radius, fill);
        svg.append(
                String.format(
                        Locale.ROOT,
                        "<text x=\"%d\" y=\"%d\" text-anchor=\"middle\""
                            + " dominant-baseline=\"central\" font-family=\"%s\" font-size=\"%d\""
                            + " fill=\"%s\">♫</text>%n",
                        x + size / 2,
                        y + size / 2,
                        SERIF,
                        glyphSize,
                        glyph));
    }

    /** Text from Sonorune itself: escaped here. */
    private static void text(
            StringBuilder svg,
            int x,
            int y,
            String family,
            int size,
            String weight,
            String fill,
            String content) {
        textRaw(svg, x, y, family, size, weight, fill, CardText.escape(content));
    }

    /** Text that is already safe (from {@link CardText#forSvg}). */
    private static void textRaw(
            StringBuilder svg,
            int x,
            int y,
            String family,
            int size,
            String weight,
            String fill,
            String safe) {
        svg.append(
                        String.format(
                                Locale.ROOT,
                                "<text x=\"%d\" y=\"%d\" font-family=\"%s\" font-size=\"%d\""
                                        + " font-weight=\"%s\" fill=\"%s\">",
                                x,
                                y,
                                family,
                                size,
                                weight,
                                fill))
                .append(safe)
                .append("</text>\n");
    }
}
