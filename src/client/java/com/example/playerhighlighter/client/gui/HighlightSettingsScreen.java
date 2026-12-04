package com.example.playerhighlighter.client.gui;

import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import com.example.playerhighlighter.client.core.HighlightManager;
import com.example.playerhighlighter.client.core.HighlightMode;
import com.example.playerhighlighter.client.core.PanelCorner;
import com.example.playerhighlighter.client.core.ToggleHotkeyHandler;
import com.example.playerhighlighter.client.gui.widget.ColorSwatch;
import com.example.playerhighlighter.client.gui.widget.HotkeyButton;
import com.example.playerhighlighter.client.gui.widget.PlayerSelectionList;
import com.example.playerhighlighter.client.gui.widget.ValueSlider;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 游戏内可视化设置界面。
 *
 * <p>26.2 的界面约定：
 * <ul>
 *     <li>Screen 的绘制入口是 {@code extractRenderState(GuiGraphicsExtractor, int, int, float)}，
 *     控件自身的绘制入口是 {@code AbstractWidget#extractWidgetRenderState(...)}（由 final 的
 *     {@code extractRenderState} 转发）。</li>
 *     <li>点击/滚轮由 {@code ContainerEventHandler} 按命中测试分发到控件，
 *     所以自定义控件只需覆写 {@code onClick(MouseButtonEvent, boolean)}。</li>
 *     <li>界面切换统一走 {@code minecraft.gui.setScreen(...)}。</li>
 * </ul>
 *
 * <p>布局完全由 {@link #init()} 里的游标推导，宽高都随窗口自适应：原版只在「自动」缩放时
 * 保证 GUI 不小于 320×240，手动选 4x 可能更小，因此这里不写死坐标。
 *
 * <p>编辑策略：直接改内存中的 {@link ModConfig} 实例，因此 HUD 面板与轮廓配色是实时生效的；
 * 「保存并关闭」与 ESC 都会把当前状态写入 JSON，避免出现「界面上已改、配置文件没改」的错觉。
 */
public final class HighlightSettingsScreen extends Screen {
	private static final int MAX_CONTENT_WIDTH = 320;
	private static final int MIN_CONTENT_WIDTH = 180;
	private static final int COLUMN_GAP = 8;
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_PITCH = 22;
	private static final int TARGET_BLOCK_HEIGHT = 52;
	private static final int SWATCH_SIZE = 18;
	private static final int HEX_BOX_OFFSET = 128;

	/** 底部热键按钮的三种文字颜色：已绑定 / 未绑定 / 录制中。 */
	private static final int HOTKEY_BOUND_COLOR = 0xFFFFFFFF;
	private static final int HOTKEY_UNBOUND_COLOR = 0xFF9E9E9E;
	private static final int HOTKEY_RECORDING_COLOR = 0xFFFFD54F;

	/** 窗口偏矮时的紧凑参数。 */
	private static final int COMPACT_ROW_HEIGHT = 18;
	private static final int COMPACT_ROW_PITCH = 19;
	private static final int COMPACT_TARGET_BLOCK_HEIGHT = 40;

	private static final int[] PRESET_COLORS = {
		0x00E5FF, 0xFF3B30, 0x34C759, 0xFFCC00, 0xAF52DE, 0xFF6B00
	};

	/** 分区小标题：琥珀色，在雪地等亮背景上依然清晰。 */
	private static final int SECTION_COLOR = 0xFFFFE082;
	/** 人数/说明这类次要文字：接近纯白，避免被亮背景吃掉。 */
	private static final int HINT_COLOR = 0xFFEDEDED;

	/** 内容区深色底板：压住亮背景，保证文字与控件对比度。 */
	private static final int BACKDROP_COLOR = 0xA8000000;
	private static final int BACKDROP_BORDER_COLOR = 0x30FFFFFF;
	private static final int BACKDROP_PADDING_X = 12;
	/** 顶部不再绘制标题，底板只留一圈薄边，让内容整体更居中。 */
	private static final int BACKDROP_PADDING_TOP = 10;
	private static final int BACKDROP_PADDING_BOTTOM = 10;

	private final @Nullable Screen parent;
	private final ModConfig config = ConfigManager.get();
	private final List<Label> labels = new ArrayList<>();

	private @Nullable EditBox nameBox;
	private @Nullable EditBox hexBox;
	private @Nullable HotkeyButton hotkeyButton;

	/** 是否正在录制组合键。录制期间所有按键都被本页吞掉，不会落进输入框。 */
	private boolean recordingHotkey;

	private int backdropX;
	private int backdropY;
	private int backdropWidth;
	private int backdropHeight;

	public HighlightSettingsScreen(final @Nullable Screen parent) {
		super(Component.translatable("player-highlighter.gui.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		super.init();

		this.labels.clear();
		this.nameBox = null;
		this.hexBox = null;
		this.hotkeyButton = null;
		// 重建控件时（切换模式、窗口缩放）一并放弃未完成的录制，避免状态与控件生命周期脱节。
		this.recordingHotkey = false;

		// ── 自适应尺寸 ─────────────────────────────────────────────
		final int contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(MIN_CONTENT_WIDTH, this.width - 16));
		final int left = (this.width - contentWidth) / 2;
		final int half = (contentWidth - COLUMN_GAP) / 2;
		final int rightX = left + half + COLUMN_GAP;

		// 纵向分三档压缩：标准 → 紧凑 → 按可用高度继续压行距 → 最后压目标块高度。
		// 任何一档只要装得下就停，保证在常见尺寸下不会出现行间重叠。
		final int availableHeight = Math.max(120, this.height - 16);

		int rowHeight = ROW_HEIGHT;
		int pitch = ROW_PITCH;
		int blockHeight = TARGET_BLOCK_HEIGHT;
		int contentHeight = 6 * pitch + blockHeight + rowHeight + 38;

		if (contentHeight > availableHeight) {
			rowHeight = COMPACT_ROW_HEIGHT;
			pitch = COMPACT_ROW_PITCH;
			blockHeight = COMPACT_TARGET_BLOCK_HEIGHT;
			contentHeight = 6 * pitch + blockHeight + rowHeight + 38;
		}

		if (contentHeight > availableHeight) {
			pitch = Math.max(14, (availableHeight - blockHeight - rowHeight - 38) / 6);
			contentHeight = 6 * pitch + blockHeight + rowHeight + 38;
		}

		if (contentHeight > availableHeight) {
			blockHeight = Math.max(26, blockHeight - (contentHeight - availableHeight));
			contentHeight = 6 * pitch + blockHeight + rowHeight + 38;
		}

		final int top = Math.max(8, (this.height - contentHeight) / 2);
		int y = top;

		// ── 1. 状态区：总开关 + 三档模式 ─────────────────────────────
		this.addRenderableWidget(Button
			.builder(this.enabledLabel(), button -> {
				this.config.enabled = !this.config.enabled;
				HighlightManager.getInstance().requestRescan();
				button.setMessage(this.enabledLabel());
			})
			.bounds(left, y, half, rowHeight)
			.build());

		this.addRenderableWidget(Button
			.builder(this.modeLabel(), button -> {
				this.config.setMode(this.config.mode().next());
				HighlightManager.getInstance().requestRescan();
				this.scheduleRebuild();
			})
			.bounds(rightX, y, half, rowHeight)
			.build());

		y += pitch + 4;

		// ── 2. 目标配置区（随模式切换） ───────────────────────────────
		this.labels.add(new Label(Component.translatable("player-highlighter.gui.section.target"), left, y,
			SECTION_COLOR));
		y += 12;
		this.buildTargetBlock(left, y, contentWidth, blockHeight, rowHeight);
		y += blockHeight + 6;

		// ── 3. 区块范围与面板区 ──────────────────────────────────────
		this.labels.add(new Label(Component.translatable("player-highlighter.gui.section.range"), left, y,
			SECTION_COLOR));
		y += 12;

		this.addRenderableWidget(Button
			.builder(this.rangeLabel(), button -> {
				this.config.useCustomChunkRadius = !this.config.useCustomChunkRadius;
				HighlightManager.getInstance().requestRescan();
				this.scheduleRebuild();
			})
			.bounds(left, y, half, rowHeight)
			.build());

		final ValueSlider radiusSlider = new ValueSlider(rightX, y, half, rowHeight,
			ModConfig.MIN_CHUNK_RADIUS, ModConfig.MAX_CHUNK_RADIUS, 1.0, this.config.customChunkRadius,
			value -> {
				this.config.customChunkRadius = (int) Math.round(value);
				HighlightManager.getInstance().requestRescan();
			},
			value -> this.radiusLabel(value));
		radiusSlider.active = this.config.useCustomChunkRadius;
		this.addRenderableWidget(radiusSlider);

		y += pitch;
		this.addRenderableWidget(Button
			.builder(this.panelLabel(), button -> {
				this.config.panelEnabled = !this.config.panelEnabled;
				button.setMessage(this.panelLabel());
			})
			.bounds(left, y, half, rowHeight)
			.build());

		this.addRenderableWidget(Button
			.builder(this.cornerLabel(), button -> {
				this.config.setPanelCorner(this.config.panelCorner().next());
				button.setMessage(this.cornerLabel());
			})
			.bounds(rightX, y, half, rowHeight)
			.build());

		y += pitch;
		this.addRenderableWidget(new ValueSlider(left, y, contentWidth, rowHeight,
			ModConfig.MIN_PANEL_SCALE, ModConfig.MAX_PANEL_SCALE, 0.05, this.config.panelScale,
			value -> this.config.panelScale = (float) value,
			value -> Component.translatable("player-highlighter.gui.scale", Math.round(value * 100.0))));

		y += pitch;
		this.addRenderableWidget(Button
			.builder(this.distanceLabel(), button -> {
				this.config.showDistanceInPanel = !this.config.showDistanceInPanel;
				button.setMessage(this.distanceLabel());
			})
			.bounds(left, y, half, rowHeight)
			.build());

		this.addRenderableWidget(Button
			.builder(this.tracerLabel(), button -> {
				this.config.tracerEnabled = !this.config.tracerEnabled;
				button.setMessage(this.tracerLabel());
			})
			.bounds(rightX, y, half, rowHeight)
			.build());

		y += pitch;
		// 面板排序与重新随机配色共用一行左右双列，不额外增加总行数。
		this.addRenderableWidget(Button
			.builder(this.sortOrderLabel(), button -> {
				this.config.setPanelSortOrder(this.config.panelSortOrder().next());
				button.setMessage(this.sortOrderLabel());
			})
			.bounds(left, y, half, rowHeight)
			.build());

		this.addRenderableWidget(Button
			.builder(Component.translatable("player-highlighter.gui.reroll"), button ->
				HighlightManager.getInstance().rerollPalette())
			.bounds(rightX, y, half, rowHeight)
			.build());

		y += pitch + 4;

		// ── 4. 底部操作栏：左「开关热键」右「保存并关闭」 ─────────────
		// 两列直接复用上面的 left / rightX / half，与「面板排序 / 重新随机配色」严格对齐。
		final int doneY = Math.min(y, Math.max(0, this.height - rowHeight - 4));

		this.hotkeyButton = new HotkeyButton(left, doneY, half, rowHeight, this.font,
			Component.translatable("player-highlighter.gui.hotkey"),
			this::startHotkeyRecording, this::clearHotkey);
		this.hotkeyButton.setTooltip(Tooltip.create(
			Component.translatable("player-highlighter.gui.hotkey.tooltip")));
		this.addRenderableWidget(this.hotkeyButton);
		this.refreshHotkeyButton();

		this.addRenderableWidget(Button
			.builder(Component.translatable("player-highlighter.gui.save"), button -> this.saveAndClose())
			.bounds(rightX, doneY, half, rowHeight)
			.build());

		// 内容区底板范围：盖住从标题带到底部按钮的整块区域，用于压亮背景。
		this.backdropX = Math.max(0, left - BACKDROP_PADDING_X);
		this.backdropY = Math.max(0, top - BACKDROP_PADDING_TOP);
		this.backdropWidth = Math.min(this.width, contentWidth + BACKDROP_PADDING_X * 2);
		this.backdropHeight = Math.max(0, Math.min(this.height - this.backdropY,
			doneY + rowHeight + BACKDROP_PADDING_BOTTOM - this.backdropY));
	}

	private void buildTargetBlock(final int left, final int blockY, final int width, final int blockHeight,
			final int rowHeight) {
		switch (this.config.mode()) {
			case SINGLE -> this.buildSingleBlock(left, blockY, width, blockHeight, rowHeight);
			case MULTI_SELECTED -> this.addRenderableWidget(
				new PlayerSelectionList(left, blockY, width, blockHeight, this.config, this.onlinePlayerNames()));
			case ALL_LOADED -> this.labels.add(new Label(
				Component.translatable("player-highlighter.gui.all_loaded_count",
					HighlightManager.getInstance().getHighlightCount()),
				left + 2,
				blockY + blockHeight / 2 - 4,
				HINT_COLOR));
		}
	}

	private void buildSingleBlock(final int left, final int blockY, final int width, final int blockHeight,
			final int rowHeight) {
		final int fieldWidth = Math.max(64, width - 96);

		this.nameBox = new EditBox(this.font, left, blockY, fieldWidth, rowHeight,
			Component.translatable("player-highlighter.gui.single_name"));
		this.nameBox.setMaxLength(32);
		this.nameBox.setHint(Component.translatable("player-highlighter.gui.single_name_hint"));
		this.nameBox.setValue(this.config.singleTargetName);
		this.nameBox.setResponder(value -> {
			this.config.singleTargetName = value == null ? "" : value.trim();
			HighlightManager.getInstance().requestRescan();
		});
		this.addRenderableWidget(this.nameBox);

		this.addRenderableWidget(Button
			.builder(Component.translatable("player-highlighter.gui.fill_online"),
				button -> this.minecraft.gui.setScreen(new OnlinePlayerPickerScreen(this)))
			.bounds(left + width - 88, blockY, 88, rowHeight)
			.build());

		final int swatchSize = Math.max(10, Math.min(SWATCH_SIZE, blockHeight - rowHeight - 6));
		final int swatchBlockWidth = PRESET_COLORS.length * (swatchSize + 2);
		final int hexOffset = Math.max(swatchBlockWidth + 6, Math.min(HEX_BOX_OFFSET, width - 80));
		final int swatchY = blockY + rowHeight + 6;

		for (int i = 0; i < PRESET_COLORS.length; i++) {
			final int rgb = PRESET_COLORS[i];

			this.addRenderableWidget(new ColorSwatch(
				left + i * (swatchSize + 2),
				swatchY,
				swatchSize,
				rgb,
				this.config::singleColorRgb,
				picked -> {
					this.config.setSingleColorRgb(picked);

					if (this.hexBox != null) {
						this.hexBox.setValue(this.config.singleTargetColor);
					}

					HighlightManager.getInstance().requestRescan();
				}));
		}

		this.hexBox = new EditBox(this.font, left + hexOffset, swatchY,
			Math.max(40, width - hexOffset), swatchSize,
			Component.translatable("player-highlighter.gui.preset_color"));
		this.hexBox.setMaxLength(7);
		this.hexBox.setHint(Component.translatable("player-highlighter.gui.hex_hint"));
		this.hexBox.setValue(this.config.singleTargetColor);
		this.hexBox.setResponder(value -> {
			this.config.singleTargetColor = value;
			HighlightManager.getInstance().requestRescan();
		});
		this.addRenderableWidget(this.hexBox);
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY,
			final float a) {
		// 底板必须先画：它要压在模糊/全景背景之上、所有控件之下。
		this.extractBackdrop(graphics);

		super.extractRenderState(graphics, mouseX, mouseY, a);

		// 顶部不再绘制大标题（构造参数里的 title 仅用于旁白），避免紧凑模式下与首行按钮重叠。
		for (Label label : this.labels) {
			graphics.text(this.font, label.text(), label.x(), label.y(), label.color());
		}
	}

	/** 轻度半透明深色底板：保证亮背景（雪地、天空、全景）下文字与控件仍有足够对比度。 */
	private void extractBackdrop(final GuiGraphicsExtractor graphics) {
		if (this.backdropWidth <= 0 || this.backdropHeight <= 0) {
			return;
		}

		graphics.fill(this.backdropX, this.backdropY,
			this.backdropX + this.backdropWidth, this.backdropY + this.backdropHeight, BACKDROP_COLOR);
		graphics.outline(this.backdropX, this.backdropY, this.backdropWidth, this.backdropHeight,
			BACKDROP_BORDER_COLOR);
	}

	@Override
	public void onClose() {
		// ESC 与「保存并关闭」行为一致：避免界面上的改动丢失却不落盘。
		this.saveAndClose();
	}

	private void saveAndClose() {
		ConfigManager.save(this.config);
		this.minecraft.gui.setScreen(this.parent);
	}

	// ── 组合键录制 ─────────────────────────────────────────────────

	/**
	 * 录制态必须在 {@code super} 之前拦截。
	 *
	 * <p>26.2 的 {@code Screen#keyPressed(KeyEvent)} 第一句就是
	 * {@code if (event.isEscape() && this.shouldCloseOnEsc()) { this.onClose(); return true; }}，
	 * 若先走 super，按 Esc 会直接关掉设置页而不是取消录制。
	 */
	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (this.recordingHotkey) {
			return this.handleHotkeyRecording(event);
		}

		return super.keyPressed(event);
	}

	/**
	 * 录制态下点其他区域即退出，并且不吞掉这次点击——它照常分发给目标控件。
	 * 点热键按钮自身不算「其他区域」，避免左键想重新录、右键想清空时反而先被取消。
	 */
	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (this.recordingHotkey
			&& (this.hotkeyButton == null || !this.hotkeyButton.isMouseOver(event.x(), event.y()))) {
			this.stopHotkeyRecording();
		}

		return super.mouseClicked(event, doubleClick);
	}

	private boolean handleHotkeyRecording(final KeyEvent event) {
		// Esc：取消本次录制，保留原绑定（绝不能走到 onClose）。
		if (event.isEscape()) {
			this.stopHotkeyRecording();
			return true;
		}

		final int key = event.key();

		// Backspace / Delete：清空绑定并退出录制。
		if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
			this.clearHotkey();
			return true;
		}

		// 只按了修饰键：保持录制态，继续等主键。
		if (ToggleHotkeyHandler.isPureModifier(key)) {
			return true;
		}

		this.config.toggleHotkey().bind(key,
			event.hasControlDown(), event.hasAltDown(), event.hasShiftDown());
		this.stopHotkeyRecording();
		return true;
	}

	private void startHotkeyRecording() {
		// 先摘掉焦点，否则玩家名 / HEX 输入框会继续吃字符。
		this.setFocused(null);
		this.recordingHotkey = true;
		this.refreshHotkeyButton();
	}

	private void stopHotkeyRecording() {
		this.recordingHotkey = false;
		this.refreshHotkeyButton();
	}

	/** 右键任意时刻都直接清空；Backspace / Delete 走同一条路径。 */
	private void clearHotkey() {
		this.config.toggleHotkey().clear();
		this.recordingHotkey = false;
		this.refreshHotkeyButton();
	}

	private void refreshHotkeyButton() {
		if (this.hotkeyButton == null) {
			return;
		}

		final ModConfig.ToggleHotkey hotkey = this.config.toggleHotkey();
		final Component label;
		final int color;

		if (this.recordingHotkey) {
			label = Component.translatable("player-highlighter.gui.hotkey.recording");
			color = HOTKEY_RECORDING_COLOR;
		} else {
			label = Component.translatable("player-highlighter.gui.hotkey",
				ToggleHotkeyHandler.describe(hotkey));
			color = hotkey.isBound() ? HOTKEY_BOUND_COLOR : HOTKEY_UNBOUND_COLOR;
		}

		// setMessage 供旁白使用，setDisplay 负责实际绘制。
		this.hotkeyButton.setMessage(label);
		this.hotkeyButton.setDisplay(label, color, this.recordingHotkey);
	}

	private void scheduleRebuild() {
		// 布局随模式变化，延后一帧重建，避免在控件自身的事件回调里清空控件列表。
		this.minecraft.execute(() -> {
			if (this.minecraft.gui.screen() == this) {
				this.rebuildWidgets();
			}
		});
	}

	/**
	 * 由 {@link OnlinePlayerPickerScreen} 在选中玩家后回调，把名字同步进输入框。
	 *
	 * <p>返回本页时 {@code Gui#setScreen} 会触发 {@code Screen#init(int,int)} → {@code rebuildWidgets()}，
	 * 输入框会按 {@link #config} 重新构建；这里额外直接改一次，是为了不依赖那条重建链路。
	 */
	public void applySingleTargetName(final String playerName) {
		final String trimmed = playerName == null ? "" : playerName.trim();
		this.config.singleTargetName = trimmed;

		if (this.nameBox != null) {
			this.nameBox.setValue(trimmed);
		}
	}

	private List<String> onlinePlayerNames() {
		final List<String> names = new ArrayList<>();
		final ClientPacketListener connection = this.minecraft.getConnection();

		if (connection != null) {
			for (PlayerInfo info : connection.getOnlinePlayers()) {
				final String name = info.getProfile().name();

				if (name != null && !name.isBlank() && !names.contains(name)) {
					names.add(name);
				}
			}
		}

		if (names.isEmpty() && this.minecraft.level != null) {
			for (AbstractClientPlayer player : this.minecraft.level.players()) {
				final String name = player.getScoreboardName();

				if (!names.contains(name)) {
					names.add(name);
				}
			}
		}

		names.sort(String.CASE_INSENSITIVE_ORDER);
		return names;
	}

	private Component enabledLabel() {
		return Component.translatable("player-highlighter.gui.enabled", this.onOff(this.config.enabled));
	}

	private Component modeLabel() {
		return Component.translatable("player-highlighter.gui.mode", this.config.mode().displayName());
	}

	private Component panelLabel() {
		return Component.translatable("player-highlighter.gui.panel", this.onOff(this.config.panelEnabled));
	}

	private Component distanceLabel() {
		return Component.translatable("player-highlighter.gui.distance", this.onOff(this.config.showDistanceInPanel));
	}

	private Component tracerLabel() {
		return Component.translatable("player-highlighter.gui.tracer", this.onOff(this.config.tracerEnabled));
	}

	private Component sortOrderLabel() {
		return Component.translatable("player-highlighter.gui.panel_sort",
			this.config.panelSortOrder().displayName());
	}

	private Component cornerLabel() {
		return Component.translatable("player-highlighter.gui.corner", this.config.panelCorner().displayName());
	}

	private Component rangeLabel() {
		return this.config.useCustomChunkRadius
			? Component.translatable("player-highlighter.gui.range.custom")
			: Component.translatable("player-highlighter.gui.range.loaded");
	}

	private Component radiusLabel(final double value) {
		return this.config.useCustomChunkRadius
			? Component.translatable("player-highlighter.gui.radius", (int) Math.round(value))
			: Component.translatable("player-highlighter.gui.radius.follow");
	}

	private Component onOff(final boolean value) {
		return Component.translatable(value ? "player-highlighter.gui.on" : "player-highlighter.gui.off");
	}

	/** 纯文本标签（标题、分区标题等），不参与命中测试。 */
	private record Label(Component text, int x, int y, int color) {
	}
}
