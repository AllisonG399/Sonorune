package com.sonorune.infrastructure.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.MusicCard;
import com.sonorune.core.domain.model.MusicCard.Song;
import com.sonorune.core.domain.model.MusicCard.State;
import com.sonorune.core.domain.model.MusicCard.Top;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

class SvgCardRendererTest {

    private static final Instant PLAYED = Instant.parse("2026-12-04T15:00:00Z");
    private static final URI COVER_URL = URI.create("https://lh3.googleusercontent.com/cover");
    private static final byte[] COVER = image(544, 544, "jpg", Color.ORANGE);
    private static final byte[] LOGO = image(1024, 1024, "png", Color.GREEN);

    private final Function<URI, Optional<byte[]>> covers =
            url -> url.equals(COVER_URL) ? Optional.of(COVER) : Optional.empty();
    private final SvgCardRenderer renderer = new SvgCardRenderer(covers, Optional.of(LOGO));

    // --- a valid, self-contained SVG ---

    @Test
    void drawsAValidSvgOfTheCardsSize() {
        Document svg = parse(renderer.render(fullCard(State.LISTENING_NOW)));

        Element root = svg.getDocumentElement();
        assertThat(root.getTagName()).isEqualTo("svg");
        assertThat(root.getAttribute("width")).isEqualTo("900");
        assertThat(root.getAttribute("height")).isEqualTo("620");
    }

    @Test
    void embedsEveryImageAndLoadsNothingFromOutside() {
        Document svg = parse(renderer.render(fullCard(State.LISTENING_NOW)));

        NodeList images = svg.getElementsByTagName("image");
        assertThat(images.getLength()).isEqualTo(1 + 1 + 5); // logo, cover, five thumbnails
        for (int i = 0; i < images.getLength(); i++) {
            assertThat(((Element) images.item(i)).getAttribute("href")).startsWith("data:image/");
        }
    }

    @Test
    void staysSmallWithAllSevenImages() {
        String svg = renderer.render(fullCard(State.LISTENING_NOW));

        assertThat(svg.getBytes(StandardCharsets.UTF_8).length).isLessThan(150 * 1024);
    }

    @Test
    void drawsTheSameCardTheSameWayEveryTime() {
        MusicCard card = fullCard(State.LAST_PLAYED);

        assertThat(renderer.render(card)).isEqualTo(renderer.render(card)); // no needless pushes
    }

    // --- content ---

    @Test
    void showsTheTopSongAndItsState() {
        String svg = renderer.render(fullCard(State.LISTENING_NOW));

        assertThat(texts(svg))
                .contains(
                        "Sonorune", "Listening now", "Run Away to Mars", "Talk · Run Away to Mars")
                .contains("Recently played", "Song 1", "Artist 1 · Album 1");
    }

    @Test
    void labelsEachState() {
        assertThat(texts(renderer.render(fullCard(State.PAUSED)))).contains("Paused");
        assertThat(texts(renderer.render(fullCard(State.LAST_PLAYED))))
                .contains("Last played")
                .doesNotContain("●"); // the dot is only for a live song
        assertThat(renderer.render(fullCard(State.LISTENING_NOW))).contains("fill=\"#b06419\">●<");
    }

    @Test
    void showsJustTheArtistWhenTheAlbumIsUnknown() {
        Song noAlbum =
                new Song("Hero", "David Kushner", Optional.empty(), Optional.empty(), PLAYED);
        MusicCard card = new MusicCard(Optional.of(new Top(noAlbum, State.LAST_PLAYED)), List.of());

        assertThat(texts(renderer.render(card))).contains("David Kushner");
    }

    @Test
    void linksEachSongToAYouTubeMusicSearch() {
        Document svg = parse(renderer.render(fullCard(State.LISTENING_NOW)));

        NodeList links = svg.getElementsByTagName("a");
        assertThat(links.getLength()).isEqualTo(6);
        assertThat(((Element) links.item(0)).getAttribute("href"))
                .isEqualTo("https://music.youtube.com/search?q=Run+Away+to+Mars+Talk");
    }

    @Test
    void drawsAPlaceholderForAMissingCover() {
        Song noCover =
                new Song("Hero", "David Kushner", Optional.empty(), Optional.empty(), PLAYED);
        Song unreadable =
                new Song(
                        "Odd",
                        "Someone",
                        Optional.empty(),
                        Optional.of(URI.create("https://x/1")),
                        PLAYED);
        SvgCardRenderer broken =
                new SvgCardRenderer(
                        url -> Optional.of("not an image".getBytes()), Optional.empty());
        MusicCard card =
                new MusicCard(
                        Optional.of(new Top(noCover, State.LAST_PLAYED)), List.of(unreadable));

        Document svg = parse(broken.render(card));

        assertThat(svg.getElementsByTagName("image").getLength()).isZero();
        assertThat(texts(broken.render(card)).stream().filter("♫"::equals).count()).isEqualTo(2);
    }

