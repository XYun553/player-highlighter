package com.example.playerhighlighter.client.core;

import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.lwjgl.glfw.GLFW;

/**
 * 「一键开关总开关」组合键的运行时逻辑与展示逻辑。
 *
 * <p>26.2 的按键链路（已核对本地反编译源码）：
 * <pre>
 * InputConstants.setupKeyboardCallbacks(...) → KeyEvent
 *   → Minecraft#execute → KeyboardHandler#keyPress(long handle, int action, KeyEvent event)
 * </pre>
 * {@code action} 是 GLFW 动作码：{@code GLFW_PRESS = 1}、{@code GLFW_REPEAT = 2}、{@code GLFW_RELEASE = 0}。
 * 只有 {@code PRESS} 才算一次触发，长按连发与松开都必须忽略。
 *
 * <p>这里刻意不做「消费按键」（不 cancel）：{@code keyPress} 是所有键盘输入的公共入口，
 * 在其中取消会把移动、快捷键等一并吃掉。因此热键与主键自身的原有功能会同时生效——
 * 这是热键类模组的常规行为。
 */
public final class ToggleHotkeyHandler {
	/** 左右 Ctrl / Shift / Alt / Super 的 GLFW 键码：录制时按到它们应继续等待主键。 */
	private static final int[] PURE_MODIFIER_KEYS = {
		GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT,
		GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL,
		GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT,
		GLFW.GLFW_KEY_LEFT_SUPER, GLFW.GLFW_KEY_RIGHT_SUPER
	};

	private ToggleHotkeyHandler() {
	}

	/**
	 * 在 {@code KeyboardHandler#keyPress} 的 HEAD 调用。
	 *
	 * <p>四个前置条件缺一不可：已绑定、按下瞬间、无界面且在游戏中、主键与修饰键精确匹配。
	 */
	public static void handleKeyPress(final long windowHandle, final KeyEvent event) {
		final Minecraft minecraft = Minecraft.getInstance();

		// 与原版一致：只接受主窗口的按键事件。
		if (minecraft == null || windowHandle != minecraft.getWindow().handle()) {
			return;
		}

		// 聊天栏打字、开背包、主菜单、加载界面一律不触发。
		if (minecraft.gui.screen() != null || minecraft.level == null || minecraft.player == null) {
			return;
		}

		final ModConfig config = ConfigManager.get();
		final ModConfig.ToggleHotkey hotkey = config.toggleHotkey();

		if (!hotkey.isBound() || event.key() != hotkey.keyCode) {
			return;
		}

		// 修饰键精确匹配：绑 H 时按 Ctrl+H 不触发，反之亦然。
		if (event.hasControlDown() != hotkey.ctrl
			|| event.hasAltDown() != hotkey.alt
			|| event.hasShiftDown() != hotkey.shift) {
			return;
		}

		config.enabled = !config.enabled;

		// 立即重扫：高亮表、HUD 面板、连线与 EntityCulling 动态白名单都读同一份缓存/开关，
		// 关掉时 isHighlighted 当帧即返回 false，打开时下一 tick 补回目标。
		HighlightManager.getInstance().requestRescan();
		ConfigManager.save(config);

		minecraft.gui.hud.setOverlayMessage(
			Component.translatable(config.enabled
				? "player-highlighter.hotkey.on"
				: "player-highlighter.hotkey.off"),
			false);
	}

	/** 是否是不带主键的纯修饰键。 */
	public static boolean isPureModifier(final int keyCode) {
		for (int modifier : PURE_MODIFIER_KEYS) {
			if (modifier == keyCode) {
				return true;
			}
		}

		return false;
	}

	/**
	 * 组合键的可读文本：{@code Ctrl+Shift+H}，无空格拼接以免按钮文字溢出。
	 *
	 * <p>主键名取自 {@code InputConstants.Type.KEYSYM.getOrCreate(keyCode).getDisplayName()}，
	 * 与游戏内按键设置的显示保持一致（含本地化）。
	 */
	public static Component describe(final ModConfig.ToggleHotkey hotkey) {
		if (hotkey == null || !hotkey.isBound()) {
			return Component.translatable("player-highlighter.hotkey.unbound");
		}

		final MutableComponent text = Component.empty();
		boolean hasModifier = false;

		if (hotkey.ctrl) {
			text.append(Component.translatable("player-highlighter.hotkey.ctrl"));
			hasModifier = true;
		}

		if (hotkey.alt) {
			if (hasModifier) {
				text.append(separator());
			}

			text.append(Component.translatable("player-highlighter.hotkey.alt"));
			hasModifier = true;
		}

		if (hotkey.shift) {
			if (hasModifier) {
				text.append(separator());
			}

			text.append(Component.translatable("player-highlighter.hotkey.shift"));
			hasModifier = true;
		}

		if (hasModifier) {
			text.append(separator());
		}

		text.append(InputConstants.Type.KEYSYM.getOrCreate(hotkey.keyCode).getDisplayName());
		return text;
	}

	private static Component separator() {
		return Component.translatable("player-highlighter.hotkey.separator");
	}
}
