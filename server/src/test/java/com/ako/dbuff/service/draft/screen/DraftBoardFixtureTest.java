package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.constant.data.AbilityConstant;
import com.ako.dbuff.service.constant.data.HeroesAbilityConstant;
import com.ako.dbuff.service.discord.icon.IconImages;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.IconMatcher.Match;
import com.ako.dbuff.service.replay.report.chart.SkillIconImages;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The recognition gate on a real draft screenshot. Needs {@code ~/dbuff-fixtures}; the screenshot,
 * the icons and the Windrun figures are never committed.
 */
@Tag("replay")
class DraftBoardFixtureTest {
  private static final Path FIXTURES = Path.of(System.getProperty("user.home"), "dbuff-fixtures");
  private static final Path DRAFT = FIXTURES.resolve("draft");
  private static final Path SCREENSHOT = DRAFT.resolve("pre-1.png");
  private static final String CDN = "https://cdn.cloudflare.steamstatic.com";
  private static final String HERO_ABILITIES_URL =
      "https://api.opendota.com/api/constants/hero_abilities";
  // The place of the ultimate in a hero's ability list.
  private static final int ULTIMATE_POSITION = 5;
  // Ogre Magi's list is longer, so his ultimate is one place further.
  private static final String ULTIMATE_ELSEWHERE = "ogre_magi_multicast";
  private static final int DOWNLOADS = 8;
  private static final Duration DOWNLOAD_LIMIT = Duration.ofSeconds(20);
  private static final ObjectMapper JSON =
      new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

  private static final Map<Long, Set<Long>> HERO_SKILLS = new HashMap<>();
  private static final Set<Long> ULTIMATES = new HashSet<>();
  private static final Map<Long, String> NAMES = new HashMap<>();
  private static final Map<Long, BufferedImage> ICONS = new LinkedHashMap<>();
  private static final Map<Long, IconSignature> SIGNATURES = new LinkedHashMap<>();

  @BeforeAll
  static void loadIcons() throws Exception {
    assumeTrue(Files.isRegularFile(SCREENSHOT), "no " + SCREENSHOT);
    Path constants = FIXTURES.resolve("replays");
    // Some keys name two abilities ("3060,1617"), so they stay text.
    Map<String, String> names =
        JSON.readValue(
            constants.resolve("constants-ability-ids.json").toFile(), new TypeReference<>() {});
    Map<String, AbilityConstant> abilities =
        JSON.readValue(
            constants.resolve("constants-abilities.json").toFile(), new TypeReference<>() {});
    for (JsonNode skill :
        JSON.readTree(FIXTURES.resolve("windrun/abilities.json").toFile())
            .at("/data/abilityStats")) {
      long id = skill.get("abilityId").asLong();
      if (skill.has("ownerHero") && names.containsKey(String.valueOf(id))) {
        HERO_SKILLS
            .computeIfAbsent(skill.get("ownerHero").asLong(), hero -> new HashSet<>())
            .add(id);
        NAMES.put(id, names.get(String.valueOf(id)));
      }
    }
    download(abilities);
    findUltimates();
    System.out.println("Icons: " + ICONS.size() + " of " + NAMES.size() + " skills");
  }

  @Test
  void recognises_the_screenshot() throws IOException {
    BufferedImage screenshot = ImageIO.read(SCREENSHOT.toFile());
    Reading reading = read(screenshot);
    writePicture(screenshot, reading);
    assertGate("png", reading);

    List<String> names =
        reading.pool().stream().map(cell -> NAMES.get(((Recognised) cell).skillId())).toList();
    JSON.writerWithDefaultPrettyPrinter()
        .writeValue(DRAFT.resolve("pre-1.expected.json").toFile(), names);
  }

  @Test
  void recognises_it_as_a_jpeg_of_quality_60() throws IOException {
    BufferedImage jpeg = asJpeg(ImageIO.read(SCREENSHOT.toFile()), 0.6f);

    Reading reading = read(jpeg);
    assertGate("jpeg 0.6", reading);
    assertSamePoolAsOriginal(reading);
  }

  @Test
  void recognises_it_scaled_to_1440p() throws IOException {
    BufferedImage large = scaled(ImageIO.read(SCREENSHOT.toFile()), 2560, 1440);

    Reading reading = read(large);
    assertGate("2560x1440", reading);
    assertSamePoolAsOriginal(reading);
  }

  private static void assertSamePoolAsOriginal(Reading reading) throws IOException {
    assertThat(reading.pool()).isEqualTo(read(ImageIO.read(SCREENSHOT.toFile())).pool());
  }

  private record Reading(
      List<Optional<Match>> ultimates, List<Optional<Match>> regulars, List<PoolCell> pool) {}

