package com.example.playerhighlighter.client.render;

import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import com.example.playerhighlighter.client.core.HighlightManager;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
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
	/** 第一人称下起点沿镜头上方向的反向微偏距离（格），用于避开准星。 */
	private static final double FIRST_PERSON_DOWN_OFFSET = 0.03;

	private static final RenderPipeline TRACER_PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
			.withLocation("pipeline/player_highlighter_tracer")
			// 深度测试恒通过 + 不写深度 => 线条永远画在最上层，实现隔墙可见。
			.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
			.build());

	private static final RenderType TRACER_RENDER_TYPE = RenderType.create(
		"player_highlighter_tracer",
		RenderSetup.builder(TRACER_PIPELINE)
			.setLayeringTransform(LayeringTransform.NO_LAYERING)
			.setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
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
		final float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final CameraRenderState cameraState = context.levelState().cameraRenderState;
		final Vec3 cameraPos = cameraState.pos;
		final Vec3 from = resolveStart(minecraft, cameraState, self, partialTick);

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
	 *     与端点同口径，线条自然从身体中间伸出。</li>
	 *     <li><b>第一人称</b>：{@code cameraPos + forward * 1.0 - up * 0.03}。
	 *     第一人称下相机就在眼睛位置，若仍用碰撞箱中心会落在身体中部，必须低头才看得到；
	 *     前移 1.0 格让线条从准星正下方极近处起步，再沿镜头上方向下微偏 0.03 格，
	 *     既不压住准星，平视时也能清楚看出线条朝哪一侧拐。</li>
	 * </ul>
	 *
	 * <p>前向/上向由 {@code CameraRenderState#orientation}（相机世界旋转四元数）旋转基向量得到，
	 * 与原版 {@code Camera} 内部 {@code FORWARDS.rotate(rotation, forwards)} /
	 * {@code UP.rotate(rotation, up)} 的做法一致（26.2 的 Camera 已不提供 getLookVector/getUpVector）。
	 */
	private static Vec3 resolveStart(final Minecraft minecraft, final CameraRenderState cameraState,
			final LocalPlayer self, final float partialTick) {
		if (!minecraft.options.getCameraType().isFirstPerson()) {
			return boundingBoxCenter(self, partialTick);
		}

		final Quaternionf orientation = cameraState.orientation;
		final Vector3f forward = new Vector3f(0.0F, 0.0F, -1.0F).rotate(orientation);
		final Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F).rotate(orientation);

		return cameraState.pos
			.add(forward.x * FIRST_PERSON_FORWARD_OFFSET,
				forward.y * FIRST_PERSON_FORWARD_OFFSET,
				forward.z * FIRST_PERSON_FORWARD_OFFSET)
			.subtract(up.x * FIRST_PERSON_DOWN_OFFSET,
				up.y * FIRST_PERSON_DOWN_OFFSET,
				up.z * FIRST_PERSON_DOWN_OFFSET);
	}
}
