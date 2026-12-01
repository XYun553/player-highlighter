package com.example.playerhighlighter.client.hud;

import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import com.example.playerhighlighter.client.core.HighlightEntry;
import com.example.playerhighlighter.client.core.HighlightManager;
import com.example.playerhighlighter.client.core.HighlightMode;
import com.example.playerhighlighter.client.core.PanelCorner;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * 可缩放、可切角、可开关的 HUD 颜色图例。
 *
 * <p>渲染约定（26.2）：
 * <ul>
 *     <li>入口是 {@link HudElement#extractRenderState(GuiGraphicsExtractor, DeltaTracker)}，
 *     通过 {@code HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, element)} 挂载。</li>
 *     <li>矩阵栈是 {@code org.joml.Matrix3x2fStack}：{@code graphics.pose().pushMatrix()} →
 *     {@code translate(x, y)} → {@code scale(s, s)} → 局部坐标绘制 → {@code popMatrix()}。</li>
 *     <li>全流程只调用 {@link GuiGraphicsExtractor} 的 2D 图元，不触碰任何 GL / Blaze3D 状态。</li>
 * </ul>
 */
public final class PlayerLegendHud implements HudElement {
	private static final int BASE_MARGIN = 4;
	private static final int PADDING = 4;
	private static final int ROW_HEIGHT = 10;
	private static final int SWATCH_SIZE = 8;
	private static final int SWATCH_GAP = 3;
	private static final int DISTANCE_GAP = 4;

	private static final int BACKGROUND_COLOR = 0xC0101010;
	private static final int BORDER_COLOR = 0x50FFFFFF;
	private static final int TITLE_COLOR = 0xFFFFFFFF;
	private static final int NAME_COLOR = 0xFFE4E4E4;
	private static final int DISTANCE_COLOR = 0xFFA0A0A0;

	/** 多人模式下少于这个命中数就不展示面板（SPEC 第 2 节）。 */
	private static final int MULTI_MIN_ENTRIES = 2;

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ModConfig config = ConfigManager.get();

		if (!config.enabled || !config.panelEnabled) {
			return;
		}

		final HighlightMode mode = config.mode();

		// 单人模式的固定颜色无需对照表。
		if (mode == HighlightMode.SINGLE) {
			return;
		}

		final List<HighlightEntry> entries = HighlightManager.getInstance().snapshot();

		if (entries.isEmpty() || (mode == HighlightMode.MULTI_SELECTED && entries.size() < MULTI_MIN_ENTRIES)) {
			return;
		}

		this.renderPanel(graphics, minecraft.font, config, entries);
	}

	private void renderPanel(final GuiGraphicsExtractor graphics, final Font font, final ModConfig config,
			final List<HighlightEntry> entries) {
		final boolean showDistance = config.showDistanceInPanel;
		final Component title = Component.translatable("player-highlighter.hud.title", entries.size());

		int nameWidth = 0;
		int distanceWidth = 0;

		for (HighlightEntry entry : entries) {
			nameWidth = Math.max(nameWidth, font.width(entry.name()));

			if (showDistance) {
				distanceWidth = Math.max(distanceWidth, font.width(distanceText(entry)));
			}
		}

		final int rowWidth = SWATCH_SIZE + SWATCH_GAP + nameWidth + (showDistance ? DISTANCE_GAP + distanceWidth : 0);
		final int panelWidth = Math.max(font.width(title), rowWidth) + PADDING * 2;
		final int panelHeight = PADDING * 2 + ROW_HEIGHT * (entries.size() + 1);

		final int guiWidth = graphics.guiWidth();
		final int guiHeight = graphics.guiHeight();

		if (guiWidth <= 0 || guiHeight <= 0 || panelWidth <= 0 || panelHeight <= 0) {
			return;
		}

		final PanelCorner corner = config.panelCorner();
		final float scale = resolveScale(config.panelScale, panelWidth, panelHeight, guiWidth, guiHeight);
		final float scaledWidth = panelWidth * scale;
		final float scaledHeight = panelHeight * scale;

		float originX = corner.isRight()
			? guiWidth - BASE_MARGIN - config.panelOffsetX - scaledWidth
			: BASE_MARGIN + config.panelOffsetX;
		float originY = corner.isBottom()
			? guiHeight - BASE_MARGIN - config.panelOffsetY - scaledHeight
			: BASE_MARGIN + config.panelOffsetY;

		// 四角锚点算完后统一夹紧到屏幕内：右下/左下再靠边也只能贴边，不会越界。
		// 用 floor 而不是 round，保证 x + scaledWidth <= guiWidth 在亚像素层面也成立。
		final float drawX = (float) Math.floor(Mth.clamp(originX, 0.0F, Math.max(0.0F, guiWidth - scaledWidth)));
		final float drawY = (float) Math.floor(Mth.clamp(originY, 0.0F, Math.max(0.0F, guiHeight - scaledHeight)));

		graphics.pose().pushMatrix();
		graphics.pose().translate(drawX, drawY);
		graphics.pose().scale(scale, scale);

		graphics.fill(0, 0, panelWidth, panelHeight, BACKGROUND_COLOR);
		graphics.outline(0, 0, panelWidth, panelHeight, BORDER_COLOR);
		graphics.text(font, title, PADDING, PADDING, TITLE_COLOR);

		int rowY = PADDING + ROW_HEIGHT;

		for (HighlightEntry entry : entries) {
			graphics.fill(PADDING, rowY + 1, PADDING + SWATCH_SIZE, rowY + 1 + SWATCH_SIZE, 0xFF000000 | entry.color());
			graphics.text(font, entry.name(), PADDING + SWATCH_SIZE + SWATCH_GAP, rowY + 1, NAME_COLOR);

			if (showDistance) {
				final Component text = distanceText(entry);
				graphics.text(font, text, panelWidth - PADDING - font.width(text), rowY + 1, DISTANCE_COLOR);
			}

			rowY += ROW_HEIGHT;
		}

		graphics.pose().popMatrix();
	}

	/**
	 * 生效缩放系数。
	 *
	 * <p>先把用户设定夹到 {@code 0.5 ~ 2.0}，再乘以「物理上装得下」的上限：
	 * 超长玩家名可能把面板撑到屏宽之外，此时只允许比用户设定更小，绝不放大。
	 * 这样在任意窗口分辨率、GUI 缩放 1x~4x、panelScale = 2.0x 的组合下都不会出现裁切。
	 */
	private static float resolveScale(final float configured, final int panelWidth, final int panelHeight,
			final int guiWidth, final int guiHeight) {
		final float preferred = Mth.clamp(configured, ModConfig.MIN_PANEL_SCALE, ModConfig.MAX_PANEL_SCALE);
		final float availableWidth = Math.max(1.0F, guiWidth - BASE_MARGIN * 2.0F);
		final float availableHeight = Math.max(1.0F, guiHeight - BASE_MARGIN * 2.0F);
		final float fit = Math.min(availableWidth / panelWidth, availableHeight / panelHeight);
		return Math.min(preferred, fit);
	}

	private static Component distanceText(final HighlightEntry entry) {
		return Component.translatable("player-highlighter.hud.distance", Math.round(entry.distance()));
	}
}
