package com.example.playerhighlighter.client.compat;

import com.example.playerhighlighter.PlayerHighlighter;
import com.example.playerhighlighter.client.core.HighlightManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Function;

/**
 * EntityCulling 软兼容：把「当前高亮的玩家」注册进它的<b>动态实体白名单</b>。
 *
 * <h2>为什么必须这样做（字节码实查结论）</h2>
 * 反汇编 {@code entityculling-fabric-1.12.2-mc26.2.jar} 后，剔除判定链是这样的：
 *
 * <pre>
 * CullTask#cullEntities  （后台线程，对每个实体）
 *   ① EntityCullingModBase.instance.isEntityDynamicWhitelisted(cullable)
 *        → true  ⇒ cullable.setCulled(false); continue;      // 官方动态白名单
 *   ② cullable.isForcedVisible()
 *        → true  ⇒ continue;                                 // setTimeout() 的 1 秒宽限
 *   ③ cullable.isShouldEntityAppearGlowing()
 *        → true  ⇒ cullable.setCulled(false); continue;      // 缓存快照，见下
 *   ④ 真正的遮挡射线判定
 * </pre>
 *
 * 关键点：条件 ③ 读的是 {@code CullableMixin} 里的一个 <b>boolean 缓存字段</b>，
 * 而写入它的是 {@code EntityCullingModBase#prefetchEntityData(Entity)}：
 *
 * <pre>
 * Minecraft.getInstance().shouldEntityAppearGlowing(entity)
 *     → cullable.setShouldEntityAppearGlowing(...)
 * </pre>
 *
 * 该方法由 {@code EntityCullingModBase#clientTick()} 里的 {@code extractEntityData(Minecraft)} 调用，
 * 即发生在<b>客户端 tick（渲染线程，但在关卡提取作用域之外）</b>。
 * 所以上一轮「非渲染线程放行 isCurrentlyGlowing」的思路完全没命中：
 * 后台剔除线程根本不调用 {@code isCurrentlyGlowing}，它只读那个 tick 期间写好的缓存字段。
 *
 * <h2>被剔除之后发生了什么</h2>
 * {@code WorldRendererMixin#extractEntityRedir}（对 {@code EntityRenderDispatcher#extractEntity} 的
 * {@code @Redirect}）发现 {@code isCulled()} 为真时，会返回一个伪造的渲染状态：
 * {@code entityType = EntityTypes.INTERACTION}、{@code isInvisible = true}，并且
 * <b>保留名牌</b>（{@code processNametag}）。这正是「穿墙名牌可见、发光轮廓消失」的成因——
 * 那个伪造状态从头到尾没有走过 {@code EntityRenderer#extractRenderState}，
 * 自然不会计算 {@code outlineColor}。
 *
 * <h2>为什么用动态白名单而不是改 Mixin</h2>
 * 条目 ① 是 EntityCulling 提供的公开 API，命中后直接 {@code setCulled(false)}，
 * 比干预 {@code shouldEntityAppearGlowing} 更精确：只豁免我们真正高亮的玩家，
 * 其他实体照常剔除，也不需要在别的模组的 tick 时机上做任何放宽（因此 Xaero 离屏烘培完全不受影响）。
 *
 * <p><b>零硬依赖</b>：本类只通过反射访问 EntityCulling 的类，编译期不需要它的 jar；
 * 只有在 {@link FabricLoader#isModLoaded(String)} 返回真时才会触碰
 * {@code dev.tr7zw.entityculling.*}，未安装时连类名都不会被解析。
 */
public final class EntityCullingCompat {
	private static final String MOD_ID = "entityculling";
	private static final String BASE_CLASS_NAME = "dev.tr7zw.entityculling.EntityCullingModBase";

	/**
	 * EntityCulling 初始化晚于本模组时的重试上限（tick）。
	 * 正常情况下 mod 初始化阶段就能装上，这个上限只是防止 API 永远拿不到时每个 tick 白跑反射。
	 */
	private static final int MAX_INSTALL_ATTEMPTS = 200;

	/**
	 * 传给 EntityCulling 的谓词。
	 *
	 * <p>它在 {@code CullTask} 的<b>后台线程</b>里被调用，因此这里读取的
	 * {@link HighlightManager#isHighlighted(Entity)} 必须是线程安全的——
	 * 高亮表是 {@link java.util.concurrent.ConcurrentHashMap}，只做 {@code containsKey} 读操作；
	 * 配置引用是 {@code volatile} 字段。不存在 {@code ConcurrentModificationException} 风险。
	 */
	private static final Function<Object, Boolean> HIGHLIGHT_PREDICATE =
		value -> value instanceof Entity entity && HighlightManager.getInstance().isHighlighted(entity);

	private static @Nullable Field instanceField;
	private static @Nullable Method addWhitelistMethod;
	private static boolean apiResolved;
	private static boolean installed;
	private static boolean failed;
	private static int attempts;

	private EntityCullingCompat() {
	}

	/** 由 {@code PlayerHighlighterClient#onInitializeClient} 调用一次。 */
	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			return;
		}

		// 大多数情况下 EntityCulling 的 onInitializeClient 已经跑过，这里一次就能装上。
		if (tryInstall()) {
			return;
		}

		// 否则挂一次 tick 轮询：它的 instance 是在自己的 onInitialize 里赋值的，
		// 谁先初始化取决于 Fabric 的 mod 加载顺序，不能假定。
		ClientTickEvents.END_CLIENT_TICK.register(EntityCullingCompat::retryInstall);
	}

	private static void retryInstall(final Minecraft minecraft) {
		if (installed || failed) {
			return;
		}

		tryInstall();
	}

	/**
	 * @return {@code true} 表示已经得出结论（装上了，或确认装不上），不需要再重试
	 */
	private static boolean tryInstall() {
		if (installed || failed) {
			return true;
		}

		try {
			if (!apiResolved) {
				final Class<?> baseClass = Class.forName(BASE_CLASS_NAME);
				instanceField = baseClass.getField("instance");
				addWhitelistMethod = baseClass.getMethod("addDynamicEntityWhitelist", Function.class);
				apiResolved = true;
			}

			final Object instance = instanceField == null ? null : instanceField.get(null);

			if (instance == null) {
				// EntityCulling 还没初始化完，等下一 tick。
				if (++attempts > MAX_INSTALL_ATTEMPTS) {
					failed = true;
					PlayerHighlighter.LOGGER.warn(
						"EntityCulling is installed but never exposed its instance; wall-piercing outlines may be culled");
					return true;
				}

				return false;
			}

			addWhitelistMethod.invoke(instance, HIGHLIGHT_PREDICATE);
			installed = true;
			PlayerHighlighter.LOGGER.info(
				"EntityCulling detected: highlighted players registered in its dynamic entity whitelist");
			return true;
		} catch (final ReflectiveOperationException | LinkageError | SecurityException exception) {
			failed = true;
			PlayerHighlighter.LOGGER.warn(
				"EntityCulling is installed but its dynamic whitelist API is unavailable; wall-piercing outlines may be culled",
				exception);
			return true;
		}
	}
}
