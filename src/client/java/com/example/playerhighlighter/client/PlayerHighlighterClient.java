package com.example.playerhighlighter.client;

import com.example.playerhighlighter.PlayerHighlighter;
import com.example.playerhighlighter.client.compat.EntityCullingCompat;
import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.core.HighlightManager;
import com.example.playerhighlighter.client.gui.HighlightSettingsScreen;
import com.example.playerhighlighter.client.hud.PlayerLegendHud;
import com.example.playerhighlighter.client.render.PlayerTracerRenderer;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

public class PlayerHighlighterClient implements ClientModInitializer {
	private static final String KEY_OPEN_SETTINGS = "key.player-highlighter.open_settings";

	private static @Nullable KeyMapping openSettingsKey;

	@Override
	public void onInitializeClient() {
		final long startNanos = System.nanoTime();

		ConfigManager.load();

		// 26.2 的按键分类用 Identifier 注册，翻译键为 key.category.<namespace>.<path>
		final KeyMapping.Category category = KeyMapping.Category.register(PlayerHighlighter.id("main"));

		openSettingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			KEY_OPEN_SETTINGS,
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_H,
			category));

		ClientTickEvents.END_CLIENT_TICK.register(HighlightManager.getInstance()::tick);
		ClientTickEvents.END_CLIENT_TICK.register(PlayerHighlighterClient::handleKeyBinding);

		// 退出存档 / 断线重连：清空高亮缓存与会话配色，避免新世界继承旧世界的 UUID→颜色映射。
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) ->
			HighlightManager.getInstance().resetSession());

		// 引导连线：提前登记自定义渲染管线（必须早于首次资源重载，见 PlayerTracerRenderer#init）。
		PlayerTracerRenderer.init();
		LevelRenderEvents.COLLECT_SUBMITS.register(PlayerTracerRenderer::render);

		HudElementRegistry.attachElementBefore(
			VanillaHudElements.CHAT,
			PlayerHighlighter.id("legend"),
			new PlayerLegendHud());

		// EntityCulling 软兼容：把当前高亮玩家注册进它的动态白名单。
		// 未安装时不触碰任何 EntityCulling 类（内部先查 isModLoaded，再用反射）。
		EntityCullingCompat.init();

		PlayerHighlighter.LOGGER.info(
			"Player Highlighter ready: mode={}, enabled={}, config={} ({} ms)",
			ConfigManager.get().mode(),
			ConfigManager.get().enabled,
			ConfigManager.configPath(),
			(System.nanoTime() - startNanos) / 1_000_000L
		);
	}

	private static void handleKeyBinding(final Minecraft minecraft) {
		if (openSettingsKey == null) {
			return;
		}

		while (openSettingsKey.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				minecraft.gui.setScreen(new HighlightSettingsScreen(null));
			}
		}
	}
}
