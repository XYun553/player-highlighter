package com.example.playerhighlighter.client.render;

/**
 * 「主世界实体提取」作用域标记。
 *
 * <p>26.2 的发光描边只在 {@code EntityRenderer#extractRenderState} 里确定：
 * <pre>
 * boolean appearsGlowing = minecraft.shouldEntityAppearGlowing(entity);
 * state.outlineColor = appearsGlowing ? ARGB.opaque(entity.getTeamColor()) : 0;
 * </pre>
 * 而该方法被 {@code EntityRenderDispatcher#extractEntity} 调用，后者并不只服务于主世界：
 * 第三方模组（如 Xaero's Minimap / World Map）离屏烘培玩家头像、GUI 实体预览、刷怪笼展示实体等
 * 都会走同一条出口。若在那条出口上无条件覆写，就会把这些离屏产物一起染色。
 *
 * <p>所以覆写必须收窄到「主世界批量提取可见实体」这一段：
 * 由 {@code LevelExtractorMixin} 在 {@code LevelExtractor#extractVisibleEntities} 前后开关本标记，
 * 其余任何时刻一律放行原版逻辑。
 *
 * <p><b>不区分线程</b>：曾经尝试过「非渲染线程也放行」，试图让 EntityCulling 的后台剔除任务豁免高亮玩家。
 * 反汇编 EntityCulling 1.12.2 后确认该推断不成立（它的后台线程只读一个在客户端 tick 期间写好的
 * boolean 缓存，从不调用发光方法），那条分支已删除。EntityCulling 的豁免改由
 * {@code EntityCullingCompat} 通过其官方 {@code addDynamicEntityWhitelist} API 完成，
 * 与渲染作用域完全解耦。
 *
 * <p><b>线程</b>：关卡提取固定在渲染线程执行，故作用域用普通计数而非 {@link ThreadLocal}。
 * 用计数而不是布尔，是为了容忍同名方法的非常规重入：内层先退出也不会提前关掉外层的作用域。
 */
public final class RenderScope {
	/** 当前嵌套深度，0 表示不在主世界实体提取阶段。 */
	private static int depth;

	private RenderScope() {
	}

	/** 进入主世界实体提取阶段。 */
	public static void enterWorldEntityExtraction() {
		depth++;
	}

	/** 退出主世界实体提取阶段，多余的退出调用会被忽略。 */
	public static void exitWorldEntityExtraction() {
		if (depth > 0) {
			depth--;
		}
	}

	/**
	 * 无条件清零。
	 *
	 * <p>兜底用：若某次提取中途抛出异常导致 {@code RETURN} 注入点没跑到，
	 * 下一帧关卡提取入口会先把深度重置再重新进入，避免标记永久卡在「已进入」状态而污染所有离屏渲染。
	 */
	public static void reset() {
		depth = 0;
	}

	/** 是否正处于主世界实体提取阶段。渲染热路径每帧会被调用数十次，只做一次静态读。 */
	public static boolean isWorldEntityExtraction() {
		return depth > 0;
	}
}
