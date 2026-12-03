package com.example.playerhighlighter.client.mixin;

import com.example.playerhighlighter.client.core.HighlightManager;
import com.example.playerhighlighter.client.render.RenderScope;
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
 *
 * <p><b>作用域限制</b>：只有 {@link RenderScope#isWorldEntityExtraction()} 为真——即当前正处于
 * {@code LevelExtractor#extractVisibleEntities} 的主世界批量提取阶段——才允许覆写。
 * 其余时刻（Xaero's Minimap / World Map 离屏烘培玩家头像、GUI 实体预览、刷怪笼展示实体等）
 * 一律返回原版结果，避免把第三方模组的离屏产物一起染成高亮色。
 *
 * <p><b>与 {@code EntityMixin#playerhighlighter$glowForExtractionAndCulling} 的分工</b>：
 * 原版本方法体第一部分就是 {@code entity.isCurrentlyGlowing()}，那一条已由 EntityMixin 覆写，
 * 因此在提取阶段本注入其实是冗余的。保留它是为了让「提取阶段强制发光」这一意图
 * 在唯一被原版调用的渲染判定入口上显式成立——万一某个实体子类重写了
 * {@code isCurrentlyGlowing()} 且不调用 super，这里仍能兜住。
 *
 * <p>反过来，后台剔除线程（EntityCulling {@code CullTask}）调用本方法时，
 * 这里按作用域规则<b>不</b>介入，但原版方法体会转发到已被覆写的
 * {@code isCurrentlyGlowing()}，从而拿到 {@code true}，这正是剔除豁免所需的结果。
 */
@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void playerhighlighter$forceGlowing(final Entity entity, final CallbackInfoReturnable<Boolean> callback) {
		if (!RenderScope.isWorldEntityExtraction()) {
			return;
		}

		if (HighlightManager.getInstance().isHighlighted(entity)) {
			callback.setReturnValue(true);
		}
	}
}
