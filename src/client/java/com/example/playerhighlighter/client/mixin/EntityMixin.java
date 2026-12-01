package com.example.playerhighlighter.client.mixin;

import com.example.playerhighlighter.client.core.HighlightManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 注入点 2：{@code Entity#getTeamColor()} 的原版实现为
 * <pre>
 * public int getTeamColor() {
 *     Team team = this.getTeam();
 *     return team != null &amp;&amp; team.getColor().isPresent() ? team.getColor().get().rgb() : 16777215;
 * }
 * </pre>
 * 返回值是 24 位 {@code 0xRRGGBB}，由 {@code EntityRenderer#extractRenderState} 里的
 * {@code state.outlineColor = appearsGlowing ? ARGB.opaque(entity.getTeamColor()) : 0;} 消费。
 * 因此这里直接返回自定义颜色即可无缝接入原版发光轮廓管线，无需触碰 OpenGL / Blaze3D。
 *
 * <p>Mixin 体只做一次委托调用，未命中时保持原版逻辑不变。
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void playerhighlighter$overrideOutlineColor(final CallbackInfoReturnable<Integer> callback) {
		final int color = HighlightManager.getInstance().getHighlightColor((Entity) (Object) this);

		if (color != HighlightManager.NO_COLOR) {
			callback.setReturnValue(color);
		}
	}
}
