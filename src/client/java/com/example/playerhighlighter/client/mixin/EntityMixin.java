package com.example.playerhighlighter.client.mixin;

import com.example.playerhighlighter.client.core.HighlightManager;
import com.example.playerhighlighter.client.render.RenderScope;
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
 *
 * <p><b>作用域限制</b>：与 {@code MinecraftMixin} 同源，只在
 * {@code LevelExtractor#extractVisibleEntities} 执行期间生效。26.2 全库里
 * {@code getTeamColor()} 唯一的渲染消费点就是上面那行 {@code outlineColor} 赋值，
 * 但它同样会被第三方模组的离屏实体渲染间接触发，因此必须一起收窄。
 *
 * <p><b>为什么不再拦截 {@code Entity#isCurrentlyGlowing()}</b>：曾经按「提取作用域内 或 非渲染线程」
 * 放行过该方法，试图让 EntityCulling 的后台剔除任务豁免高亮玩家。反汇编 EntityCulling 1.12.2 后发现
 * 这条推断不成立——它的 {@code CullTask} 从不调用 {@code isCurrentlyGlowing}，而是读
 * {@code Cullable#isShouldEntityAppearGlowing()} 这个在<b>客户端 tick</b>期间写好的缓存字段。
 * 因此该覆写实际不起作用，已移除；EntityCulling 的豁免改由
 * {@link com.example.playerhighlighter.client.compat.EntityCullingCompat} 通过其官方动态白名单 API 完成。
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void playerhighlighter$overrideOutlineColor(final CallbackInfoReturnable<Integer> callback) {
		if (!RenderScope.isWorldEntityExtraction()) {
			return;
		}

		final int color = HighlightManager.getInstance().getHighlightColor((Entity) (Object) this);

		if (color != HighlightManager.NO_COLOR) {
			callback.setReturnValue(color);
		}
	}
}
