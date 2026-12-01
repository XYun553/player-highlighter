package com.example.playerhighlighter.client.core;

import net.minecraft.network.chat.Component;

import java.util.Comparator;

/**
 * HUD 颜色图例面板的排序方式。
 *
 * <p>两种排序都带完整的次级比较键，保证同一帧内多次读取的顺序稳定、不会因为
 * {@code ConcurrentHashMap} 的迭代顺序而抖动：
 * <ul>
 *     <li>{@link #DISTANCE}：距离升序 → 玩家名（忽略大小写）→ UUID。</li>
 *     <li>{@link #ALPHABETICAL}：玩家名（忽略大小写）→ 原始玩家名（区分大小写）→ UUID。</li>
 * </ul>
 *
 * <p>比较器本身不依赖任何客户端状态，可以直接脱离游戏做回归校验。
 */
public enum PanelSortOrder {
	DISTANCE("distance"),
	ALPHABETICAL("alphabetical");

	private static final String TRANSLATION_PREFIX = "player-highlighter.panel.sort.";
	private static final PanelSortOrder[] VALUES = values();

	/** 名称比较：忽略大小写，并对 null 兜底（正常路径下玩家名不会为 null）。 */
	private static final Comparator<String> NAME_IGNORE_CASE =
		Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER);

	/** 原始名称比较：区分大小写，仅用于同一忽略大小写名称的稳定排序。 */
	private static final Comparator<String> NAME_NATURAL =
		Comparator.nullsFirst(Comparator.naturalOrder());

	private final String id;

	PanelSortOrder(final String id) {
		this.id = id;
	}

	public String id() {
		return this.id;
	}

	public Component displayName() {
		return Component.translatable(TRANSLATION_PREFIX + this.id);
	}

	public PanelSortOrder next() {
		return VALUES[(this.ordinal() + 1) % VALUES.length];
	}

	/**
	 * 该排序方式对应的比较器。距离与名称的比较均为升序。
	 */
	public Comparator<HighlightEntry> comparator() {
		if (this == ALPHABETICAL) {
			return Comparator.comparing(HighlightEntry::name, NAME_IGNORE_CASE)
				.thenComparing(HighlightEntry::name, NAME_NATURAL)
				.thenComparing(HighlightEntry::uuid);
		}

		return Comparator.comparingDouble(HighlightEntry::distance)
			.thenComparing(HighlightEntry::name, NAME_IGNORE_CASE)
			.thenComparing(HighlightEntry::uuid);
	}

	/**
	 * 容错解析：名字或 id 均可，大小写不敏感；无法识别时回退 {@link #DISTANCE}。
	 */
	public static PanelSortOrder byName(final String name) {
		if (name != null) {
			final String trimmed = name.trim();

			for (PanelSortOrder order : VALUES) {
				if (order.name().equalsIgnoreCase(trimmed) || order.id.equalsIgnoreCase(trimmed)) {
					return order;
				}
			}
		}

		return DISTANCE;
	}
}
