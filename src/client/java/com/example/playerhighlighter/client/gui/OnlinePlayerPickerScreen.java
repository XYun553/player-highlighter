package com.example.playerhighlighter.client.gui;

import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import com.example.playerhighlighter.client.gui.widget.OnlinePlayerList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 在线玩家头像选择页：单人模式下「填入在线玩家」打开的子页面。
 *
 * <p>数据源是 {@code Minecraft#getConnection(): ClientPacketListener} 的
 * {@code getOnlinePlayers(): Collection<PlayerInfo>}，排除本地玩家后按名称排序；
 * 头像由 {@link OnlinePlayerList} 用 {@code PlayerFaceExtractor} 绘制。
 *
 * <p>选中即生效：写入配置 → 同步父页面 → 自动返回 {@link HighlightSettingsScreen}。
 * ESC 走 {@link Screen#keyPressed} → {@link #onClose()}，同样只返回父页面、不改动输入框内容。
 */
public final class OnlinePlayerPickerScreen extends Screen {
	private static final int MAX_CONTENT_WIDTH = 300;
	private static final int MIN_CONTENT_WIDTH = 180;
	private static final int PANEL_PADDING = 8;
	private static final int SEARCH_HEIGHT = 20;
	private static final int LIST_GAP = 6;
	private static final int BACK_GAP = 8;
	private static final int BACK_BUTTON_WIDTH = 120;
	private static final int BACK_BUTTON_HEIGHT = 20;
	private static final int MAX_LIST_HEIGHT = 140;
	private static final int MIN_LIST_HEIGHT = 44;

	private static final int BACKDROP_COLOR = 0xA8000000;
	private static final int BACKDROP_BORDER_COLOR = 0x30FFFFFF;

	private final HighlightSettingsScreen parent;
	private final List<PlayerInfo> candidates = new ArrayList<>();

	private @Nullable EditBox searchBox;
	private @Nullable OnlinePlayerList list;

	private int panelX;
	private int panelY;
	private int panelWidth;
	private int panelHeight;

	public OnlinePlayerPickerScreen(final HighlightSettingsScreen parent) {
		super(Component.translatable("player-highlighter.picker.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		super.init();

		this.candidates.clear();
		this.candidates.addAll(this.collectPlayers());

		final int contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(MIN_CONTENT_WIDTH, this.width - 16));
		final int left = (this.width - contentWidth) / 2;
		final int listHeight = Math.max(MIN_LIST_HEIGHT, Math.min(MAX_LIST_HEIGHT, this.height - 70));
		final int contentHeight = SEARCH_HEIGHT + LIST_GAP + listHeight + BACK_GAP + BACK_BUTTON_HEIGHT;
		final int top = Math.max(8, (this.height - contentHeight) / 2);

		this.searchBox = new EditBox(this.font, left, top, contentWidth, SEARCH_HEIGHT,
			Component.translatable("player-highlighter.picker.search"));
		this.searchBox.setMaxLength(32);
		this.searchBox.setHint(Component.translatable("player-highlighter.picker.search_hint"));
		this.searchBox.setResponder(value -> this.applyFilter());
		this.addRenderableWidget(this.searchBox);

		this.list = new OnlinePlayerList(left, top + SEARCH_HEIGHT + LIST_GAP, contentWidth, listHeight,
			() -> ConfigManager.get().singleTargetName, this::pick);
		this.addRenderableWidget(this.list);
		this.applyFilter();

		final int backY = top + SEARCH_HEIGHT + LIST_GAP + listHeight + BACK_GAP;
		this.addRenderableWidget(Button
			.builder(Component.translatable("player-highlighter.picker.back"), button -> this.onClose())
			.bounds((this.width - BACK_BUTTON_WIDTH) / 2, backY, BACK_BUTTON_WIDTH, BACK_BUTTON_HEIGHT)
			.build());

		this.panelX = Math.max(0, left - PANEL_PADDING);
		this.panelY = Math.max(0, top - PANEL_PADDING);
		this.panelWidth = Math.min(this.width, contentWidth + PANEL_PADDING * 2);
		this.panelHeight = Math.max(0, Math.min(this.height - this.panelY,
			contentHeight + PANEL_PADDING * 2));
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY,
			final float a) {
		if (this.panelWidth > 0 && this.panelHeight > 0) {
			graphics.fill(this.panelX, this.panelY, this.panelX + this.panelWidth, this.panelY + this.panelHeight,
				BACKDROP_COLOR);
			graphics.outline(this.panelX, this.panelY, this.panelWidth, this.panelHeight, BACKDROP_BORDER_COLOR);
		}

		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	@Override
	public void onClose() {
		// 只返回父页面，不写配置、不动输入框。
		this.minecraft.gui.setScreen(this.parent);
	}

	/** 选中某位玩家：立即落盘 + 同步父页面输入框 + 返回。 */
	private void pick(final PlayerInfo info) {
		final String name = info.getProfile().name();

		if (name == null || name.isBlank()) {
			return;
		}

		final ModConfig config = ConfigManager.get();
		config.singleTargetName = name.trim();
		ConfigManager.save(config);

		this.parent.applySingleTargetName(config.singleTargetName);
		this.minecraft.gui.setScreen(this.parent);
	}

	/** 按搜索框内容做忽略大小写的子串过滤，并刷新列表。 */
	private void applyFilter() {
		final String query = this.searchBox == null ? "" : this.searchBox.getValue().trim().toLowerCase(Locale.ROOT);
		final List<PlayerInfo> filtered = new ArrayList<>();

		for (PlayerInfo info : this.candidates) {
			final String name = info.getProfile().name();

			if (name == null) {
				continue;
			}

			if (query.isEmpty() || name.toLowerCase(Locale.ROOT).contains(query)) {
				filtered.add(info);
			}
		}

		if (this.list != null) {
			this.list.setEntries(filtered);
		}
	}

	private List<PlayerInfo> collectPlayers() {
		final List<PlayerInfo> result = new ArrayList<>();
		final ClientPacketListener connection = this.minecraft.getConnection();

		if (connection == null) {
			return result;
		}

		final String selfName = this.minecraft.player == null ? "" : this.minecraft.player.getScoreboardName();

		for (PlayerInfo info : connection.getOnlinePlayers()) {
			final String name = info.getProfile().name();

			if (name == null || name.isBlank() || name.equalsIgnoreCase(selfName)) {
				continue;
			}

			result.add(info);
		}

		result.sort(Comparator.comparing(info -> info.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
		return result;
	}
}
