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

package com.craftingdead.core.mixin;

import java.util.List;
import javax.annotation.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.craftingdead.core.quality.MythicBlockBreak;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.ForgeEventFactory;

/**
 * 服务端结算神话镐子挖穿不可破坏方块。
 *
 * <p>{@code BlockBehaviour#getDestroyProgress} 已经给了进度（见 {@link BlockBehaviourMixin}），
 * 客户端会正常发包，服务端也会走到 {@code destroyBlock}，但原版在那里还有三道关卡：
 * <ul>
 *   <li>命令方块 / 结构方块要求 OP（{@code GameMasterBlock && !canUseGameMasterBlocks()}）；</li>
 *   <li>{@code canHarvestBlock} 对这些方块恒为 false，走不到掉落分支；</li>
 *   <li>它们本身没有掉落表，即使强行掉落也掉不出东西。</li>
 * </ul>
 * 所以在 HEAD 直接按原版生存分支的顺序自己结算一遍：{@code BlockEvent.BreakEvent} 照旧触发（领地 /
 * 保护 Mod 能否决），移除方块走 {@code onDestroyedByPlayer}，统计与方块自身掉落交给
 * {@code playerDestroy}，只有原版掉落表为空时才补发方块物品，因此爆炸等其他拆方块途径不受影响，
 * 也不会凭空多出基岩。
 */
@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerGameModeMixin {

  /**
   * 构造时记下的玩家。用 {@code @Unique} 字段而不是 {@code @Shadow}，因为这个工程生成的 refmap
   * 里没有字段映射，正式环境里原版字段叫 {@code f_9245_} 之类的名字，{@code @Shadow} 会解析失败。
   */
  @Unique
  @Nullable
  private ServerPlayer craftingDead$player;

  @Inject(method = "<init>(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("TAIL"))
  private void craftingDead$capturePlayer(ServerPlayer player, CallbackInfo ci) {
    this.craftingDead$player = player;
  }

  @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"),
      cancellable = true)
  private void craftingDead$breakUnbreakable(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
    ServerPlayer player = this.craftingDead$player;
    if (player == null) {
      return;
    }

    // 只处理生存模式：冒险模式的原版限制、创造与旁观都不该被神话镐子绕过
    if (((ServerPlayerGameMode) (Object) this).getGameModeForPlayer() != GameType.SURVIVAL) {
      return;
    }

    // 1.19.2 没有 serverLevel()，ServerPlayer#getLevel() 已返回 ServerLevel
    ServerLevel level = player.getLevel();
    BlockState state = level.getBlockState(pos);
    if (!MythicBlockBreak.canMine(state, level, pos, player)) {
      return;
    }

    // 保护 Mod 取消 BreakEvent 时返回 -1，这次破坏就不做了
    int exp = ForgeHooks.onBlockBreakEvent(level, GameType.SURVIVAL, player, pos);
    if (exp == -1) {
      cir.setReturnValue(false);
      return;
    }

    ItemStack tool = player.getMainHandItem();
    if (tool.onBlockStartBreak(pos, player)) {
      cir.setReturnValue(false);
      return;
    }

    // 掉落必须在移除之前算：命令方块这类带方块实体的方块此时才读得到数据
    BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
    List<ItemStack> extraDrops =
        MythicBlockBreak.extraDrops(state, level, pos, player, blockEntity);

    ItemStack toolCopy = tool.copy();
    tool.mineBlock(level, state, pos, player);
    if (tool.isEmpty() && !toolCopy.isEmpty()) {
      ForgeEventFactory.onPlayerDestroyItem(player, toolCopy, InteractionHand.MAIN_HAND);
    }

    if (!state.onDestroyedByPlayer(level, pos, player, true, level.getFluidState(pos))) {
      return;
    }
    state.getBlock().destroy(level, pos, state);
    state.getBlock().playerDestroy(level, player, pos, state, blockEntity, toolCopy);

    for (ItemStack drop : extraDrops) {
      Block.popResource(level, pos, drop);
    }
    if (exp > 0) {
      state.getBlock().popExperience(level, pos, exp);
    }

    cir.setReturnValue(true);
  }
}
