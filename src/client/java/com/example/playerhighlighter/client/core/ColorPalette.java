package com.example.playerhighlighter.client.core;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * HSV 黄金角配色器。
 *
 * <p>设计要点（对应 SPEC 第 4 节）：
 * <ul>
 *     <li>不做无约束随机，避免出现暗灰、纯黑或相邻撞色；固定高饱和度与高亮度。</li>
 *     <li>每分配一个新玩家，色相累加黄金角 137.508°，使任意数量的玩家颜色都尽量分散。</li>
 *     <li>按玩家 {@link UUID} 做会话级缓存，玩家短暂离开已加载区块再回来时颜色保持不变。</li>
 * </ul>
 */
public final class ColorPalette {
	/** 黄金角，单位：度。 */
	public static final float GOLDEN_ANGLE_DEGREES = 137.508F;

	private static final float SATURATION = 0.85F;
	private static final float BRIGHTNESS = 1.0F;
	private static final int RGB_MASK = 0xFFFFFF;

	private final Map<UUID, Integer> assignedColors = new ConcurrentHashMap<>();

	private float baseHue = ThreadLocalRandom.current().nextFloat() * 360.0F;
	private int assignedCount = 0;

	/**
	 * 取得（或首次分配）该玩家的颜色。返回值恒为 24 位 {@code 0xRRGGBB}。
	 */
	public int colorFor(final UUID uuid) {
		if (uuid == null) {
			return 0xFFFFFF;
		}

		final Integer cached = this.assignedColors.get(uuid);
		if (cached != null) {
			return cached;
		}

		// 分配路径串行化，保证并发调用时计数器与色相不会重复。
		synchronized (this) {
			final Integer existing = this.assignedColors.get(uuid);
			if (existing != null) {
				return existing;
			}

			final float hue = (this.baseHue + this.assignedCount * GOLDEN_ANGLE_DEGREES) % 360.0F;
			this.assignedCount++;

			final int rgb = hsvToRgb(hue, SATURATION, BRIGHTNESS);
			this.assignedColors.put(uuid, rgb);
			return rgb;
		}
	}

	/** 是否已经为某个玩家分配过颜色（仅用于调试/统计，不参与渲染）。 */
	public boolean hasColor(final UUID uuid) {
		return uuid != null && this.assignedColors.containsKey(uuid);
	}

	/**
	 * 「重新随机颜色」：清空映射并重新抽取基准色相，下次扫描会重新分配一整套颜色。
	 */
	public void reset() {
		synchronized (this) {
			this.assignedColors.clear();
			this.assignedCount = 0;
			this.baseHue = ThreadLocalRandom.current().nextFloat() * 360.0F;
		}
	}

	/** HSV -> 24 位 RGB。{@code hue} 以度为单位，会自动归一化到 [0, 360)。 */
	public static int hsvToRgb(final float hue, final float saturation, final float brightness) {
		final float h = ((hue % 360.0F) + 360.0F) % 360.0F;
		final float s = clamp01(saturation);
		final float v = clamp01(brightness);

		final float chroma = v * s;
		final float hueSection = h / 60.0F;
		final float second = chroma * (1.0F - Math.abs(hueSection % 2.0F - 1.0F));

		final float r;
		final float g;
		final float b;

		switch ((int) hueSection) {
			case 0 -> {
				r = chroma;
				g = second;
				b = 0.0F;
			}
			case 1 -> {
				r = second;
				g = chroma;
				b = 0.0F;
			}
			case 2 -> {
				r = 0.0F;
				g = chroma;
				b = second;
			}
			case 3 -> {
				r = 0.0F;
				g = second;
				b = chroma;
			}
			case 4 -> {
				r = second;
				g = 0.0F;
				b = chroma;
			}
			default -> {
				r = chroma;
				g = 0.0F;
				b = second;
			}
		}

		final float match = v - chroma;
		final int red = Math.round((r + match) * 255.0F);
		final int green = Math.round((g + match) * 255.0F);
		final int blue = Math.round((b + match) * 255.0F);

		return (clampChannel(red) << 16) | (clampChannel(green) << 8) | clampChannel(blue);
	}

	/**
	 * 解析 {@code #RRGGBB} / {@code RRGGBB}（也容忍 {@code #AARRGGBB}）形式的颜色字符串。
	 *
	 * @param text     待解析文本，可为 {@code null}
	 * @param fallback 解析失败时返回的 24 位 RGB 兜底值
	 */
	public static int parseHex(final String text, final int fallback) {
		if (text == null) {
			return fallback & RGB_MASK;
		}

		String cleaned = text.trim();
		if (cleaned.startsWith("#")) {
			cleaned = cleaned.substring(1);
		}

		if (cleaned.length() != 6 && cleaned.length() != 8) {
			return fallback & RGB_MASK;
		}

		for (int i = 0; i < cleaned.length(); i++) {
			if (Character.digit(cleaned.charAt(i), 16) < 0) {
				return fallback & RGB_MASK;
			}
		}

		try {
			final long value = Long.parseLong(cleaned, 16);
			return (int) (value & RGB_MASK);
		} catch (NumberFormatException exception) {
			return fallback & RGB_MASK;
		}
	}

	/** 转成设置界面里展示的 {@code #RRGGBB} 形式。 */
	public static String formatHex(final int rgb) {
		return String.format(Locale.ROOT, "#%06X", rgb & RGB_MASK);
	}

	private static float clamp01(final float value) {
		if (value < 0.0F) {
			return 0.0F;
		}

		return Math.min(value, 1.0F);
	}

	private static int clampChannel(final int channel) {
		return Math.max(0, Math.min(channel, 255));
	}
}
