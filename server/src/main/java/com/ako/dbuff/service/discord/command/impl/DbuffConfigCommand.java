package com.ako.dbuff.service.discord.command.impl;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.dao.repo.PlayerRepo;
import com.ako.dbuff.resources.model.DbufInstanceConfigResponse;
import com.ako.dbuff.resources.model.InstanceSettingsResponse;
import com.ako.dbuff.resources.model.PlayerInfo;
import com.ako.dbuff.resources.model.RegisterInstanceRequest;
import com.ako.dbuff.resources.model.UpdateInstanceRequest;
import com.ako.dbuff.service.constant.GameModeResolver;
import com.ako.dbuff.service.discord.ChannelReadinessService;
import com.ako.dbuff.service.discord.command.AsyncReply;
import com.ako.dbuff.service.discord.command.CommandContext;
import com.ako.dbuff.service.discord.command.CommandRegistry;
import com.ako.dbuff.service.discord.command.DbuffCommand;
import com.ako.dbuff.service.discord.command.PlayerIdParser;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver;
import com.ako.dbuff.service.instance.DbufInstanceConfigService;
import com.ako.dbuff.service.player.PlayerRegistry;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * {@code /dbuff} — instance configuration, replacing the {@code !dbuf} text commands.
 *
 * <p>All subcommands live in one class because {@link CommandRegistry} keys commands by root name
 * and Discord rejects two definitions sharing a name. Each subcommand delegates to a small private
 * method to keep this readable.
 */
@Slf4j
@Component
public class DbuffConfigCommand implements DbuffCommand {

  private static final int EMBED_COLOR = 0x00AE86;

  /** Subcommands that change configuration; the rest only read it. */
  private static final Set<String> MANAGE_ONLY =
      Set.of("register", "add", "remove", "link", "modes", "deactivate");

  private final DbufInstanceConfigService instanceConfigService;
  private final PlayerReferenceResolver playerResolver;
  private final PlayerRepo playerRepo;
  private final PlayerRegistry playerRegistry;
  private final ChannelReadinessService channelReadiness;
  private final CommandRegistry registry;

  public DbuffConfigCommand(
      DbufInstanceConfigService instanceConfigService,
      PlayerReferenceResolver playerResolver,
      PlayerRepo playerRepo,
      PlayerRegistry playerRegistry,
      ChannelReadinessService channelReadiness,
      @Lazy CommandRegistry registry) {
    this.instanceConfigService = instanceConfigService;
    this.playerResolver = playerResolver;
    this.playerRepo = playerRepo;
    this.playerRegistry = playerRegistry;
    this.channelReadiness = channelReadiness;
    // Lazy because the registry collects every DbuffCommand, including this one.
    this.registry = registry;
  }

  @Override
  public String getName() {
    return "dbuff";
  }

  @Override
  public List<String> getTextAliases() {
    return List.of("dbuf");
  }

