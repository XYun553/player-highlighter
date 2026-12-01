package com.example.playerhighlighter.client.core;

import java.util.UUID;

/**
 * 单个高亮目标的渲染快照，供 HUD 图例直接读取。
 *
 * @param uuid     玩家 UUID，作为缓存主键
 * @param name     玩家显示名（计分板名，不含队伍前后缀），用于排序与展示
 * @param color    24 位 {@code 0xRRGGBB} 轮廓色
 * @param distance 与本地玩家的直线距离（方块），用于面板展示
 */
public record HighlightEntry(UUID uuid, String name, int color, double distance) {
}
