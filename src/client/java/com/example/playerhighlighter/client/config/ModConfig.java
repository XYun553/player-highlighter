package com.example.playerhighlighter.client.config;

import com.example.playerhighlighter.client.core.ColorPalette;
import com.example.playerhighlighter.client.core.HighlightMode;
import com.example.playerhighlighter.client.core.PanelCorner;
import com.example.playerhighlighter.client.core.PanelSortOrder;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地配置数据模型，字段名与 {@code config/player-highlighter.json} 一一对应（SPEC 第 7 节）。
 *
 * <p>使用 Gson 的字段直读模式：字段全部给默认值，缺失的键保持默认值，
 * 因此旧版本配置文件升级后不会因为缺字段而崩溃；异常值统一由 {@link #sanitize()} 收口。
 */
public final class ModConfig {
	public static final String DEFAULT_SINGLE_COLOR = "#00E5FF";
	public static final float MIN_PANEL_SCALE = 0.5F;
	public static final float MAX_PANEL_SCALE = 2.0F;
	public static final int MIN_CHUNK_RADIUS = 1;
	public static final int MAX_CHUNK_RADIUS = 32;
	public static final int MIN_PANEL_OFFSET = 0;
	public static final int MAX_PANEL_OFFSET = 512;

	public boolean enabled = true;
	public String mode = HighlightMode.ALL_LOADED.name();
	public String singleTargetName = "";
	public String singleTargetColor = DEFAULT_SINGLE_COLOR;
	public List<String> selectedPlayers = new ArrayList<>();
	public boolean useCustomChunkRadius = false;
	public int customChunkRadius = 8;
	public boolean panelEnabled = true;
	public float panelScale = 1.0F;
	public String panelCorner = PanelCorner.TOP_RIGHT.name();
	public int panelOffsetX = 8;
	public int panelOffsetY = 8;
	public boolean showDistanceInPanel = true;
	/** 碰撞中心引导连线（Tracer）。旧配置文件缺失该字段时由字段初始值兜底为 false。 */
	public boolean tracerEnabled = false;
	/** HUD 图例排序方式。旧配置缺失 / null / 非法值统一回退 {@code DISTANCE}。 */
	public String panelSortOrder = PanelSortOrder.DISTANCE.name();
	/** 一键开关总开关的组合键。旧配置缺失该对象时由字段初始值兜底（未绑定）。 */
	public ToggleHotkey toggleHotkey = new ToggleHotkey();
	/**
	 * 配置结构版本。
	 *
	 * <p>26.3 把输入后端从 GLFW 换成 SDL，{@code ToggleHotkey#keyCode} 的语义
	 * 从「GLFW keycode」变成「SDL scancode」，两者数值完全不同，旧绑定无法直接沿用。
	 * 因此 {@link #sanitize()} 见到版本号低于 {@link #CONFIG_VERSION} 时会清空该绑定，
	 * 避免用户按一个莫名其妙的键。
	 */
	public int configVersion = 0;

	/** 当前配置结构版本：2 = MC 26.3（SDL scancode）。 */
	public static final int CONFIG_VERSION = 2;

	/** 容错后的模式枚举。 */
	public HighlightMode mode() {
		return HighlightMode.byName(this.mode);
	}

	public void setMode(final HighlightMode mode) {
		this.mode = (mode == null ? HighlightMode.ALL_LOADED : mode).name();
	}

	/** 容错后的面板锚点。 */
	public PanelCorner panelCorner() {
		return PanelCorner.byName(this.panelCorner);
	}

	public void setPanelCorner(final PanelCorner corner) {
		this.panelCorner = (corner == null ? PanelCorner.TOP_RIGHT : corner).name();
	}

	/** 容错后的面板排序方式。字段为 null 或非法值时回退 {@code DISTANCE}。 */
	public PanelSortOrder panelSortOrder() {
		return PanelSortOrder.byName(this.panelSortOrder);
	}

	public void setPanelSortOrder(final PanelSortOrder order) {
		this.panelSortOrder = (order == null ? PanelSortOrder.DISTANCE : order).name();
	}

	/**
	 * 容错后的组合键配置。
	 *
	 * <p>Gson 遇到 {@code "toggleHotkey": null} 会把字段直接置空，这里负责补回一个未绑定的默认实例，
	 * 保证调用方永远不需要判空。
	 */
	public ToggleHotkey toggleHotkey() {
		if (this.toggleHotkey == null) {
			this.toggleHotkey = new ToggleHotkey();
		}

		return this.toggleHotkey;
	}

	/** 单人模式使用的固定颜色，24 位 {@code 0xRRGGBB}。 */
	public int singleColorRgb() {
		return ColorPalette.parseHex(this.singleTargetColor, ColorPalette.parseHex(DEFAULT_SINGLE_COLOR, 0x00E5FF));
	}

	public void setSingleColorRgb(final int rgb) {
		this.singleTargetColor = ColorPalette.formatHex(rgb);
	}

	/** 名单里是否包含该玩家（忽略大小写，与 SPEC 第 2 节一致）。 */
	public boolean isSelected(final String playerName) {
		if (playerName == null || this.selectedPlayers == null) {
			return false;
		}

		for (String name : this.selectedPlayers) {
			if (name != null && name.equalsIgnoreCase(playerName)) {
				return true;
			}
		}

		return false;
	}

	/** 勾选 / 取消勾选某个玩家名，保持列表内大小写不重复。 */
	public void setSelected(final String playerName, final boolean selected) {
		if (playerName == null) {
			return;
		}

		final String trimmed = playerName.trim();
		if (trimmed.isEmpty()) {
			return;
		}

		if (this.selectedPlayers == null) {
			this.selectedPlayers = new ArrayList<>();
		}

		for (int i = this.selectedPlayers.size() - 1; i >= 0; i--) {
			final String existing = this.selectedPlayers.get(i);
			if (existing != null && existing.equalsIgnoreCase(trimmed)) {
				if (!selected) {
					this.selectedPlayers.remove(i);
				}

				return;
			}
		}

		if (selected) {
			this.selectedPlayers.add(trimmed);
		}
	}

	/**
	 * 把反序列化得到的任意脏数据收敛到合法范围，并保证所有引用类型字段非空。
	 * 每次 load / save 都会调用，是配置健壮性的唯一收口点。
	 */
	public void sanitize() {
		if (this.mode == null) {
			this.mode = HighlightMode.ALL_LOADED.name();
		} else {
			this.mode = mode().name();
		}

		if (this.singleTargetName == null) {
			this.singleTargetName = "";
		} else {
			this.singleTargetName = this.singleTargetName.trim();
		}

		if (this.singleTargetColor == null) {
			this.singleTargetColor = DEFAULT_SINGLE_COLOR;
		}

		this.singleTargetColor = ColorPalette.formatHex(this.singleColorRgb());

		if (this.selectedPlayers == null) {
			this.selectedPlayers = new ArrayList<>();
		} else {
			final List<String> cleaned = new ArrayList<>(this.selectedPlayers.size());

			for (String name : this.selectedPlayers) {
				if (name == null) {
					continue;
				}

				final String trimmed = name.trim();
				if (trimmed.isEmpty()) {
					continue;
				}

				boolean duplicated = false;
				for (String kept : cleaned) {
					if (kept.equalsIgnoreCase(trimmed)) {
						duplicated = true;
						break;
					}
				}

				if (!duplicated) {
					cleaned.add(trimmed);
				}
			}

			this.selectedPlayers = cleaned;
		}

		this.panelCorner = panelCorner().name();
		this.panelSortOrder = panelSortOrder().name();
		this.panelScale = clamp(this.panelScale, MIN_PANEL_SCALE, MAX_PANEL_SCALE);
		this.customChunkRadius = clamp(this.customChunkRadius, MIN_CHUNK_RADIUS, MAX_CHUNK_RADIUS);
		this.panelOffsetX = clamp(this.panelOffsetX, MIN_PANEL_OFFSET, MAX_PANEL_OFFSET);
		this.panelOffsetY = clamp(this.panelOffsetY, MIN_PANEL_OFFSET, MAX_PANEL_OFFSET);

		final ToggleHotkey hotkey = this.toggleHotkey();

		if (this.configVersion < CONFIG_VERSION) {
			// 26.2 的 keyCode 是 GLFW keycode，26.3 是 SDL scancode，数值空间完全不同。
			// 与其猜一个映射表，不如让用户重录一次。
			hotkey.clear();
			this.configVersion = CONFIG_VERSION;
		}

		if (hotkey.keyCode < NO_KEY) {
			hotkey.keyCode = NO_KEY;
		}

		// 未绑定就顺手清掉残留修饰键，避免配置里出现「keyCode=-1 但 ctrl=true」这种半残状态。
		if (!hotkey.isBound()) {
			hotkey.ctrl = false;
			hotkey.alt = false;
			hotkey.shift = false;
		}
	}

	/** {@link ToggleHotkey#keyCode} 的「未绑定」哨兵值。 */
	public static final int NO_KEY = -1;

	/**
	 * 一键开关总开关的组合键。
	 *
	 * <p>字段全部是 Gson 直读的公有字段；{@code keyCode} 用 SDL scancode
	 * （26.3 起输入后端换成了 SDL，{@code KEY_H = 11}），{@code -1} 表示未绑定。修饰键只记 Ctrl / Alt / Shift 三个，
	 * 与 {@code KeyEvent#hasControlDown() / hasAltDown() / hasShiftDown()} 一一对应。
	 */
	public static final class ToggleHotkey {
		public int keyCode = NO_KEY;
		public boolean ctrl;
		public boolean alt;
		public boolean shift;

		public boolean isBound() {
			return this.keyCode != NO_KEY;
		}

		public void bind(final int keyCode, final boolean ctrl, final boolean alt, final boolean shift) {
			this.keyCode = keyCode;
			this.ctrl = ctrl;
			this.alt = alt;
			this.shift = shift;
		}

		public void clear() {
			this.bind(NO_KEY, false, false, false);
		}
	}

	private static float clamp(final float value, final float min, final float max) {
		if (Float.isNaN(value)) {
			return min;
		}

		return Math.max(min, Math.min(value, max));
	}

	private static int clamp(final int value, final int min, final int max) {
		return Math.max(min, Math.min(value, max));
	}
}