  @Override
  public SlashCommandData getDefinition() {
    return Commands.slash("dbuff", "Configure match tracking for this channel")
        .addSubcommands(
            new SubcommandData("register", "Register this channel for match tracking")
                .addOptions(
                    new OptionData(OptionType.STRING, "player", "Player to track", true, true),
                    new OptionData(OptionType.STRING, "name", "Name for this instance", false),
                    new OptionData(OptionType.STRING, "mode", "Game mode to track", false, true)),
            new SubcommandData("status", "Show this channel's configuration"),
            new SubcommandData("add", "Add a player to tracking")
                .addOptions(
                    new OptionData(OptionType.STRING, "player", "Player to add", true, true),
                    new OptionData(
                        OptionType.USER,
                        "user",
                        "Discord account to link at the same time",
                        false)),
            new SubcommandData("remove", "Remove a player from tracking")
                .addOptions(
                    new OptionData(OptionType.STRING, "player", "Player to remove", true, true)),
            new SubcommandData("link", "Link a Discord account to a tracked player")
                .addOptions(
                    new OptionData(OptionType.STRING, "player", "Tracked player", true, true),
                    new OptionData(OptionType.USER, "user", "Discord account", true)),
            new SubcommandData("modes", "Add or remove a tracked game mode")
                .addOptions(
                    new OptionData(OptionType.STRING, "mode", "Game mode", true, true),
                    new OptionData(OptionType.BOOLEAN, "remove", "Remove instead of add", false)),
            new SubcommandData("settings", "Show or change this channel's report settings")
                .addOptions(
                    new OptionData(
                        OptionType.BOOLEAN, "ai_summary", "Post the AI match summary", false),
                    new OptionData(
                        OptionType.BOOLEAN,
                        "replay_report",
                        "Post the replay analysis in the match thread",
                        false),
                    new OptionData(
                        OptionType.BOOLEAN,
                        "ask",
                        "Answer questions from the focus group in threads",
                        false),
                    new OptionData(
                            OptionType.STRING,
                            "detail",
                            "How much each match report includes",
                            false)
                        .addChoice("Minimal - Dotabuff link (and AI summary)", "minimal")
                        .addChoice("Standard - plus items and abilities", "standard")
                        .addChoice("Full - everything", "full"),
                    new OptionData(
                        OptionType.STRING,
                        "quiet_hours",
                        "Pause match checks, e.g. 01:00-09:00, off, or default",
                        false),
                    new OptionData(
                        OptionType.STRING,
                        "timezone",
                        "Timezone the quiet hours use, e.g. Europe/Kyiv",
                        false,
                        true),
                    new OptionData(
                        OptionType.STRING,
                        "game_mode",
                        "Default game mode for /stats and /hero",
                        false,
                        true),
                    new OptionData(
                        OptionType.STRING,
                        "sections",
                        "Replay sections posted automatically, none, or default for the server's",
                        false,
                        true),
                    new OptionData(
                        OptionType.STRING,
                        "items",
                        "Item categories or items analysed, or all",
                        false,
                        true),
                    new OptionData(
                        OptionType.STRING,
                        "language",
                        "Language of the AI reasons, or default for the server's",
                        false)),
            new SubcommandData("deactivate", "Stop tracking in this channel"),
            new SubcommandData("help", "List every command"));
  }

  @Override
  public Map<String, String> parseTextArguments(String alias, String subcommand, String arguments) {
    Map<String, String> options = new HashMap<>();
    if (arguments == null || arguments.isBlank()) {
      return options;
    }

    // Legacy forms put the player list first and flags after: `111 222 --modes 22 --name Squad`.
    String[] tokens = arguments.trim().split("\\s+");
    StringBuilder players = new StringBuilder();
    String flag = null;
    StringBuilder flagValue = new StringBuilder();

    for (String token : tokens) {
      if (token.startsWith("--")) {
        storeFlag(options, flag, flagValue);
        flag = token.substring(2).toLowerCase();
        flagValue.setLength(0);
      } else if (flag != null) {
        if (flagValue.length() > 0) {
          flagValue.append(' ');
        }
        flagValue.append(token);
      } else {
        if (players.length() > 0) {
          players.append(',');
        }
        players.append(token);
      }
    }
    storeFlag(options, flag, flagValue);

    if (players.length() > 0) {
      options.put("player", players.toString());
    }
    return options;
  }

  private void storeFlag(Map<String, String> options, String flag, StringBuilder value) {
    if (flag == null || value.length() == 0) {
      return;
    }
    // `--modes` was plural in the legacy syntax; the option is `mode`.
    options.put(flag.equals("modes") ? "mode" : flag, value.toString());
  }

  @Override
  public void execute(String subcommand, CommandContext context) {
    String resolved = subcommand == null ? "help" : subcommand;
    if (MANAGE_ONLY.contains(resolved) && !context.invokerCanManageChannel()) {
      context.replyEphemeral(
          "❌ Changing tracking needs the **Manage Channel** permission on this channel"
              + " (or Manage Server).");
      return;
    }
    switch (resolved) {
      case "register" -> register(context);
      case "status" -> status(context);
      case "add" -> addPlayer(context);
      case "remove" -> removePlayer(context);
      case "link" -> link(context);
      case "modes" -> modes(context);
      case "settings" -> settings(context);
      case "deactivate" -> deactivate(context);
      default -> help(context);
    }
  }

