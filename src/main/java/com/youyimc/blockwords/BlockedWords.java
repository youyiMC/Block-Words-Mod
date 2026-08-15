package com.youyimc.blockwords;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;

/**
 * BlockedWords 模组主类。
 *
 * <p>在服务端对玩家聊天消息进行敏感词屏蔽与替换，并提供 BAN 玩家（消息仅本人可见）功能。
 * 所有逻辑均在服务端执行，客户端无需感知。</p>
 */
@Mod(BlockedWords.MODID)
public class BlockedWords {
    public static final String MODID = "blockedwords";
    public static final Logger LOGGER = LogUtils.getLogger();

    public BlockedWords(IEventBus modEventBus, ModContainer modContainer) {
        // 服务端配置：文件位于世界目录 serverconfig/blockedwords-server.toml
        modContainer.registerConfig(ModConfig.Type.SERVER, Config.SPEC);

        // 配置加载/重载时刷新运行时缓存与过滤规则
        modEventBus.addListener(BlockedWords::onConfigLoad);
        modEventBus.addListener(BlockedWords::onConfigReload);

        // ChatHandler / ModCommands 通过 @EventBusSubscriber 自动注册到 NeoForge.EVENT_BUS
    }

    private static void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == Config.SPEC) {
            Config.setServerConfig(event.getConfig());
            Config.load();
            ChatHandler.reload();
        }
    }

    private static void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == Config.SPEC) {
            Config.load();
            ChatHandler.reload();
        }
    }
}
