package com.example.playerhighlighter.client.gui.widget;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * 通用数值滑块：内部归一化到 [0, 1]，对外按 {@code min ~ max} 的数值区间回调。
 *
 * <p>基于原版 {@link AbstractSliderButton}，只实现 {@code updateMessage()} 与 {@code applyValue()}，
 * 因此外观、拖拽与键盘操作全部沿用原版行为。
 */
public final class ValueSlider extends AbstractSliderButton {
	private final double min;
	private final double max;
	private final double step;
	private final DoubleConsumer onChange;
	private final DoubleFunction<Component> formatter;

	private boolean ready;

	public ValueSlider(final int x, final int y, final int width, final int height, final double min, final double max,
			final double step, final double initialValue, final DoubleConsumer onChange,
			final DoubleFunction<Component> formatter) {
		super(x, y, width, height, Component.empty(), toNormalized(min, max, initialValue));
		this.min = min;
		this.max = max;
		this.step = step;
		this.onChange = onChange;
		this.formatter = formatter;
		this.ready = true;
		this.updateMessage();
	}

	@Override
	protected void updateMessage() {
		// 父类构造期也可能触发，此时字段尚未赋值。
		if (!this.ready) {
			return;
		}

		this.setMessage(this.formatter.apply(this.currentValue()));
	}

	@Override
	protected void applyValue() {
		if (!this.ready) {
			return;
		}

		this.onChange.accept(this.currentValue());
	}

	/** 当前按步长吸附后的真实数值。 */
	public double currentValue() {
		final double raw = this.min + (this.max - this.min) * this.value;

		if (this.step <= 0.0) {
			return raw;
		}

		final double snapped = this.min + Math.round((raw - this.min) / this.step) * this.step;
		return Math.max(this.min, Math.min(this.max, snapped));
	}

	private static double toNormalized(final double min, final double max, final double value) {
		if (max <= min) {
			return 0.0;
		}

		final double clamped = Math.max(min, Math.min(max, value));
		return (clamped - min) / (max - min);
	}
}
