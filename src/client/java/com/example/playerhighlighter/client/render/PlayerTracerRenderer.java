package com.example.playerhighlighter.client.render;

import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import com.example.playerhighlighter.client.core.HighlightManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 碰撞中心引导连线（Tracer）：从本地玩家碰撞箱中心连到每个高亮玩家的碰撞箱中心。
 *
 * <h2>26.2 渲染链路（全部对照本地反编译源码核对）</h2>
 * <ol>
 *     <li><b>钩子</b>：{@code LevelRenderEvents.COLLECT_SUBMITS}，回调
 *     {@code void collectSubmits(LevelRenderContext)}。该事件由 Fabric 的
 *     {@code LevelRendererMixin#afterCollectSubmits} 在关卡自身的提交收集完成后触发，
 *     此时 {@code SubmitNodeCollector} 仍然可写。</li>
 *     <li><b>提交</b>：{@code SubmitNodeCollector#submitCustomGeometry(PoseStack, RenderType,
 *     SubmitNodeCollector.CustomGeometryRenderer)}，回调为
 *     {@code void render(PoseStack.Pose pose, VertexConsumer buffer)}。
 *     {@code SubmitNodeCollection} 内部会 {@code poseStack.last().copy()} 立刻快照姿态，
 *     回调实际执行在之后的执行期，所以 push/translate/submit/pop 的写法是安全的。</li>
 *     <li><b>坐标空间</b>：关卡渲染期的 poseStack <b>不含相机平移</b>——原版
 *     {@code LevelRenderer#submitBlockOutline} 是显式 {@code translate(pos - cameraPos)} 后
 *     再用方块局部坐标提交的。因此这里同样先算 {@code 世界坐标 - 相机坐标} 的 double 差值，
 *     一次性转 float 后 translate，避免大坐标下的精度抖动。</li>
 *     <li><b>管线</b>：复用 {@code RenderPipelines.LINES_SNIPPET}（顶点格式
 *     {@code POSITION_COLOR_NORMAL_LINE_WIDTH}、拓扑 {@code LINES}、片段着色器
 *     {@code core/rendertype_lines}、{@code BlendFunction.TRANSLUCENT}），仅把深度状态换成
 *     {@code CompareOp.ALWAYS_PASS} + {@code writeDepth = false}，实现隔墙可见。</li>
 * </ol>
 *
 * <p>全程不触碰 GL / RenderSystem 状态，符合 26.2 的 Blaze3D 管线约束。
 */
public final class PlayerTracerRenderer {
	/** 线条 Alpha：约 80% 不透明。 */
	private static final int LINE_ALPHA = 0xCC;

	/** 第一人称下起点沿镜头正前方的前移距离（格）。 */
	private static final double FIRST_PERSON_FORWARD_OFFSET = 1.0;

	private static final RenderPipeline TRACER_PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
			.withLocation("pipeline/player_highlighter_tracer")
			// 26.3 起必须显式声明颜色目标。LINES_SNIPPET 只带 shader / 顶点格式 / 深度状态，
			// 不含任何 color target；一旦漏掉这一句，管线颜色目标数为 0，绘制时
			// FrontendRenderPass#setPipeline 会因「附件数量不匹配」抛 IllegalStateException。
			// 原版 LINES 管线同样是在 snippet 之上补 ColorTargetState.DEFAULT。
			.withColorTargetState(ColorTargetState.DEFAULT)
			// 深度测试恒通过 + 不写深度 => 线条永远画在最上层，实现隔墙可见。
			.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
			.build());

	private static final RenderType TRACER_RENDER_TYPE = RenderType.create(
		"player_highlighter_tracer",
		RenderSetup.builder(TRACER_PIPELINE)
			.setLayeringTransform(LayeringTransform.NO_LAYERING)
			.createRenderSetup());

	private PlayerTracerRenderer() {
	}

	/**
	 * 在客户端初始化阶段调用一次。
	 *
	 * <p>作用是提前触发本类静态初始化，把自定义管线登记进
	 * {@code RenderPipelines.PIPELINES_BY_LOCATION}。{@code ShaderManager#apply} 在资源重载时
	 * 会 {@code clearPipelineCache()} 后按 {@code getStaticPipelines()} 预编译，
	 * 而客户端初始化早于首次资源重载，因此这样才能保证管线在缓存里而不是依赖惰性编译。
	 */
	public static void init() {
		if (TRACER_RENDER_TYPE == null) {
			throw new IllegalStateException("tracer render type failed to initialize");
		}
	}

	/** 注册到 {@code LevelRenderEvents.COLLECT_SUBMITS}。 */
	public static void render(final LevelRenderContext context) {
		final ModConfig config = ConfigManager.get();

		if (!config.enabled || !config.tracerEnabled) {
			return;
		}

		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer self = minecraft.player;
		final ClientLevel level = minecraft.level;

		if (self == null || level == null) {
			return;
		}

		final HighlightManager manager = HighlightManager.getInstance();

		if (manager.getHighlightCount() <= 0) {
			return;
		}

		// 用与实体渲染一致的 partialTick 做位置插值，避免线条以 20 TPS 抖动。
		// 注意：相机位置直接取自 cameraRenderState（已按相机实体 partialTick 插值过），
		// 与实体插值分属两条 vanilla 既有路径，不做混合。
		final float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final CameraRenderState cameraState = context.levelState().cameraRenderState;
		final Vec3 cameraPos = cameraState.pos;
		final Vec3 from = resolveStart(minecraft, context, cameraState, self, partialTick);

		for (AbstractClientPlayer player : level.players()) {
			if (player == null || player == self || player.isRemoved()) {
				continue;
			}

			final int color = manager.getHighlightColor(player);

			if (color == HighlightManager.NO_COLOR) {
				continue;
			}

			submitLine(context, cameraPos, from, boundingBoxCenter(player, partialTick), color);
		}
	}

	/**
	 * 提交一条线段。
	 *
	 * <p>先把起点平移到原点再画，使端点差值只在 double 域里算一次、只转一次 float，
	 * 与 {@code submitBlockOutline} 的 {@code pos - cameraPos} 做法精度等价。
	 */
	private static void submitLine(final LevelRenderContext context, final Vec3 cameraPos, final Vec3 from,
			final Vec3 to, final int rgb) {
		final double startX = from.x - cameraPos.x;
		final double startY = from.y - cameraPos.y;
		final double startZ = from.z - cameraPos.z;
		final double endX = to.x - cameraPos.x;
		final double endY = to.y - cameraPos.y;
		final double endZ = to.z - cameraPos.z;

		final float dx = (float) (endX - startX);
		final float dy = (float) (endY - startY);
		final float dz = (float) (endZ - startZ);
		final float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

		if (length < 1.0E-4F) {
			return;
		}

		final float nx = dx / length;
		final float ny = dy / length;
		final float nz = dz / length;
		final int argb = (LINE_ALPHA << 24) | (rgb & 0xFFFFFF);
		final float lineWidth = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
		final PoseStack poseStack = context.poseStack();
		final SubmitNodeCollector collector = context.submitNodeCollector();

		poseStack.pushPose();
		poseStack.translate(startX, startY, startZ);

		collector.submitCustomGeometry(poseStack, TRACER_RENDER_TYPE, (pose, buffer) -> {
			vertex(buffer, pose, 0.0F, 0.0F, 0.0F, argb, nx, ny, nz, lineWidth);
			vertex(buffer, pose, dx, dy, dz, argb, nx, ny, nz, lineWidth);
		});

		poseStack.popPose();
	}

	private static void vertex(final VertexConsumer buffer, final PoseStack.Pose pose, final float x, final float y,
			final float z, final int argb, final float nx, final float ny, final float nz, final float lineWidth) {
		// 与 FishingHookRenderer#stringVertex 同一写法：POSITION_COLOR_NORMAL_LINE_WIDTH
		buffer.addVertex(pose, x, y, z)
			.setColor(argb)
			.setNormal(pose, nx, ny, nz)
			.setLineWidth(lineWidth);
	}

	/** 当前帧插值后的碰撞箱中心。 */
	private static Vec3 boundingBoxCenter(final Entity entity, final float partialTick) {
		final Vec3 feet = entity.getPosition(partialTick);
		return feet.add(0.0, entity.getBbHeight() * 0.5, 0.0);
	}

	/**
	 * 解析连线起点。
	 *
	 * <ul>
	 *     <li><b>第三人称</b>（{@code CameraType#isFirstPerson()} 为 false）：本地玩家插值后的碰撞箱中心，
	 *     与端点同口径，线条自然从身体中间伸出；不做任何摇晃抵消。</li>
	 *     <li><b>第一人称</b>：锚定在<b>相机局部空间</b>的 {@code (0, 0, -1)}——
	 *     即屏幕准星十字的正中心，再抵消原版施加在投影上的视角摇晃，最终旋回世界空间。
	 *     见 {@link #firstPersonStart}。</li>
	 * </ul>
	 */
	private static Vec3 resolveStart(final Minecraft minecraft, final LevelRenderContext context,
			final CameraRenderState cameraState, final LocalPlayer self, final float partialTick) {
		if (!minecraft.options.getCameraType().isFirstPerson()) {
			return boundingBoxCenter(self, partialTick);
		}

		return firstPersonStart(context, cameraState);
	}

	/**
	 * 第一人称起点：把「相机局部空间的固定点」反算成世界坐标，使它在屏幕上稳稳钉住。
	 *
	 * <h2>为什么需要抵消</h2>
	 * 26.2 的 {@code GameRenderer#renderLevel} 是这样应用视角摇晃的：
	 * <pre>{@code
	 * PoseStack bobStack = new PoseStack();
	 * this.bobHurt(cameraState, bobStack);
	 * if (optionsState.bobView) this.bobView(cameraState, bobStack);
	 * projectionMatrix.mul(bobStack.last().pose());
	 * }</pre>
	 * 即 {@code P' = P * B}。顶点链为 {@code clip = P * B * V * p}，所以 <b>B 作用在视图空间</b>
	 * （相机旋转之后、投影之前），是整幅画面的摇晃。若起点只按相机朝向算，
	 * 它会跟着画面一起晃，走动时表现为起点在准星下方来回摆动。
	 *
	 * <h2>抵消推导</h2>
	 * 希望 {@code B * V * p = v0}（v0 为相机局部空间里的固定点），则
	 * {@code p = V⁻¹ * B⁻¹ * v0}。{@code V} 是纯旋转（相机平移已由父级扣除），
	 * 其逆即 {@code orientation} 本身，于是：
	 * <pre>{@code
	 * offset = orientation * (B⁻¹ * v0)
	 * }</pre>
	 * 这里对<b>整个 B 求逆</b>（含 {@code bobHurt} 受击摇晃与 {@code bobView} 步态摇晃），
	 * 顺序与 vanilla 完全一致（先 hurt 后 view），因此受击瞬间起点也不会跳。
	 *
	 * <p><b>终点不参与抵消</b>——它必须跟着世界一起晃，才能紧贴目标玩家的身体。
	 */
	private static Vec3 firstPersonStart(final LevelRenderContext context, final CameraRenderState cameraState) {
		// 相机局部空间（右手系，-Z 为前方）：即屏幕准星十字的正中心。
		final Vector3f local = new Vector3f(0.0F, 0.0F, -(float) FIRST_PERSON_FORWARD_OFFSET);

		// B⁻¹ 作用于局部点，抵消即将被施加的摇晃。
		bobMatrix(context.gameRenderer().gameRenderState(), cameraState).invert().transformPosition(local);

		// 视图空间 → 世界空间方向。
		local.rotate(cameraState.orientation);

		return cameraState.pos.add(local.x, local.y, local.z);
	}

	/**
	 * 按 {@code GameRenderer} 的同一公式与同一顺序构造当前帧的摇晃矩阵。
	 *
	 * <p>输入全部取自 {@link CameraRenderState#entityRenderState}——这些值在提取阶段
	 * 已按相机实体 partialTick 插值完毕，因此本方法不需要（也不应该）再传 partialTick，
	 * 从而彻底排除「相机与实体插值来源不一致」的可能。
	 */
	private static Matrix4f bobMatrix(final GameRenderState gameState, final CameraRenderState cameraState) {
		final PoseStack stack = new PoseStack();
		applyBobHurt(gameState, cameraState, stack);

		if (gameState.optionsRenderState.bobView) {
			applyBobView(cameraState, stack);
		}

		return stack.last().pose();
	}

	/** 与 {@code GameRenderer#bobHurt(CameraRenderState, PoseStack)} 逐行对应。 */
	private static void applyBobHurt(final GameRenderState gameState, final CameraRenderState cameraState,
			final PoseStack stack) {
		final CameraEntityRenderState entity = cameraState.entityRenderState;

		if (!entity.isLiving) {
			return;
		}

		float hurt = entity.hurtTime;

		if (entity.isDeadOrDying) {
			final float duration = Math.min(entity.deathTime, 20.0F);
			stack.rotateDegrees(Axis.ZP, 40.0F - 8000.0F / (duration + 200.0F));
		}

		if (hurt < 0.0F) {
			return;
		}

		// vanilla 未防此处除零；hurtDuration 恒与 hurtTime 同步写入，正常不会为 0。
		// 但对本模组而言，除零会得到 NaN 矩阵并把整条连线算成 NaN，因此显式兜底。
		if (entity.hurtDuration <= 0) {
			return;
		}

		hurt /= entity.hurtDuration;
		hurt = Mth.sin(hurt * hurt * hurt * hurt * (float) Math.PI);
		final float rr = entity.hurtDir;
		stack.rotateDegrees(Axis.YP, -rr);
		final float tiltAmount = (float) (-hurt * 14.0 * gameState.optionsRenderState.damageTiltStrength);
		stack.rotateDegrees(Axis.ZP, tiltAmount);
		stack.rotateDegrees(Axis.YP, rr);
	}

	/** 与 {@code GameRenderer#bobView(CameraRenderState, PoseStack)} 逐行对应。 */
	private static void applyBobView(final CameraRenderState cameraState, final PoseStack stack) {
		final CameraEntityRenderState entity = cameraState.entityRenderState;

		if (!entity.isPlayer) {
			return;
		}

		final float walk = entity.backwardsInterpolatedWalkDistance;
		final float bob = entity.bob;
		stack.translate(
			Mth.sin(walk * (float) Math.PI) * bob * 0.5F,
			-Math.abs(Mth.cos(walk * (float) Math.PI) * bob),
			0.0F);
		stack.rotateDegrees(Axis.ZP, Mth.sin(walk * (float) Math.PI) * bob * 3.0F);
		stack.rotateDegrees(Axis.XP, Math.abs(Mth.cos(walk * (float) Math.PI - 0.2F) * bob) * 5.0F);
	}
}
