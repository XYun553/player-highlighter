package com.example.playerhighlighter.client.core;

import net.minecraft.network.chat.Component;

/**
 * HUD 颜色图例面板的锚点位置（四角）。
 */
public enum PanelCorner {
	TOP_LEFT("top_left"),
	TOP_RIGHT("top_right"),
	BOTTOM_LEFT("bottom_left"),
	BOTTOM_RIGHT("bottom_right");

	private static final String TRANSLATION_PREFIX = "player-highlighter.panel.corner.";
	private static final PanelCorner[] VALUES = values();

	private final String id;

	PanelCorner(final String id) {
		this.id = id;
	}

	public String id() {
		return this.id;
	}

	public Component displayName() {
		return Component.translatable(TRANSLATION_PREFIX + this.id);
	}

	public PanelCorner next() {
		return VALUES[(this.ordinal() + 1) % VALUES.length];
	}

	public boolean isRight() {
		return this == TOP_RIGHT || this == BOTTOM_RIGHT;
	}

	public boolean isBottom() {
		return this == BOTTOM_LEFT || this == BOTTOM_RIGHT;
	}

	public static PanelCorner byName(final String name) {
		if (name != null) {
			for (PanelCorner corner : VALUES) {
				if (corner.name().equalsIgnoreCase(name) || corner.id.equalsIgnoreCase(name)) {
					return corner;
				}
			}
		}

		return TOP_RIGHT;
	}
}
