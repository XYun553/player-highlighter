package com.example.playerhighlighter.client.mixin;

import com.example.playerhighlighter.client.render.RenderScope;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 作用域守卫：把「强制发光 + 颜色覆写」精确限制在主世界实体提取阶段。
 *
 * <p><b>26.2 的真实调用链</b>（已逐行核对本地反编译源码）：
 * <pre>
 * GameRenderer#renderLevel
 *   └─ LevelExtractor#extract(...)                                  LevelExtractor.java:93
 *        └─ LevelExtractor#extractVisibleEntities(Camera, Frustum, DeltaTracker, LevelRenderState)
 *        │                                                          LevelExtractor.java:212
 *             └─ LevelExtractor#extractEntity(entity, partialTick)   LevelExtractor.java:252
 *                  └─ EntityRenderDispatcher#extractEntity(entity, partialTicks)
 *                       │                                           EntityRenderDispatcher.java:129
 *                       └─ EntityRenderer#createRenderState(...)
 *                            └─ EntityRenderer#extractRenderState(...)      EntityRenderer.java:241-242
 *                                 ├─ minecraft.shouldEntityAppearGlowing(entity)
 *                                 └─ state.outlineColor = appearsGlowing
 *                                          ? ARGB.opaque(entity.getTeamColor()) : 0
 * </pre>
 *
 * <p>注意 26.2 里批量提取实体的方法已经不在 {@code LevelRenderer}，而是搬到了
 * {@code net.minecraft.client.renderer.extract.LevelExtractor}，所以守卫放在这里而不是 LevelRenderer。
 *
 * <p>只在 {@code extractVisibleEntities} 的 {@code HEAD} / {@code RETURN} 之间打开标记：
 * 范围精确到「主世界这一帧的可见实体状态提取」，既没有放宽到整个 {@code renderLevel}，
 * 也没有覆盖方块实体、天空、区块网格等其他提取环节。
 * Xaero 这类离屏调用发生在关卡提取之外，此时标记为 {@code false}，原版逻辑原样放行。
 *
 * <h2>为什么 priority = 500</h2>
 * Mixin 的 priority 是「数值越小越先应用」，默认 1000。同一注入点上先被应用的 mixin，
 * 其回调在字节码里排得更靠前，因此 {@code 500} 能保证本作用域在任何使用默认优先级的
 * 模组（Sodium 的区块可见性剔除等）之前打开，避免它们先按 {@code false} 判定把墙后玩家剔掉。
 * 若某个模组显式用了更小的 priority，可按同样思路继续下调。
 */
@Mixin(value = LevelExtractor.class, priority = 500)
public class LevelExtractorMixin {
	@Inject(method = "extractVisibleEntities", at = @At("HEAD"))
	private void playerhighlighter$enterEntityExtraction(final Camera camera, final Frustum frustum,
			final DeltaTracker deltaTracker, final LevelRenderState output, final CallbackInfo callback) {
		RenderScope.enterWorldEntityExtraction();
	}

	@Inject(method = "extractVisibleEntities", at = @At("RETURN"))
	private void playerhighlighter$exitEntityExtraction(final Camera camera, final Frustum frustum,
			final DeltaTracker deltaTracker, final LevelRenderState output, final CallbackInfo callback) {
		RenderScope.exitWorldEntityExtraction();
	}

	/**
	 * 兜底重置：关卡提取入口先把深度清零，再重新进入。
	 *
	 * <p>若上一次提取在 {@code extractVisibleEntities} 内抛出异常（26.2 的
	 * {@code EntityRenderDispatcher#extractEntity} 会把它包成 {@code ReportedException}），
	 * {@code RETURN} 注入点不会执行，标记就会残留为 {@code true}。
	 * 这里在下一帧入口无条件清零，保证标记不会跨帧泄漏到离屏渲染路径。
	 */
	@Inject(method = "extract", at = @At("HEAD"))
	private void playerhighlighter$resetScopeOnExtract(final DeltaTracker deltaTracker, final Camera camera,
			final float deltaPartialTick, final CallbackInfo callback) {
		RenderScope.reset();
	}
}
