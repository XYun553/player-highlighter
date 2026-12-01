package com.example.playerhighlighter.client.core;

import com.example.playerhighlighter.PlayerHighlighter;
import com.example.playerhighlighter.client.config.ConfigManager;
import com.example.playerhighlighter.client.config.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 高亮业务核心：已加载区块扫描 + O(1) 查询缓存。
 *
 * <p>渲染热路径（Mixin 每次实体渲染都会调用）只做一次 {@link ConcurrentHashMap} 查表，
 * 绝不在渲染回调里遍历世界；真正的扫描放在客户端 tick 里，按固定周期执行。
 */
public final class HighlightManager {
	/** 未命中高亮时 {@link #getHighlightColor(Entity)} 的返回值。 */
	public static final int NO_COLOR = -1;

	/** 扫描周期（tick）。SPEC 第 3 节允许每 tick 或每 2 tick。 */
	private static final int SCAN_INTERVAL_TICKS = 2;

	private static final HighlightManager INSTANCE = new HighlightManager();

	private final Map<UUID, HighlightEntry> highlights = new ConcurrentHashMap<>();
	private final ColorPalette palette = new ColorPalette();

	private int ticksUntilScan;

	/** 上一次扫描时的世界实例（弱引用，避免把已卸载的世界留在堆里）。 */
	private @Nullable WeakReference<ClientLevel> lastLevel;

	private HighlightManager() {
	}

	public static HighlightManager getInstance() {
		return INSTANCE;
	}

	/** 注册到 {@code ClientTickEvents.END_CLIENT_TICK}。 */
	public void tick(final Minecraft client) {
		if (client == null) {
			return;
		}

		// 先做世界身份校验：切世界、退出存档、维度切换都会让 ClientLevel 换实例。
		this.watchLevel(client);

		if (this.ticksUntilScan > 0) {
			this.ticksUntilScan--;
			return;
		}

		this.ticksUntilScan = SCAN_INTERVAL_TICKS - 1;
		this.rescan(client);
	}

	/**
	 * 退出存档 / 断线重连时的兜底清理入口。
	 *
	 * <p>同时清空高亮缓存与会话配色缓存，保证新世界不会继承旧世界的 UUID→颜色映射。
	 * 由 {@code ClientPlayConnectionEvents.DISCONNECT} 与 {@link #watchLevel(Minecraft)} 双重触发，幂等。
	 */
	public void resetSession() {
		this.highlights.clear();
		this.palette.reset();
		this.ticksUntilScan = 0;
		this.lastLevel = null;
	}

	/**
	 * 世界实例变化即整体重置：进入新世界、切换维度、断线回到主菜单都会命中。
	 */
	private void watchLevel(final Minecraft client) {
		final ClientLevel current = client.level;
		final ClientLevel previous = this.lastLevel == null ? null : this.lastLevel.get();

		if (current == previous) {
			return;
		}

		final boolean hadSession = previous != null || !this.highlights.isEmpty();

		this.resetSession();

		if (current != null) {
			this.lastLevel = new WeakReference<>(current);
		}

		if (hadSession) {
			PlayerHighlighter.LOGGER.debug("Highlight session reset (level -> {})", current == null ? "none" : current.dimension());
		}
	}

	/** 让下一次 tick 立刻重扫，用于配置变更、重新随机配色等场景。 */
	public void requestRescan() {
		this.ticksUntilScan = 0;
	}

	/**
	 * 重扫当前已加载区块内的玩家并刷新缓存。
	 * 总开关关闭、不在世界内或本地玩家缺失时直接清空缓存。
	 */
	public void rescan(final Minecraft client) {
		final ModConfig config = ConfigManager.get();
		final ClientLevel level = client.level;
		final LocalPlayer self = client.player;

		if (!config.enabled || level == null || self == null) {
			this.highlights.clear();
			return;
		}

		final HighlightMode mode = config.mode();
		final Set<UUID> matched = new HashSet<>();
		final int singleColor = config.singleColorRgb();

		for (AbstractClientPlayer player : level.players()) {
			if (player == null || player.isRemoved()) {
				continue;
			}

			final UUID uuid = player.getUUID();
			if (uuid.equals(self.getUUID())) {
				continue;
			}

			if (!isTarget(player, config, mode)) {
				continue;
			}

			if (!isInLoadedRange(level, self, player, config)) {
				continue;
			}

			final int color = mode == HighlightMode.SINGLE ? singleColor : this.palette.colorFor(uuid);
			final double distance = Math.sqrt(player.distanceToSqr(self));

			matched.add(uuid);
			this.highlights.put(uuid, new HighlightEntry(uuid, player.getScoreboardName(), color, distance));
		}

		// 只清理本周期未命中的条目；调色板缓存保留，玩家短暂离开再回来颜色不变。
		this.highlights.keySet().removeIf(uuid -> !matched.contains(uuid));
	}

