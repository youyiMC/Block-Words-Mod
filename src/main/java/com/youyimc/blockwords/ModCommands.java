package com.youyimc.blockwords;

import java.util.List;
import java.util.Optional;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /blockwords} 指令系统（需 OP 权限）。
 *
 * <p>子命令：{@code reload}、{@code ban <玩家>}、{@code unban <玩家>}、{@code list}。</p>
 *
 * <p>NeoForge 1.21.1 未内置权限节点系统，因此默认按 OP 等级 2 判断权限；
 * 下方各权限节点常量（如 {@code blockedwords.reload}）可供接入权限插件时使用。</p>
 */
@EventBusSubscriber(modid = BlockedWords.MODID)
public final class ModCommands {
    public static final String PERM_RELOAD = "blockedwords.reload";
    public static final String PERM_BAN = "blockedwords.ban";
    public static final String PERM_UNBAN = "blockedwords.unban";
    public static final String PERM_LIST = "blockedwords.list";

    /** 默认所需 OP 等级（控制台/RCON 权限等级为 4，同样通过）。 */
    private static final int REQUIRED_OP_LEVEL = 2;

    private ModCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(
                Commands.literal("blockwords")
                        .then(Commands.literal("reload")
                                .requires(src -> hasPermission(src, PERM_RELOAD))
                                .executes(ModCommands::reload))
                        .then(Commands.literal("ban")
                                .requires(src -> hasPermission(src, PERM_BAN))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                ctx.getSource().getServer().getPlayerNames(), builder))
                                        .executes(ModCommands::ban)))
                        .then(Commands.literal("unban")
                                .requires(src -> hasPermission(src, PERM_UNBAN))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                Config.getBannedPlayers(), builder))
                                        .executes(ModCommands::unban)))
                        .then(Commands.literal("list")
                                .requires(src -> hasPermission(src, PERM_LIST))
                                .executes(ModCommands::list)));
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            Config.reload();
            ChatHandler.reload();
            source.sendSuccess(() -> Component.translatable("blockedwords.command.reload.success"), true);
            BlockedWords.LOGGER.info("[BlockedWords] {} 已热加载配置", source.getTextName());
        } catch (Exception e) {
            source.sendFailure(Component.translatable("blockedwords.command.reload.failure"));
            BlockedWords.LOGGER.error("[BlockedWords] 热加载配置失败", e);
        }
        return 1;
    }

    private static int ban(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String input = StringArgumentType.getString(context, "player").trim();
        String resolved = resolvePlayerName(source.getServer(), input);
        if (Config.ban(resolved)) {
            source.sendSuccess(() -> Component.translatable("blockedwords.command.ban.success", resolved), true);
            BlockedWords.LOGGER.info("[BlockedWords] {} BAN 了玩家 {}", source.getTextName(), resolved);
        } else {
            source.sendSuccess(() -> Component.translatable("blockedwords.command.ban.already", resolved), false);
        }
        return 1;
    }

    private static int unban(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String input = StringArgumentType.getString(context, "player").trim();
        if (Config.unban(input)) {
            source.sendSuccess(() -> Component.translatable("blockedwords.command.unban.success", input), true);
            BlockedWords.LOGGER.info("[BlockedWords] {} 解除了玩家 {} 的 BAN", source.getTextName(), input);
        } else {
            source.sendFailure(Component.translatable("blockedwords.command.unban.notfound", input));
        }
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        List<String> words = Config.getBlockedWords();
        List<String> replacements = Config.getReplacementTexts();

        // 按需求只显示屏蔽词与替换文本，不显示 BAN 列表
        source.sendSuccess(() -> Component.translatable("blockedwords.command.list.header"), false);
        source.sendSuccess(() -> Component.translatable("blockedwords.command.list.mode",
                Config.isWordMode() ? "word" : "sentence"), false);
        source.sendSuccess(() -> words.isEmpty()
                ? Component.translatable("blockedwords.command.list.words.empty")
                : Component.translatable("blockedwords.command.list.words", String.join(", ", words)), false);
        source.sendSuccess(() -> Component.translatable("blockedwords.command.list.replacements",
                String.join(", ", replacements)), false);
        return 1;
    }

    /**
     * 权限检查：NeoForge 1.21.1 无内置权限节点，默认要求 OP 等级 2。
     * 控制台 / RCON 的权限等级为 4，同样通过。
     */
    private static boolean hasPermission(CommandSourceStack source, String permissionNode) {
        return source.hasPermission(REQUIRED_OP_LEVEL);
    }

    /** 将输入的玩家名解析为规范名称（在线玩家优先，其次档案缓存，最后原样返回）。 */
    private static String resolvePlayerName(MinecraftServer server, String input) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(input);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        if (server.getProfileCache() != null) {
            Optional<GameProfile> profile = server.getProfileCache().get(input);
            if (profile.isPresent()) {
                return profile.get().getName();
            }
        }
        return input;
    }
}
