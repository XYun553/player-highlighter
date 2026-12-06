package com.example.playerhighlighter.client.gui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * 组合键录制按钮：自绘深色底 + 细边框 + 居中文字，左键录制、右键清空。
 *
 * <p>用自绘而不是原版 {@code Button}，是因为需要在录制态把文字改成黄色、并在未绑定时显示灰字；
 * 原版按钮的文字颜色写死在其 {@code extractWidgetRenderState} 里，覆写后反而要重画整套底图。
 * 这里沿用 {@code ColorSwatch} 的写法，只依赖 {@link GuiGraphicsExtractor} 的 2D 图元。
 *
 * <p>点击分发：{@code AbstractWidget#mouseClicked} 先问 {@link #isValidClickButton}，
 * 26.3 的默认实现只认左键（{@code button == InputConstants.MOUSE_BUTTON_LEFT}，即 1）。
 * 要支持右键清空就必须重写它，否则右键事件在控件层就被丢掉了。
 */
public final class HotkeyButton extends AbstractWidget {
	private static final int BACKGROUND_COLOR = 0x90000000;
	private static final int BORDER_IDLE = 0xFF3C3C3C;
	private static final int BORDER_HOVER = 0xFFD0D0D0;
	private static final int BORDER_RECORDING = 0xFFFFD54F;

	private final Font font;
	private final Runnable onLeftClick;
	private final Runnable onRightClick;

	private Component label = Component.empty();
	private int labelColor = 0xFFFFFFFF;
	private boolean recording;

	public HotkeyButton(final int x, final int y, final int width, final int height, final Font font,
			final Component narration, final Runnable onLeftClick, final Runnable onRightClick) {
		super(x, y, width, height, narration);
		this.font = font;
		this.onLeftClick = onLeftClick;
		this.onRightClick = onRightClick;
	}

	/** 由界面在绑定变化 / 录制状态切换后调用。 */
	public void setDisplay(final Component label, final int labelColor, final boolean recording) {
		this.label = label;
		this.labelColor = labelColor;
		this.recording = recording;
	}

	@Override
	protected void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY,
			final float a) {
		final int x = this.getX();
		final int y = this.getY();
		final int width = this.getWidth();
		final int height = this.getHeight();

		graphics.fill(x, y, x + width, y + height, BACKGROUND_COLOR);
		graphics.outline(x, y, width, height,
			this.recording ? BORDER_RECORDING : (this.isHovered() ? BORDER_HOVER : BORDER_IDLE));

		// 组合键名可能很长（Ctrl+Shift+Backspace），裁剪到按钮矩形内，绝不溢出到相邻控件上。
		graphics.enableScissor(x + 2, y, x + width - 2, y + height);
		graphics.centeredText(this.font, this.label, x + width / 2, y + (height - 8) / 2, this.labelColor);
		graphics.disableScissor();
	}

	@Override
	protected boolean isValidClickButton(final MouseButtonInfo buttonInfo) {
		return buttonInfo.button() == InputConstants.MOUSE_BUTTON_LEFT
			|| buttonInfo.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public void onClick(final MouseButtonEvent event, final boolean doubleClick) {
		// 26.3 起鼠标按键是 1 基（SDL 约定）：左 = 1、中 = 2、右 = 3。
		// 26.2 时代的「0 = 左、1 = 右」在这里会把左键当成右键，导致点一下按钮就清空绑定。
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			this.onRightClick.run();
		} else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			this.onLeftClick.run();
		}
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, this.getMessage());
	}
}