  private static Reading read(BufferedImage screenshot) {
    DraftScreenLayout layout =
        DraftScreenLayout.forSize(screenshot.getWidth(), screenshot.getHeight()).orElseThrow();
    List<Optional<Match>> ultimates =
        BoardReader.matches(screenshot, layout.ultimates(), SIGNATURES);
    List<Optional<Match>> regulars = BoardReader.matches(screenshot, layout.regulars(), SIGNATURES);
    return new Reading(
        ultimates, regulars, BoardReader.fit(ultimates, regulars, HERO_SKILLS, ULTIMATES));
  }

  /** The plain best matches alone must already make a pool: no structure rule, no limit. */
  private static void assertGate(String variant, Reading reading) {
    report(variant, reading);
    assertThat(reading.ultimates())
        .as("%s: kind of the ultimate cells", variant)
        .allMatch(match -> ULTIMATES.contains(match.orElseThrow().skillId()));
    assertThat(reading.regulars())
        .as("%s: kind of the regular cells", variant)
        .noneMatch(match -> ULTIMATES.contains(match.orElseThrow().skillId()));
    Set<Long> ultimateHeroes =
        reading.ultimates().stream()
            .flatMap(match -> owners(match.orElseThrow().skillId()).stream())
            .collect(Collectors.toSet());
    Set<Long> groupHeroes = new HashSet<>();
    for (int group = 0; group < 12; group++) {
      List<List<Long>> cells =
          reading.regulars().subList(group * 3, group * 3 + 3).stream()
              .map(match -> owners(match.orElseThrow().skillId()))
              .toList();
      List<Long> heroes =
          HERO_SKILLS.keySet().stream()
              .filter(hero -> cells.stream().filter(owners -> owners.contains(hero)).count() >= 2)
              .toList();
      assertThat(heroes).as("%s: hero of group %d", variant, group).hasSize(1);
      assertThat(cells)
          .as("%s: each cell of group %d is the hero's or a filler", variant, group)
          .allMatch(
              owners ->
                  owners.contains(heroes.getFirst())
                      || owners.stream().noneMatch(ultimateHeroes::contains));
      groupHeroes.add(heroes.getFirst());
    }
    assertThat(groupHeroes).as("%s: heroes of the groups", variant).hasSize(12);
    assertThat(reading.regulars().stream().map(match -> match.orElseThrow().skillId()).distinct())
        .as("%s: regular skills", variant)
        .hasSize(36);
    assertThat(
            reading.ultimates().stream()
                .flatMap(match -> owners(match.orElseThrow().skillId()).stream())
                .toList())
        .as("%s: heroes of the ultimates", variant)
        .containsExactlyInAnyOrderElementsOf(groupHeroes);
    assertThat(reading.pool())
        .as("%s: certain cells", variant)
        .hasSize(48)
        .allMatch(Recognised.class::isInstance);
  }

  private static void report(String variant, Reading reading) {
    List<Match> matches = new ArrayList<>();
    reading.ultimates().forEach(match -> match.ifPresent(matches::add));
    reading.regulars().forEach(match -> match.ifPresent(matches::add));
    System.out.printf(
        Locale.ROOT,
        "%s: %d matches, lowest score %.3f, lowest gap %.3f, certain cells %d%n",
        variant,
        matches.size(),
        matches.stream().mapToDouble(Match::score).min().orElse(0),
        matches.stream().mapToDouble(Match::gap).min().orElse(0),
        reading.pool().stream().filter(Recognised.class::isInstance).count());
  }

  private static List<Long> owners(long skillId) {
    return HERO_SKILLS.entrySet().stream()
        .filter(hero -> hero.getValue().contains(skillId))
        .map(Map.Entry::getKey)
        .toList();
  }

