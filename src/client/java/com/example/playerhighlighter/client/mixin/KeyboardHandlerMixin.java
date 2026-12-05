package com.example.playerhighlighter.client.mixin;

import com.example.playerhighlighter.client.core.ToggleHotkeyHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 全局组合键监听：在 26.2 唯一的键盘入口上挂一个最小钩子。
 *
 * <p>已核对的真实签名（{@code KeyboardHandler.java:427}）：
 * <pre>
 * private void keyPress(final long handle, final @KeyEvent.Action int action, final KeyEvent event)
 * </pre>
 * 调用链是 {@code InputConstants.setupKeyboardCallbacks} 的 SDL 回调
 * → {@code new KeyEvent(...)} → {@code Minecraft#execute} → 本方法，
 * 因此它始终跑在客户端主线程上，可以直接读写配置与 HUD 状态，不需要额外切线程。
 *
 * <p><b>只监听不拦截</b>：不调用 {@code callback.cancel()}。这是所有键盘输入的公共入口，
 * 取消会把移动、物品栏、F3 组合键一并吃掉。
 *
 * <p>{@code action} 的取值见 {@link InputConstants}：{@code PRESS = 1}、{@code RELEASE = 0}、{@code REPEAT = -1}
 * （26.3 起输入后端是 SDL，REPEAT 不再是 2）。这里只放行 {@code PRESS}，长按连发不会反复翻转开关。
 */
@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void playerhighlighter$toggleHotkey(final long handle, final int action, final KeyEvent event,
			final CallbackInfo callback) {
		if (action != InputConstants.PRESS) {
			return;
		}

		ToggleHotkeyHandler.handleKeyPress(handle, event);
	}
}
