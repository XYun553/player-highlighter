package com.example.playerhighlighter.client.config;

import com.example.playerhighlighter.PlayerHighlighter;
import com.example.playerhighlighter.client.core.HighlightManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * {@code config/player-highlighter.json} 的读写入口。
 *
 * <p>容错策略：文件缺失时写入一份默认配置；文件损坏（JSON 语法错误、根节点不是对象、
 * 字段类型不匹配）时把原文件重命名为 {@code .corrupt} 备份，然后回退默认值继续运行，
 * 绝不让配置问题演变成启动崩溃。
 */
public final class ConfigManager {
	private static final String FILE_NAME = "player-highlighter.json";
	private static final String CORRUPT_SUFFIX = ".corrupt";

	private static final Gson GSON = new GsonBuilder()
		.setPrettyPrinting()
		.disableHtmlEscaping()
		.create();

	private static volatile ModConfig config = new ModConfig();

	private ConfigManager() {
	}

	/** 当前生效的配置对象。调用方只读，修改请走 {@link #save(ModConfig)}。 */
	public static ModConfig get() {
		return config;
	}

	/** Mod 初始化时调用一次：读盘 + 修正脏数据。 */
	public static void load() {
		final Path path = configPath();
		ModConfig loaded = null;

		if (Files.isRegularFile(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				final JsonElement root = JsonParser.parseReader(reader);

				if (root != null && root.isJsonObject()) {
					loaded = GSON.fromJson(root, ModConfig.class);
				} else {
					PlayerHighlighter.LOGGER.warn("Config root is not a JSON object, falling back to defaults: {}", path);
				}
			} catch (IOException | JsonParseException exception) {
				PlayerHighlighter.LOGGER.warn("Failed to read config {}, falling back to defaults", path, exception);
			}
		}

		if (loaded == null) {
			backupCorruptFile(path);
			loaded = new ModConfig();
		}

		loaded.sanitize();
		config = loaded;

		if (!Files.isRegularFile(path)) {
			save(loaded);
		}
	}

	/** 写入磁盘。写入前会先 sanitize，保证落盘内容永远合法。 */
	public static void save(final ModConfig newConfig) {
		final ModConfig target = (newConfig == null ? config : newConfig);
		target.sanitize();
		config = target;

		final Path path = configPath();

		try {
			final Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}

			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(target, writer);
				writer.write(System.lineSeparator());
			}
		} catch (IOException exception) {
			PlayerHighlighter.LOGGER.error("Failed to write config {}", path, exception);
		}

		// 配置变化后立刻重扫一次，避免旧缓存继续渲染最多一个扫描周期的过期数据。
		HighlightManager.getInstance().requestRescan();
	}

	public static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}

	private static void backupCorruptFile(final Path path) {
		if (!Files.isRegularFile(path)) {
			return;
		}

		final Path backup = path.resolveSibling(FILE_NAME + CORRUPT_SUFFIX);

		try {
			Files.move(path, backup, StandardCopyOption.REPLACE_EXISTING);
			PlayerHighlighter.LOGGER.warn("Moved unreadable config to {}", backup);
		} catch (IOException exception) {
			PlayerHighlighter.LOGGER.warn("Failed to back up unreadable config {}", path, exception);
		}
	}
}
