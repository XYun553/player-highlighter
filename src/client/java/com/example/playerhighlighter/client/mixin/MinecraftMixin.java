package com.example.playerhighlighter.client.mixin;

import com.example.playerhighlighter.client.core.HighlightManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 注入点 1：{@code Minecraft#shouldEntityAppearGlowing(Entity)} 的原版实现为
 * <pre>
 * public boolean shouldEntityAppearGlowing(final Entity entity) {
 *     return entity.isCurrentlyGlowing()
 *         || this.player != null &amp;&amp; this.player.isSpectator() &amp;&amp; this.options.keySpectatorOutlines.isDown() &amp;&amp; entity.is(EntityTypes.PLAYER);
 * }
 * </pre>
 * 该方法被 {@code EntityRenderer#extractRenderState} 调用，结果决定 {@code EntityRenderState#outlineColor}
 * 是否非 0（{@code EntityRenderState#appearsGlowing()} 即 {@code outlineColor != 0}），
 * 而 {@code LevelRenderer} 只在 {@code outlineColor != 0} 时才提交实体轮廓几何。
 *
 * <p>Mixin 体只做一次委托调用，业务判断全部在 {@link HighlightManager} 内。
 */
@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void playerhighlighter$forceGlowing(final Entity entity, final CallbackInfoReturnable<Boolean> callback) {
		if (HighlightManager.getInstance().isHighlighted(entity)) {
			callback.setReturnValue(true);
		}
	}
}