  private void register(CommandContext context) {
    List<String> playerRefs = context.getOptionAsList("player");
    if (playerRefs.isEmpty()) {
      context.replyEphemeral("❌ Provide at least one player to track.");
      return;
    }

    PlayerIdParser.Result parsed = PlayerIdParser.parseAll(playerRefs);
    if (parsed.ids().isEmpty() || !parsed.invalid().isEmpty()) {
      context.replyEphemeral(invalidPlayerMessage(playerRefs, parsed));
      return;
    }
    Set<Long> playerIds = parsed.ids();

    List<String> problems = channelReadiness.findProblems(context.getParentChannelId());
    if (!problems.isEmpty()) {
      context.replyEphemeral(
          "❌ This channel is not ready for reports:\n- "
              + String.join("\n- ", problems)
              + "\nFix that, then run `/dbuff register` again.");
      return;
    }

    String mode = context.getOption("mode");
    RegisterInstanceRequest request =
        RegisterInstanceRequest.builder()
            .playerIds(playerIds)
            .gameModes(mode == null || mode.isBlank() ? null : Set.of(mode))
            .discordChannelId(context.getParentChannelId())
            .discordGuildId(context.getGuildId().orElse(null))
            .name(context.getOption("name"))
            .build();

    try {
      DbufInstanceConfigResponse response = instanceConfigService.register(request);
      AsyncReply reply = context.acknowledge("✅ Registered this channel.", "dbuff: register");
      reply.postEmbed(registrationEmbed(response));
    } catch (IllegalStateException e) {
      context.replyEphemeral(
          "❌ This channel already has a registered instance. Use `/dbuff status` to view it.");
    } catch (IllegalArgumentException e) {
      context.replyEphemeral("❌ " + e.getMessage());
    }
  }

  private void status(CommandContext context) {
    Optional<DbufInstanceConfigResponse> config = currentInstance(context);
    if (config.isEmpty()) {
      context.replyEphemeral(
          "ℹ️ No instance registered for this channel. Use `/dbuff register` to start.");
      return;
    }
    AsyncReply reply = context.acknowledge("📊 Fetching configuration…", "dbuff: status");
    reply.postEmbed(
        new EmbedBuilder(configEmbed("📊 Instance Configuration", config.get()))
            .addField(
                "Settings",
                describeSettings(config.get().getSettings()) + "\nChange with `/dbuff settings`.",
                false)
            .build());
    channelReadiness
        .findProblems(context.getParentChannelId())
        .forEach(problem -> reply.post("⚠️ " + problem));
  }

  private void addPlayer(CommandContext context) {
    Optional<DbufInstanceConfigResponse> config = currentInstance(context);
    if (config.isEmpty()) {
      context.replyEphemeral("❌ No instance registered. Use `/dbuff register` first.");
      return;
    }

    List<String> playerRefs = context.getOptionAsList("player");
    PlayerIdParser.Result parsed = PlayerIdParser.parseAll(playerRefs);
    if (parsed.ids().isEmpty() || !parsed.invalid().isEmpty()) {
      context.replyEphemeral(invalidPlayerMessage(playerRefs, parsed));
      return;
    }
    Set<Long> playerIds = parsed.ids();

    DbufInstanceConfigResponse updated =
        instanceConfigService.update(
            config.get().getId(), UpdateInstanceRequest.builder().addPlayerIds(playerIds).build());

    AsyncReply reply = context.acknowledge("✅ Adding player…", "dbuff: add player");

    context
        .getOptionAsUserId("user")
        .ifPresent(
            discordUserId ->
                playerIds.forEach(playerId -> reply.post(linkAccount(playerId, discordUserId))));

    reply.postEmbed(configEmbed("✅ Players Added", updated));
  }

