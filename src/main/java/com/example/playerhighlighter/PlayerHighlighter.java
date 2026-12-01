package com.example.playerhighlighter;

import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 全局常量与日志持有者。
 *
 * <p>本 Mod 为纯客户端 Mod（{@code fabric.mod.json} 中 {@code "environment": "client"}），
 * 真正的入口是 {@code com.example.playerhighlighter.client.PlayerHighlighterClient}。
 */
public final class PlayerHighlighter {
	public static final String MOD_ID = "player-highlighter";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private PlayerHighlighter() {
	}

	public static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
