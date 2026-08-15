package com.youyimc.blockwords;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 服务端配置文件（{@code server-config}）。
 *
 * <p>所有屏蔽逻辑都在服务端执行，因此使用 {@code SERVER} 类型配置。
 * 配置文件保存在世界目录下的 {@code serverconfig/blockedwords-server.toml}。</p>
 */
public final class Config {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    /** 屏蔽策略：{@code word} = 仅替换命中的敏感词；{@code sentence} = 整句话替换。 */
    public static final ModConfigSpec.ConfigValue<String> REPLACE_MODE = BUILDER
            .comment("过滤策略。",
                    "  \"word\"     - 只替换命中的敏感词（每个命中独立随机替换）。",
                    "  \"sentence\" - 一旦命中任何敏感词，整条消息替换为一个随机文本。")
            .define("replaceMode", "word",
                    obj -> obj instanceof String s && (s.equals("word") || s.equals("sentence")));

    /** 替换文本池：触发屏蔽时从中随机选取一个。 */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> REPLACEMENT_TEXTS = BUILDER
            .comment("替换文本池。触发屏蔽时随机选取一个作为替换内容。")
            .defineListAllowEmpty("replacementTexts", List.of("***", "🔞", "已屏蔽"), () -> "***",
                    obj -> obj instanceof String);

    /** 敏感词/短语列表（完全匹配，防误报）。 */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BLOCKED_WORDS = BUILDER
            .comment("敏感词/短语列表（完全匹配，宁可多填词也不要误报）。",
                    "  中文：短语内所有字连续出现即命中（如 \"傻逼\" 不会命中 \"傻大逼\"）。",
                    "  英文/拉丁：整词匹配（如 \"fuck\" 不会命中 \"fucker\"），不区分大小写。",
                    "  含空格的词组（如 \"fuck you\"）必须整个词组完全一致才命中。")
            .defineListAllowEmpty("blockedWords", List.of("傻逼", "fuck you", "nigger"), () -> "badword",
                    obj -> obj instanceof String);

    /** 被 BAN 玩家列表：由 {@code /blockwords ban|unban} 动态维护并自动保存。 */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BAN_LIST = BUILDER
            .comment("被 BAN 的玩家列表（存玩家名或 UUID），其聊天消息仅本人可见。",
                    "该列表由 /blockwords ban|unban 指令动态维护并自动保存，一般无需手动编辑。")
            .defineListAllowEmpty("banList", List.of(), () -> "", obj -> obj instanceof String);

    /** 被 BAN 玩家发消息时，其他玩家看到的内容；留空表示其他玩家完全看不到。 */
    public static final ModConfigSpec.ConfigValue<String> BANNED_MESSAGE_PLACEHOLDER = BUILDER
            .comment("被 BAN 玩家发消息时，其他玩家看到的内容。",
                    "留空则其他玩家完全看不到其消息。")
            .define("bannedMessagePlaceholder", "");

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** 运行时缓存，避免每次聊天都从配置对象取值。 */
    private static volatile boolean wordMode = true;
    private static volatile List<String> replacementTexts = List.of("***");
    private static volatile List<String> blockedWords = List.of();
    private static volatile String bannedPlaceholder = "";
    private static final Set<String> bannedPlayers = new CopyOnWriteArraySet<>();
    private static volatile ModConfig serverConfig = null;

    private Config() {}

    /** 从配置对象读取最新值到运行时缓存（配置加载/重载/热加载时调用）。 */
    public static void load() {
        wordMode = "word".equals(REPLACE_MODE.get());
        replacementTexts = List.copyOf(REPLACEMENT_TEXTS.get());
        blockedWords = List.copyOf(BLOCKED_WORDS.get());
        bannedPlaceholder = BANNED_MESSAGE_PLACEHOLDER.get();
        bannedPlayers.clear();
        bannedPlayers.addAll(BAN_LIST.get());
    }

    /**
     * 手动热加载：重新读取当前配置值到运行时缓存。
     *
     * <p>配置文件由 FML 的文件监视器在磁盘变更时自动重载，因此这里只需把
     * 最新的配置值同步到运行时缓存并重建过滤规则即可，无需重启服务器。</p>
     */
    public static void reload() {
        load();
    }

    static void setServerConfig(ModConfig config) {
        serverConfig = config;
    }

    public static boolean isWordMode() {
        return wordMode;
    }

    public static List<String> getReplacementTexts() {
        return replacementTexts;
    }

    public static List<String> getBlockedWords() {
        return blockedWords;
    }

    public static String getBannedPlaceholder() {
        return bannedPlaceholder;
    }

    public static Set<String> getBannedPlayers() {
        return bannedPlayers;
    }

    /** 判断玩家是否在 BAN 名单中（按名称或 UUID，不区分大小写）。 */
    public static boolean isBanned(ServerPlayer player) {
        String name = player.getGameProfile().getName();
        String uuid = player.getGameProfile().getId().toString();
        for (String entry : bannedPlayers) {
            if (entry.equalsIgnoreCase(name) || entry.equalsIgnoreCase(uuid)) {
                return true;
            }
        }
        return false;
    }

    /** BAN 一名玩家（写入内存并保存到配置）。返回 {@code true} 表示新加入。 */
    public static boolean ban(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return false;
        }
        String trimmed = identifier.trim();
        if (bannedPlayers.stream().anyMatch(e -> e.equalsIgnoreCase(trimmed))) {
            return false;
        }
        bannedPlayers.add(trimmed);
        saveBanList();
        return true;
    }

    /** 解除 BAN（按名称或 UUID，不区分大小写）。返回 {@code true} 表示成功移除。 */
    public static boolean unban(String identifier) {
        String trimmed = identifier == null ? "" : identifier.trim();
        boolean removed = bannedPlayers.removeIf(e -> e.equalsIgnoreCase(trimmed));
        if (removed) {
            saveBanList();
        }
        return removed;
    }

    private static void saveBanList() {
        try {
            BAN_LIST.set(List.copyOf(bannedPlayers));
            IConfigSpec.ILoadedConfig loaded = serverConfig == null ? null : serverConfig.getLoadedConfig();
            if (loaded != null) {
                // 写入磁盘，并触发 ModConfigEvent.Reloading（会重新同步运行时缓存）
                loaded.save();
            }
        } catch (Exception e) {
            LOGGER.error("[BlockedWords] 保存 BAN 列表到配置文件失败", e);
        }
    }
}
