package com.example.playerhighlighter.client.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 在线玩家头像列表：每行 = 皮肤头像（含帽子层）+ 玩家名，支持滚轮滚动、悬停高亮与选中标记。
 *
 * <p>头像走 26.2 的 {@code PlayerFaceExtractor#extractRenderState(GuiGraphicsExtractor, PlayerSkin, int, int, int)}，
 * 它内部按 {@code skin.body().texturePath()} 从 64×64 皮肤图里裁 (8,8) 的头部与 (40,8) 的帽子层，
 * 两个层都会画，所以外层帽子不会丢。
 */
public final class OnlinePlayerList extends AbstractWidget {
	private static final int ROW_HEIGHT = 22;
	private static final int FACE_SIZE = 16;
	private static final int ROW_PADDING = 3;
	private static final int INNER_PADDING = 2;
	private static final int NAME_GAP = 6;
	private static final int SCROLLBAR_WIDTH = 2;

	private static final int BACKGROUND_COLOR = 0xA0000000;
	private static final int BORDER_COLOR = 0xFF606060;
	private static final int HOVER_COLOR = 0x30FFFFFF;
	private static final int SELECTED_BAR_COLOR = 0xFF27C46B;
	private static final int NAME_COLOR = 0xFFFFFFFF;
	private static final int NAME_DIM_COLOR = 0xFFB8B8B8;
	private static final int SCROLLBAR_COLOR = 0x80FFFFFF;

	private final Supplier<String> selectedName;
	private final Consumer<PlayerInfo> onPick;

	private List<PlayerInfo> entries = List.of();
	private int scroll;

	public OnlinePlayerList(final int x, final int y, final int width, final int height, final Supplier<String> selectedName,
			final Consumer<PlayerInfo> onPick) {
		super(x, y, width, height, Component.translatable("player-highlighter.picker.title"));
		this.selectedName = selectedName;
		this.onPick = onPick;
	}

	public void setEntries(final List<PlayerInfo> entries) {
		this.entries = entries;
		this.clampScroll();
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

		if (this.entries.isEmpty()) {
			graphics.centeredText(font, Component.translatable("player-highlighter.picker.empty"),
				x + this.getWidth() / 2, y + this.getHeight() / 2 - 4, NAME_DIM_COLOR);
			return;
		}

		final int visibleRows = this.visibleRows();
		this.clampScroll();
		final String selected = this.selectedName.get();

		graphics.enableScissor(x + 1, y + 1, right - 1, bottom - 1);

		for (int row = 0; row < visibleRows; row++) {
			final int index = this.scroll + row;

			if (index >= this.entries.size()) {
				break;
			}

			final PlayerInfo info = this.entries.get(index);
			final String name = info.getProfile().name();

			if (name == null) {
				continue;
			}

			final int rowY = y + INNER_PADDING + row * ROW_HEIGHT;
			final boolean hovered = mouseX >= x && mouseX < right && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
			final boolean isSelected = !selected.isEmpty() && selected.equalsIgnoreCase(name);

			if (hovered) {
				graphics.fill(x + 1, rowY, right - 1, rowY + ROW_HEIGHT, HOVER_COLOR);
			}

			if (isSelected) {
				graphics.fill(x + 1, rowY + 2, x + 3, rowY + ROW_HEIGHT - 2, SELECTED_BAR_COLOR);
			}

			PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(),
				x + ROW_PADDING + 3, rowY + (ROW_HEIGHT - FACE_SIZE) / 2, FACE_SIZE);
			graphics.text(font, name, x + ROW_PADDING + 3 + FACE_SIZE + NAME_GAP, rowY + 7,
				hovered || isSelected ? NAME_COLOR : NAME_DIM_COLOR);
		}

		graphics.disableScissor();

		if (this.entries.size() > visibleRows) {
			final int trackHeight = this.getHeight() - INNER_PADDING * 2;
			final int thumbHeight = Math.max(6, trackHeight * visibleRows / this.entries.size());
			final int maxScroll = this.entries.size() - visibleRows;
			final int thumbY = y + INNER_PADDING + (trackHeight - thumbHeight) * this.scroll / Math.max(1, maxScroll);

			graphics.fill(right - SCROLLBAR_WIDTH - 1, thumbY, right - 1, thumbY + thumbHeight, SCROLLBAR_COLOR);
		}
	}

	@Override
	public void onClick(final MouseButtonEvent event, final boolean doubleClick) {
		final int row = (int) ((event.y() - (this.getY() + INNER_PADDING)) / ROW_HEIGHT);

		if (row < 0 || row >= this.visibleRows()) {
			return;
		}

		final int index = this.scroll + row;

		if (index < 0 || index >= this.entries.size()) {
			return;
		}

		this.onPick.accept(this.entries.get(index));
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
		final int maxScroll = Math.max(0, this.entries.size() - this.visibleRows());
		this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, this.getMessage());
	}
}