  private void removePlayer(CommandContext context) {
    Optional<DbufInstanceConfigResponse> config = currentInstance(context);
    if (config.isEmpty()) {
      context.replyEphemeral("❌ No instance registered. Use `/dbuff register` first.");
      return;
    }

    PlayerReferenceResolver.Resolution resolution =
        playerResolver.resolve(context.getParentChannelId(), context.getOptionAsList("player"));
    if (resolution.hasUnresolved()) {
      context.replyEphemeral(unresolvedMessage(context, resolution));
      return;
    }
    if (resolution.isEmpty()) {
      context.replyEphemeral("❌ Provide a player to remove.");
      return;
    }

    Set<Long> playerIds =
        resolution.players().stream()
            .map(PlayerReferenceResolver.ResolvedPlayer::accountId)
            .collect(Collectors.toSet());

    DbufInstanceConfigResponse updated =
        instanceConfigService.update(
            config.get().getId(),
            UpdateInstanceRequest.builder().removePlayerIds(playerIds).build());

    AsyncReply reply = context.acknowledge("✅ Removing player…", "dbuff: remove player");
    reply.postEmbed(configEmbed("✅ Players Removed", updated));
  }

  private void link(CommandContext context) {
    Optional<String> discordUserId = context.getOptionAsUserId("user");
    if (discordUserId.isEmpty()) {
      context.replyEphemeral("❌ Mention the Discord account to link.");
      return;
    }

    PlayerReferenceResolver.Resolution resolution =
        playerResolver.resolve(context.getParentChannelId(), context.getOptionAsList("player"));
    if (resolution.hasUnresolved()) {
      context.replyEphemeral(unresolvedMessage(context, resolution));
      return;
    }
    if (resolution.isEmpty()) {
      context.replyEphemeral("❌ Provide the player to link.");
      return;
    }

    AsyncReply reply = context.acknowledge("🔗 Linking…", "dbuff: link");
    resolution
        .players()
        .forEach(player -> reply.post(linkAccount(player.accountId(), discordUserId.get())));
  }

  private void modes(CommandContext context) {
    Optional<DbufInstanceConfigResponse> config = currentInstance(context);
    if (config.isEmpty()) {
      context.replyEphemeral("❌ No instance registered. Use `/dbuff register` first.");
      return;
    }

    String mode = context.getOption("mode");
    if (mode == null || mode.isBlank()) {
      context.replyEphemeral("❌ Provide a game mode.");
      return;
    }

    boolean remove = "true".equalsIgnoreCase(context.getOption("remove"));
    UpdateInstanceRequest request =
        remove
            ? UpdateInstanceRequest.builder().removeGameModes(Set.of(mode)).build()
            : UpdateInstanceRequest.builder().addGameModes(Set.of(mode)).build();

    try {
      DbufInstanceConfigResponse updated =
          instanceConfigService.update(config.get().getId(), request);
      AsyncReply reply = context.acknowledge("✅ Updating game modes…", "dbuff: modes");
      reply.postEmbed(configEmbed(remove ? "✅ Game Mode Removed" : "✅ Game Mode Added", updated));
    } catch (IllegalArgumentException e) {
      context.replyEphemeral("❌ " + e.getMessage());
    }
  }