	/** 清空当前高亮缓存（保留调色板，保证颜色稳定）。 */
	public void clear() {
		this.highlights.clear();
		this.ticksUntilScan = 0;
	}

	/** 「重新随机颜色」：重置调色板并立即重扫。 */
	public void rerollPalette() {
		this.palette.reset();
		this.requestRescan();
	}

	public ColorPalette getPalette() {
		return this.palette;
	}

	/**
	 * 渲染热路径：该实体是否应被强制发光。
	 *
	 * <p>总开关在这里直接判定（而不是只依赖 2 tick 一次的扫描清理），
	 * 保证关掉开关后当帧就停止覆写，不会残留最多 100ms 的旧高亮。
	 */
	public boolean isHighlighted(final Entity entity) {
		if (entity == null || this.highlights.isEmpty() || !ConfigManager.get().enabled) {
			return false;
		}

		return this.highlights.containsKey(entity.getUUID());
	}

	/**
	 * 渲染热路径：该实体自定义的 24 位轮廓色，未命中（或总开关关闭）返回 {@link #NO_COLOR}，
	 * 此时 {@code EntityMixin} 不调用 {@code setReturnValue}，原版 {@code getTeamColor()} 逻辑原样放行。
	 */
	public int getHighlightColor(final Entity entity) {
		if (entity == null || this.highlights.isEmpty() || !ConfigManager.get().enabled) {
			return NO_COLOR;
		}

		final HighlightEntry entry = this.highlights.get(entity.getUUID());
		return entry == null ? NO_COLOR : entry.color();
	}

	public int getHighlightCount() {
		return this.highlights.size();
	}

	/**
	 * HUD 使用的只读快照：按玩家名排序（同名前按距离）以保证列表逐帧稳定、不会跳动。
	 */
	/**
	 * HUD 图例的渲染快照，按当前配置的排序方式重排。
	 *
	 * <p>每帧读取 {@link ConfigManager#get()}，因此设置界面切换排序后当帧就能看到顺序变化，无需重扫。
	 * 缓存本身是 {@link ConcurrentHashMap}，迭代顺序不稳定，必须依赖比较器给出的全序（含 UUID 兜底）才能避免抖动。
	 */
	public List<HighlightEntry> snapshot() {
		final List<HighlightEntry> entries = new ArrayList<>(this.highlights.values());
		entries.sort(ConfigManager.get().panelSortOrder().comparator());
		return entries;
	}

	private static boolean isTarget(final AbstractClientPlayer player, final ModConfig config, final HighlightMode mode) {
		final String name = player.getScoreboardName();

		return switch (mode) {
			case SINGLE -> {
				final String target = config.singleTargetName;
				yield !target.isEmpty() && name.equalsIgnoreCase(target);
			}
			case MULTI_SELECTED -> config.isSelected(name);
			case ALL_LOADED -> true;
		};
	}

	/**
	 * 区块范围校验：必须先处于客户端已加载区块内；开启自定义半径后再叠加切比雪夫距离上限。
	 */
	private static boolean isInLoadedRange(final ClientLevel level, final LocalPlayer self, final AbstractClientPlayer player,
			final ModConfig config) {
		final ChunkPos targetChunk = player.chunkPosition();

		if (!level.getChunkSource().hasChunk(targetChunk.x(), targetChunk.z())) {
			return false;
		}

		if (!config.useCustomChunkRadius) {
			return true;
		}

		final int radius = Math.max(ModConfig.MIN_CHUNK_RADIUS, Math.min(config.customChunkRadius, ModConfig.MAX_CHUNK_RADIUS));
		final ChunkPos selfChunk = self.chunkPosition();
		final int dx = Math.abs(targetChunk.x() - selfChunk.x());
		final int dz = Math.abs(targetChunk.z() - selfChunk.z());

		return Math.max(dx, dz) <= radius;
	}
}
