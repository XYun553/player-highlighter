package com.example.playerhighlighter.client.gui.widget;

import com.example.playerhighlighter.client.core.ColorPalette;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * 预设颜色色块：矩形填色 + 描边，点击即回调该 24 位 RGB。
 */
public final class ColorSwatch extends AbstractWidget {
	private static final int BORDER_IDLE = 0xFF3C3C3C;
	private static final int BORDER_HOVER = 0xFFD0D0D0;
	private static final int BORDER_SELECTED = 0xFFFFFFFF;

	private final int rgb;
	private final IntSupplier selectedSupplier;
	private final IntConsumer onPick;

	public ColorSwatch(final int x, final int y, final int size, final int rgb, final IntSupplier selectedSupplier,
			final IntConsumer onPick) {
		super(x, y, size, size,
			Component.translatable("player-highlighter.gui.color_swatch", ColorPalette.formatHex(rgb)));
		this.rgb = rgb;
		this.selectedSupplier = selectedSupplier;
		this.onPick = onPick;
	}

	@Override
	protected void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY,
			final float a) {
		graphics.fill(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + this.getHeight(),
			0xFF000000 | this.rgb);

		final boolean selected = this.selectedSupplier.getAsInt() == this.rgb;
		final int border = selected ? BORDER_SELECTED : (this.isHovered() ? BORDER_HOVER : BORDER_IDLE);
		graphics.outline(this.getX(), this.getY(), this.getWidth(), this.getHeight(), border);
	}

	@Override
	public void onClick(final MouseButtonEvent event, final boolean doubleClick) {
		this.onPick.accept(this.rgb);
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, this.getMessage());
	}
}
