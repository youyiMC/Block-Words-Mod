package com.youyimc.blockwords;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

/**
 * 客户端入口（占位）。
 *
 * <p>本模组所有屏蔽逻辑都在服务端执行，客户端无需额外初始化。</p>
 */
@Mod(value = BlockedWords.MODID, dist = Dist.CLIENT)
public class BlockedWordsClient {
    public BlockedWordsClient() {
    }
}