  /** Each cell beside its matched icon, to be checked by eye. */
  private static void writePicture(BufferedImage screenshot, Reading reading) throws IOException {
    DraftScreenLayout layout =
        DraftScreenLayout.forSize(screenshot.getWidth(), screenshot.getHeight()).orElseThrow();
    List<Box> cells = new ArrayList<>(layout.ultimates());
    cells.addAll(layout.regulars());
    List<Optional<Match>> matches = new ArrayList<>(reading.ultimates());
    matches.addAll(reading.regulars());
    int columns = 6;
    int tileWidth = 420;
    int tileHeight = 90;
    BufferedImage out =
        new BufferedImage(
            columns * tileWidth,
            (cells.size() + columns - 1) / columns * tileHeight,
            BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = out.createGraphics();
    graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
    for (int i = 0; i < cells.size(); i++) {
      int x = i % columns * tileWidth;
      int y = i / columns * tileHeight;
      Box cell = cells.get(i);
      graphics.drawImage(
          screenshot.getSubimage(cell.x(), cell.y(), cell.width(), cell.height()),
          x + 5,
          y + 5,
          80,
          80,
          null);
      Optional<Match> match = matches.get(i);
      if (match.isPresent()) {
        graphics.drawImage(ICONS.get(match.get().skillId()), x + 90, y + 5, 80, 80, null);
        graphics.setColor(Color.WHITE);
        graphics.drawString(NAMES.get(match.get().skillId()), x + 176, y + 30);
        graphics.drawString(
            String.format(
                Locale.ROOT, "#%d score %.3f gap %.3f", i, match.get().score(), match.get().gap()),
            x + 176,
            y + 55);
      }
    }
    graphics.dispose();
    Path target = DRAFT.resolve("out/board-pre-1.png");
    Files.createDirectories(target.getParent());
    ImageIO.write(out, "png", target.toFile());
  }

  private static void findUltimates() throws Exception {
    Path cached = DRAFT.resolve("hero-abilities.json");
    byte[] bytes;
    try (var client = HttpClient.newBuilder().connectTimeout(DOWNLOAD_LIMIT).build()) {
      bytes = cachedDownload(client, cached, HERO_ABILITIES_URL).orElseThrow();
    }
    Map<String, HeroesAbilityConstant> kits = JSON.readValue(bytes, new TypeReference<>() {});
    Set<String> ultimateNames =
        kits.values().stream()
            .filter(kit -> kit.getAbilities().size() > ULTIMATE_POSITION)
            .map(kit -> kit.getAbilities().get(ULTIMATE_POSITION))
            .collect(Collectors.toSet());
    NAMES.forEach(
        (id, name) -> {
          if (ultimateNames.contains(name) || ULTIMATE_ELSEWHERE.equals(name)) {
            ULTIMATES.add(id);
          }
        });
  }

  private static void download(Map<String, AbilityConstant> abilities) throws Exception {
    Path directory = Files.createDirectories(DRAFT.resolve("icons"));
    Map<Long, Future<Optional<byte[]>>> pending = new LinkedHashMap<>();
    try (var client = HttpClient.newBuilder().connectTimeout(DOWNLOAD_LIMIT).build();
        var pool = Executors.newFixedThreadPool(DOWNLOADS)) {
      NAMES.forEach(
          (id, name) ->
              pending.put(
                  id,
                  pool.submit(
                      () -> {
                        Path cached = directory.resolve(name + ".png");
                        Optional<byte[]> found = icon(client, cached, abilities.get(name));
                        // As SkillIconImages does: a draft variant may have its base icon only.
                        return found.isPresent() || !name.endsWith("_ad")
                            ? found
                            : icon(client, cached, abilities.get(name.replaceFirst("_ad$", "")));
                      })));
      for (Map.Entry<Long, Future<Optional<byte[]>>> entry : pending.entrySet()) {
        Optional<byte[]> bytes = entry.getValue().get();
        if (bytes.isEmpty()) {
          continue;
        }
        // The same size as the icons the application keeps.
        BufferedImage icon =
            ImageIO.read(
                new ByteArrayInputStream(
                    IconImages.toSquarePng(bytes.get(), SkillIconImages.SIZE_PX)));
        ICONS.put(entry.getKey(), icon);
        IconSignature.of(icon).ifPresent(signature -> SIGNATURES.put(entry.getKey(), signature));
      }
    }
  }

  private static Optional<byte[]> icon(HttpClient client, Path cached, AbilityConstant ability)
      throws IOException, InterruptedException, ExecutionException, TimeoutException {
    if (ability == null || ability.getImg() == null) {
      return Optional.empty();
    }
    return cachedDownload(client, cached, CDN + ability.getImg());
  }

  private static Optional<byte[]> cachedDownload(HttpClient client, Path cached, String url)
      throws IOException, InterruptedException, ExecutionException, TimeoutException {
    if (Files.isRegularFile(cached)) {
      return Optional.of(Files.readAllBytes(cached));
    }
    var exchange =
        client.sendAsync(
            HttpRequest.newBuilder(URI.create(url)).build(),
            HttpResponse.BodyHandlers.ofByteArray());
    HttpResponse<byte[]> response;
    try {
      response = exchange.get(DOWNLOAD_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      // Closing the client would otherwise wait for the stalled exchange.
      exchange.cancel(true);
      throw e;
    }
    if (response.statusCode() != 200) {
      return Optional.empty();
    }
    Files.write(cached, response.body());
    return Optional.of(response.body());
  }

  private static BufferedImage asJpeg(BufferedImage image, float quality) throws IOException {
    BufferedImage rgb = scaled(image, image.getWidth(), image.getHeight());
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
    try (ImageOutputStream stream = ImageIO.createImageOutputStream(bytes)) {
      writer.setOutput(stream);
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(quality);
      writer.write(null, new IIOImage(rgb, null, null), param);
    } finally {
      writer.dispose();
    }
    return ImageIO.read(new ByteArrayInputStream(bytes.toByteArray()));
  }

  private static BufferedImage scaled(BufferedImage image, int width, int height) {
    BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = out.createGraphics();
    graphics.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    graphics.drawImage(image, 0, 0, width, height, null);
    graphics.dispose();
    return out;
  }
}