  private void settings(CommandContext context) {
    Optional<DbufInstanceConfigResponse> config = currentInstance(context);
    if (config.isEmpty()) {
      context.replyEphemeral("❌ No instance registered. Use `/dbuff register` first.");
      return;
    }

    Boolean aiSummary = parseSwitch(context.getOption("ai_summary"));
    Boolean replayReport = parseSwitch(context.getOption("replay_report"));
    Boolean ask = parseSwitch(context.getOption("ask"));
    if (unreadableSwitch(context, "ai_summary", aiSummary)
        || unreadableSwitch(context, "replay_report", replayReport)
        || unreadableSwitch(context, "ask", ask)) {
      return;
    }

    List<String> modes = context.getOptionAsList("game_mode");
    UpdateInstanceRequest request =
        UpdateInstanceRequest.builder()
            .aiSummaryEnabled(aiSummary)
            .replayReportEnabled(replayReport)
            .askEnabled(ask)
            .reportDetail(context.getOption("detail"))
            .quietHours(context.getOption("quiet_hours"))
            .timezone(context.getOption("timezone"))
            .sections(context.getOption("sections"))
            .itemCategories(context.getOption("items"))
            .language(context.getOption("language"))
            .defaultGameModes(modes.isEmpty() ? null : new LinkedHashSet<>(modes))
            .build();

    DbufInstanceConfigResponse current = config.get();
    String title = "⚙️ Channel Settings";
    if (request.hasSettingsChange()) {
      // Viewing is open to everyone; only a change needs the permission.
      if (!context.invokerCanManageChannel()) {
        context.replyEphemeral(
            "❌ Changing settings needs the **Manage Channel** permission on this channel"
                + " (or Manage Server).");
        return;
      }
      try {
        current = instanceConfigService.update(current.getId(), request);
        title = "✅ Settings Updated";
      } catch (IllegalArgumentException e) {
        context.replyEphemeral("❌ " + e.getMessage());
        return;
      }
    }

    AsyncReply reply = context.acknowledge("⚙️ Channel settings", "dbuff: settings");
    reply.postEmbed(
        new EmbedBuilder()
            .setTitle(title)
            .setDescription(describeSettings(current.getSettings()))
            .setColor(EMBED_COLOR)
            .build());
  }

  /** Tells the user an option they gave is not a switch; true when it was refused. */
  private static boolean unreadableSwitch(CommandContext context, String option, Boolean parsed) {
    if (context.getOption(option) == null || parsed != null) {
      return false;
    }
    context.replyEphemeral(
        "❌ Could not read `"
            + option
            + "` value `"
            + context.getOption(option)
            + "`. Use true or false.");
    return true;
  }

  /** True/on/yes/1 and false/off/no/0, since the text surface passes the raw word through. */
  private static Boolean parseSwitch(String raw) {
    if (raw == null) {
      return null;
    }
    return switch (raw.trim().toLowerCase()) {
      case "true", "on", "yes", "1" -> Boolean.TRUE;
      case "false", "off", "no", "0" -> Boolean.FALSE;
      default -> null;
    };
  }

  private String describeSettings(InstanceSettingsResponse settings) {
    if (settings == null) {
      return "Defaults for everything.";
    }
    String modes =
        settings.getDefaultGameModes().isEmpty()
            ? "Ability Draft (default)"
            : settings.getDefaultGameModes().stream()
                .map(mode -> GameModeResolver.prettyName(mode, mode))
                .collect(Collectors.joining(", "));
    return "**AI summary:** "
        + (settings.isAiSummaryEnabled() ? "on" : "off")
        + "\n**Replay analysis:** "
        + (settings.isReplayReportEnabled() ? "on" : "off")
        + "\n**Ask:** "
        + (settings.isAskEnabled() ? "on" : "off")
        + "\n**Report detail:** "
        + settings.getReportDetail().toLowerCase()
        + "\n**Quiet hours:** "
        + settings.getQuietHours()
        + "\n**Timezone:** "
        + settings.getTimezone()
        + "\n**Default game mode:** "
        + modes
        + "\n**Replay sections:** "
        + settings.getSections()
        + "\n**Item categories:** "
        + settings.getItemCategories()
        + "\n**AI language:** "
        + settings.getLanguage();
  }

  private void deactivate(CommandContext context) {
    Optional<DbufInstanceConfigResponse> config = currentInstance(context);
    if (config.isEmpty()) {
      context.replyEphemeral("❌ No instance registered for this channel.");
      return;
    }

    instanceConfigService.deactivate(config.get().getId());
    AsyncReply reply = context.acknowledge("⏹️ Deactivating…", "dbuff: deactivate");
    reply.post("✅ Instance deactivated. Use `/dbuff register` to start tracking again.");
  }

  private void help(CommandContext context) {
    AsyncReply reply = context.acknowledge("📖 Commands:", "dbuff: help");
    reply.postEmbed(registry.buildHelpEmbed());
  }

