package com.youyimc.blockwords;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;

/**
 * 聊天事件处理器：负责敏感词屏蔽与被 BAN 玩家的“自说自话”机制。
 *
 * <p>{@link ServerChatEvent} 在服务端的聊天装饰器链中触发，
 * 通过 {@code setMessage(...)} 可以替换广播给所有客户端的消息；
 * 通过 {@code setCanceled(true)} 可以阻止消息广播。</p>
 */
@EventBusSubscriber(modid = BlockedWords.MODID)
public final class ChatHandler {
    /** 初始过滤规则（配置加载前先用空规则兜底，避免空引用）。 */
    private static volatile WordFilter filter = new WordFilter(true, List.of("***"), List.of());

    private ChatHandler() {
    }

    /** 根据当前配置重建过滤规则（配置加载/重载时调用）。 */
    public static void reload() {
        filter = new WordFilter(Config.isWordMode(), Config.getReplacementTexts(), Config.getBlockedWords());
    }

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String raw = event.getRawText();

        // 1) 被 BAN 玩家：消息仅本人可见，其他玩家看到占位文本（或完全不可见）
        if (Config.isBanned(player)) {
            handleBanned(event, player, raw);
            return;
        }

        // 2) 普通敏感词屏蔽
        WordFilter current = filter;
        if (current.hasBlockedWord(raw)) {
            String filtered = current.filter(raw);
            BlockedWords.LOGGER.info("[BlockedWords] 已屏蔽 {} 的聊天: \"{}\" -> \"{}\"",
                    player.getGameProfile().getName(), raw, filtered);
            // 替换后的消息会以“<玩家名> 过滤后的内容”的格式广播给所有玩家
            event.setMessage(Component.literal(filtered));
        }
    }

    private static void handleBanned(ServerChatEvent event, ServerPlayer player, String raw) {
        // 取消原事件，阻止向任何玩家广播原消息
        event.setCanceled(true);

        // 服务器日志记录原消息（保留证据）
        BlockedWords.LOGGER.info("[BlockedWords] 被 BAN 玩家 {} 尝试发言（仅本人可见）: \"{}\"",
                player.getGameProfile().getName(), raw);

        // 让发送者本人看到自己的消息，制造“发送成功”的假象
        player.sendSystemMessage(
                Component.translatable("chat.type.text", player.getDisplayName(), Component.literal(raw)),
                false);

        // 其他玩家看到占位文本（可配置；留空则完全看不到）
        String placeholder = Config.getBannedPlaceholder();
        if (!placeholder.isBlank()) {
            Component shown = Component.translatable("chat.type.text",
                    player.getDisplayName(), Component.literal(placeholder));
            for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                if (other != player) {
                    other.sendSystemMessage(shown, false);
                }
            }
        }
    }
}
