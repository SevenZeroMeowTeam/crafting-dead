/*
 * Crafting Dead
 * Copyright (C) 2022  NexusNode LTD
 *
 * This Non-Commercial Software License Agreement (the "Agreement") is made between
 * you (the "Licensee") and NEXUSNODE (BRAD HUNTER). (the "Licensor").
 * By installing or otherwise using Crafting Dead (the "Software"), you agree to be
 * bound by the terms and conditions of this Agreement as may be revised from time
 * to time at Licensor's sole discretion.
 *
 * If you do not agree to the terms and conditions of this Agreement do not download,
 * copy, reproduce or otherwise use any of the source code available online at any time.
 *
 * https://github.com/nexusnode/crafting-dead/blob/1.18.x/LICENSE.txt
 *
 * https://craftingdead.net/terms.php
 */

package com.craftingdead.core.quality;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 神话镐子特权：挖穿原版"不可破坏"方块（基岩 / 屏障 / 命令方块 / 结构方块等）并拿到掉落物。
 *
 * <p>神话品质的定位本就是"无视游戏规则"，但这些方块的硬度是 -1，客户端与服务端都不会产生挖掘
 * 进度，所以单靠附魔和材质永远挖不动。这里在 {@code getDestroyProgress} 与
 * {@code ServerPlayerGameMode#destroyBlock} 两个注入点上接管，规则集中在本类里：
 * <ul>
 *   <li>挖掘进度：按固定 {@link #PROGRESS_PER_TICK} 递增，两端公式一致，不会出现客户端算好了
 *       服务端却不认的脱同步；</li>
 *   <li>掉落物：先走方块自己的掉落表，掉落表为空时给方块的物品形态——基岩、屏障、命令方块在
 *       原版根本没有掉落表，所以必须显式给物品才拿得到；</li>
 *   <li>只接管硬度为 -1 的方块，正常方块继续交给原版（保留效率、时运等既有手感）。</li>
 * </ul>
 * 破坏前仍会触发 {@code BlockEvent.BreakEvent}，领地 / 保护类 Mod 的拦截依旧生效。
 */
public final class MythicBlockBreak {

  /** 神话镐子挖穿一个不可破坏方块所需的 tick 数（0.5 秒）。 */
  public static final int MINING_TICKS = 10;

  /**
   * 每 tick 的挖掘进度。服务端与客户端都读同一个常量，因此挖掘动画、破坏时机两边一致。
   */
  public static final float PROGRESS_PER_TICK = 1.0F / (float) MINING_TICKS;

  private MythicBlockBreak() {}

  /**
   * 玩家主手是否为神话品质镐子。
   */
  public static boolean isMythicPickaxe(@Nullable Player player) {
    if (player == null) {
      return false;
    }
    ItemStack tool = player.getMainHandItem();
    return QualityHelper.isMythic(tool) && QualityHelper.isPickaxe(tool);
  }

  /**
   * 当前条件下神话镐子能否挖这个方块。客户端与服务端通用，只依赖双方都同步的数据
   * （方块状态、游戏模式、主手物品 NBT）。
   */
  public static boolean canMine(BlockState state, BlockGetter level, BlockPos pos,
      @Nullable Player player) {
    if (player == null || player.isCreative() || player.isSpectator()) {
      return false;
    }
    if (state.isAir() || !isUnbreakable(state, level, pos)) {
      return false;
    }
    // 没有物品形态的方块（末地门、光源等）拆了也拿不到东西，放行给原版继续保护
    if (state.getBlock().asItem() == Items.AIR) {
      return false;
    }
    return isMythicPickaxe(player);
  }

  /**
   * 原版是否判定该方块不可破坏（硬度 -1）。
   */
  public static boolean isUnbreakable(BlockState state, BlockGetter level, BlockPos pos) {
    return state.getDestroySpeed(level, pos) < 0.0F;
  }

  /**
   * 原版掉落链拿不到、需要额外补发的物品。
   *
   * <p>破坏时先让方块走自己的掉落表（{@code Block#playerDestroy} 会处理），有掉落就什么都不补，
   * 避免重复掉落；基岩 / 屏障 / 命令方块这类在原版根本没有掉落表的方块，才补一份物品形态——
   * 不补的话方块虽然被挖掉，玩家什么也拿不到。
   */
  public static List<ItemStack> extraDrops(BlockState state, ServerLevel level, BlockPos pos,
      Player player, @Nullable BlockEntity blockEntity) {
    if (!Block.getDrops(state, level, pos, blockEntity, player, player.getMainHandItem())
        .isEmpty()) {
      return List.of();
    }

    ItemStack clone = state.getBlock().getCloneItemStack(level, pos, state);
    return clone.isEmpty() ? List.of() : List.of(clone);
  }
}