    @Test
    void drawsAFriendlyEmptyCard() {
        String svg = renderer.render(MusicCard.EMPTY);

        assertThat(texts(svg)).contains("Nothing played yet", "No other songs yet.");
        parse(svg);
    }

    @Test
    void leavesTheLogoOutWhenThereIsNone() {
        SvgCardRenderer noLogo = new SvgCardRenderer(covers, Optional.empty());

        Document svg = parse(noLogo.render(MusicCard.EMPTY));

        assertThat(svg.getElementsByTagName("image").getLength()).isZero();
        assertThat(texts(noLogo.render(MusicCard.EMPTY))).contains("Sonorune");
    }

    // --- nothing from a web page can break or inject markup ---

    @Test
    void escapesSongDetailsSoTheyCantInjectMarkup() {
        Song hostile =
                new Song(
                        "</text><script>alert(1)</script>",
                        "\"onload=\"evil()",
                        Optional.of("<a href='x'>&"),
                        Optional.empty(),
                        PLAYED);
        MusicCard card =
                new MusicCard(Optional.of(new Top(hostile, State.LISTENING_NOW)), List.of(hostile));

        String svg = renderer.render(card);
        Document parsed = parse(svg); // still valid XML

        assertThat(parsed.getElementsByTagName("script").getLength()).isZero();
        assertThat(parsed.getElementsByTagName("a").getLength())
                .isEqualTo(2); // only Sonorune's links
        assertThat(texts(svg)).anyMatch(text -> text.startsWith("</text><script>"));
    }

    @Test
    void survivesCharactersXmlDoesNotAllow() {
        Song odd =
                new Song(
                        "Bad\u0000 at Love\u0007",
                        "Halsey",
                        Optional.empty(),
                        Optional.empty(),
                        PLAYED);

        String svg =
                renderer.render(
                        new MusicCard(Optional.of(new Top(odd, State.LAST_PLAYED)), List.of()));

        assertThat(texts(svg)).contains("Bad at Love");
    }

    @Test
    void cutsLongTitlesToFitTheirColumn() {
        String longTitle = "x".repeat(100);
        Song song =
                new Song(longTitle, "y".repeat(100), Optional.empty(), Optional.empty(), PLAYED);

        List<String> texts =
                texts(
                        renderer.render(
                                new MusicCard(
                                        Optional.of(new Top(song, State.LAST_PLAYED)),
                                        List.of(song))));

        assertThat(texts).contains("x".repeat(SvgCardRenderer.TITLE_MAX - 3) + "...");
        assertThat(texts).contains("x".repeat(SvgCardRenderer.ROW_TITLE_MAX - 3) + "...");
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new SvgCardRenderer(null, Optional.empty()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new SvgCardRenderer(covers, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> renderer.render(null)).isInstanceOf(NullPointerException.class);
    }

    // --- helpers ---

    private static MusicCard fullCard(State state) {
        Song top =
                new Song(
                        "Run Away to Mars",
                        "Talk",
                        Optional.of("Run Away to Mars"),
                        Optional.of(COVER_URL),
                        PLAYED);
        List<Song> recent = new ArrayList<>();
        for (int i = 1; i <= MusicCard.RECENT_COUNT; i++) {
            recent.add(
                    new Song(
                            "Song " + i,
                            "Artist " + i,
                            Optional.of("Album " + i),
                            Optional.of(COVER_URL),
                            PLAYED));
        }
        return new MusicCard(Optional.of(new Top(top, state)), recent);
    }

    /** Parses with a hardened parser: no DOCTYPE, no external entities. */
    private static Document parse(String svg) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setNamespaceAware(false);
            return factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new AssertionError("not valid XML: " + e.getMessage(), e);
        }
    }

    /** The text content of every {@code <text>} element, in order. */
    private static List<String> texts(String svg) {
        NodeList nodes = parse(svg).getElementsByTagName("text");
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            texts.add(nodes.item(i).getTextContent());
        }
        return texts;
    }

    private static byte[] image(int width, int height, String format, Color color) {
        BufferedImage image =
                new BufferedImage(
                        width,
                        height,
                        format.equals("png")
                                ? BufferedImage.TYPE_INT_ARGB
                                : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.DARK_GRAY);
        g.fillOval(width / 4, height / 4, width / 2, height / 2); // some detail, like a real cover
        g.dispose();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
