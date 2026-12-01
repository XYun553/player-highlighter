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
