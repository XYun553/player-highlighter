package com.example.playerhighlighter.client.gui.widget;

import com.example.playerhighlighter.client.config.ModConfig;
import com.example.playerhighlighter.client.core.HighlightManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 可勾选 + 可滚动的玩家名列表。
 *
 * <p>不用原版 {@code ObjectSelectionList}：这里只需要「一列复选框」，自绘更省代码，
 * 也不会被列表的滚动条、条目高度与焦点模型牵着走。点击与滚轮事件由
 * {@code ContainerEventHandler} 按命中测试分发到本控件。
 */
public final class PlayerSelectionList extends AbstractWidget {
	private static final int ROW_HEIGHT = 12;
	private static final int INNER_PADDING = 2;
	private static final int BOX_SIZE = 7;
	private static final int BACKGROUND_COLOR = 0xA0000000;
	private static final int BORDER_COLOR = 0xFF606060;
	private static final int CHECKED_COLOR = 0xFF27C46B;
	private static final int UNCHECKED_COLOR = 0xFF1A1A1A;
	private static final int BOX_BORDER_COLOR = 0xFF9A9A9A;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int TEXT_DIM_COLOR = 0xFFA8A8A8;
	private static final int SCROLLBAR_COLOR = 0x80FFFFFF;

	private final ModConfig config;
	private final List<String> names;

	private int scroll;

	public PlayerSelectionList(final int x, final int y, final int width, final int height, final ModConfig config,
			final List<String> names) {
		super(x, y, width, height, Component.translatable("player-highlighter.gui.online_players"));
		this.config = config;
		this.names = names;
	}

	@Override
	protected void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY,
			final float a) {
		final Font font = Minecraft.getInstance().font;
		final int x = this.getX();
		final int y = this.getY();
		final int right = x + this.getWidth();
		final int bottom = y + this.getHeight();

		graphics.fill(x, y, right, bottom, BACKGROUND_COLOR);
		graphics.outline(x, y, this.getWidth(), this.getHeight(), BORDER_COLOR);

		if (this.names.isEmpty()) {
			graphics.centeredText(font, Component.translatable("player-highlighter.gui.no_players"),
				x + this.getWidth() / 2, y + this.getHeight() / 2 - 4, TEXT_DIM_COLOR);
			return;
		}

		final int visibleRows = this.visibleRows();
		this.clampScroll();

		graphics.enableScissor(x + 1, y + 1, right - 1, bottom - 1);

		for (int row = 0; row < visibleRows; row++) {
			final int index = this.scroll + row;

			if (index >= this.names.size()) {
				break;
			}

			final String name = this.names.get(index);
			final boolean checked = this.config.isSelected(name);
			final int rowY = y + INNER_PADDING + row * ROW_HEIGHT;
			final int boxX = x + 4;

			graphics.fill(boxX, rowY + 2, boxX + BOX_SIZE, rowY + 2 + BOX_SIZE,
				checked ? CHECKED_COLOR : UNCHECKED_COLOR);
			graphics.outline(boxX, rowY + 2, BOX_SIZE, BOX_SIZE, BOX_BORDER_COLOR);
			graphics.text(font, name, boxX + BOX_SIZE + 4, rowY + 3, checked ? TEXT_COLOR : TEXT_DIM_COLOR);
		}

		graphics.disableScissor();

		// 滚动条：仅在内容超出可视区时出现。
		if (this.names.size() > visibleRows) {
			final int trackHeight = this.getHeight() - INNER_PADDING * 2;
			final int thumbHeight = Math.max(6, trackHeight * visibleRows / this.names.size());
			final int maxScroll = this.names.size() - visibleRows;
			final int thumbY = y + INNER_PADDING + (trackHeight - thumbHeight) * this.scroll / Math.max(1, maxScroll);

			graphics.fill(right - 3, thumbY, right - 1, thumbY + thumbHeight, SCROLLBAR_COLOR);
		}
	}

	@Override
	public void onClick(final MouseButtonEvent event, final boolean doubleClick) {
		final int row = (int) ((event.y() - (this.getY() + INNER_PADDING)) / ROW_HEIGHT);

		if (row < 0 || row >= this.visibleRows()) {
			return;
		}

		final int index = this.scroll + row;

		if (index < 0 || index >= this.names.size()) {
			return;
		}

		final String name = this.names.get(index);
		this.config.setSelected(name, !this.config.isSelected(name));
		HighlightManager.getInstance().requestRescan();
	}

	@Override
	public boolean mouseScrolled(final double mouseX, final double mouseY, final double scrollX, final double scrollY) {
		if (scrollY == 0.0) {
			return false;
		}

		this.scroll -= (int) Math.signum(scrollY);
		this.clampScroll();
		return true;
	}

	private int visibleRows() {
		return Math.max(1, (this.getHeight() - INNER_PADDING * 2) / ROW_HEIGHT);
	}

	private void clampScroll() {
		final int maxScroll = Math.max(0, this.names.size() - this.visibleRows());
		this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, this.getMessage());
	}
}
