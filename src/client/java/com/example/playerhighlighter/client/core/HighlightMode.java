package com.example.playerhighlighter.client.core;

import net.minecraft.network.chat.Component;

/**
 * 三档高亮模式。枚举名直接用作 {@code config/player-highlighter.json} 中的持久化值。
 */
public enum HighlightMode {
	/** 指定单人：只高亮单个目标玩家，使用用户自定义的固定颜色。 */
	SINGLE("single"),
	/** 指定多人：高亮名单内且处于已加载区块的玩家，每人独立配色。 */
	MULTI_SELECTED("multi_selected"),
	/** 区块内全员：高亮当前已加载区块内除自己以外的所有玩家。 */
	ALL_LOADED("all_loaded");

	private static final String TRANSLATION_PREFIX = "player-highlighter.mode.";
	private static final HighlightMode[] VALUES = values();

	private final String id;

	HighlightMode(final String id) {
		this.id = id;
	}

	public String id() {
		return this.id;
	}

	/** 用于界面展示的翻译键，要求 en_us / zh_cn 两个语言文件都提供。 */
	public Component displayName() {
		return Component.translatable(TRANSLATION_PREFIX + this.id);
	}

	public HighlightMode next() {
		return VALUES[(this.ordinal() + 1) % VALUES.length];
	}

	/** 容错解析：未知或为空时回退到 {@link #ALL_LOADED}，保证损坏配置不会崩游戏。 */
	public static HighlightMode byName(final String name) {
		if (name != null) {
			for (HighlightMode mode : VALUES) {
				if (mode.name().equalsIgnoreCase(name) || mode.id.equalsIgnoreCase(name)) {
					return mode;
				}
			}
		}

		return ALL_LOADED;
	}
}