  /**
   * Links a tracked player to a Discord account.
   *
   * @return a human-readable outcome for the thread
   */
  private String linkAccount(Long accountId, String discordUserId) {
    Optional<PlayerDomain> linked = playerRegistry.link(accountId, discordUserId);
    if (linked.isEmpty()) {
      return "⚠️ Player `"
          + accountId
          + "` is not in the database yet — link again after their first tracked match.";
    }
    log.info("Linked player {} to Discord user {}", accountId, discordUserId);
    return "🔗 Linked **" + linked.get().getName() + "** to <@" + discordUserId + ">.";
  }

  private Optional<DbufInstanceConfigResponse> currentInstance(CommandContext context) {
    return instanceConfigService.getByDiscordChannelId(context.getParentChannelId());
  }

  /**
   * Why a {@code player:} entry was refused. Names the entries that failed rather than the whole
   * input, because dropping them and tracking the rest would answer a different request than the
   * one made.
   */
  private String invalidPlayerMessage(List<String> references, PlayerIdParser.Result parsed) {
    List<String> failed = parsed.invalid().isEmpty() ? references : parsed.invalid();
    return "❌ Could not read a player from `"
        + String.join("`, `", failed)
        + "`. Pick one from the autocomplete list, or paste an account ID, a Steam64 ID, or an"
        + " OpenDota, Dotabuff or Stratz profile link.";
  }

  private String unresolvedMessage(
      CommandContext context, PlayerReferenceResolver.Resolution resolution) {
    StringBuilder message = new StringBuilder("❌ Could not find: ");
    List<String> parts =
        resolution.unresolved().stream()
            .map(
                unknown ->
                    "`"
                        + unknown
                        + "`"
                        + playerResolver
                            .suggest(context.getParentChannelId(), unknown)
                            .map(suggestion -> " (did you mean `" + suggestion + "`?)")
                            .orElse(""))
            .toList();
    return message.append(String.join(", ", parts)).toString();
  }

  private MessageEmbed registrationEmbed(DbufInstanceConfigResponse response) {
    return new EmbedBuilder(configEmbed("✅ Registration Successful", response))
        .addField(
            "Next steps",
            "• `/dbuff add` — add the rest of the group\n"
                + "• `/dbuff link` — connect players to Discord accounts\n"
                + "• `/stats` — see how the group is doing\n"
                + "• Replay analysis follows each report into its thread; turn it off with"
                + " `/dbuff settings replay_report:false`\n"
                + "Past matches are imported quietly; reports start with your next game.",
            false)
        .build();
  }

  private MessageEmbed configEmbed(String title, DbufInstanceConfigResponse config) {
    return new EmbedBuilder()
        .setTitle(title)
        .addField("Instance ID", config.getId(), false)
        .addField("Name", config.getName() == null ? "Not set" : config.getName(), true)
        .addField(
            "Status", Boolean.TRUE.equals(config.getActive()) ? "✅ Active" : "❌ Inactive", true)
        .addField("Players", formatPlayers(config.getPlayers()), false)
        .addField(
            "Game Modes",
            config.getGameModes() == null || config.getGameModes().isEmpty()
                ? "All modes"
                : config.getGameModes().toString(),
            false)
        .setColor(EMBED_COLOR)
        .build();
  }

  private String formatPlayers(Set<PlayerInfo> players) {
    if (players == null || players.isEmpty()) {
      return "None";
    }
    return players.stream().map(player -> formatPlayer(player)).collect(Collectors.joining(", "));
  }

  /** Renders a player, appending the Discord mention when one is linked. */
  private String formatPlayer(PlayerInfo player) {
    String base = player.getName() + " (" + player.getId() + ")";
    if (player.getId() == null) {
      return base;
    }
    return playerRepo.findByAccountIds(List.of(player.getId())).stream()
        .map(PlayerDomain::getDiscordUserId)
        .filter(id -> id != null && !id.isBlank())
        .findFirst()
        .map(id -> base + " — <@" + id + ">")
        .orElse(base);
  }
}
