package com.example.playerhighlighter.client.compat;

import com.example.playerhighlighter.client.gui.HighlightSettingsScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu 可选集成。
 *
 * <p><b>隔离约束</b>：整个工程里只有本类可以 import {@code com.terraformersmc.modmenu.*}，
 * 其他任何类都不得引用本类或 Mod Menu 的类型。入口点由 {@code fabric.mod.json} 以字符串声明，
 * 未安装 Mod Menu 时 Fabric 根本不会实例化本类 —— 于是 JVM 永远不会加载它，
 * 也就不会因为缺少 Mod Menu 而抛 {@code NoClassDefFoundError}。
 *
 * <p>已核对的 20.0.4 API：
 * <ul>
 *     <li>{@code ModMenuApi#getModConfigScreenFactory()} 返回 {@code ConfigScreenFactory<?>}；</li>
 *     <li>{@code ConfigScreenFactory<S extends Screen>#create(Screen parent)} —— 方法名是 {@code create}，
 *     类名也不是旧文档里的 {@code ModConfigScreenFactory}（后者在 20.x 已不存在）。</li>
 * </ul>
 */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		// 通配符型 ConfigScreenFactory<?> 的 ground target type 是 ConfigScreenFactory<Screen>，
		// 因此 lambda 形参即 Screen，返回 HighlightSettingsScreen 也满足 create 的返回类型。
		return parent -> new HighlightSettingsScreen(parent);
	}
}
