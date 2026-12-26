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

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.craftingdead.core.quality.MythicBlockBreak;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 神话镐子的挖掘进度。原版在 {@code getDestroyProgress} 里对硬度 -1 的方块直接返回 0，客户端和
 * 服务端都不会累计进度，因此这类方块永远挖不出裂缝。
 *
 * <p>这里在两端用同一个常量给出进度：客户端据此画裂缝动画并发包，服务端用同样的公式复检后接受破坏，
 * 不会出现客户端认为挖开了、服务端不认的脱同步。真正的掉落逻辑在
 * {@link ServerPlayerGameModeMixin} 里，规则集中在 {@link MythicBlockBreak}。
 */
@Mixin(BlockBehaviour.class)
public class BlockBehaviourMixin {

  @Inject(method = "getDestroyProgress(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F",
      at = @At("HEAD"), cancellable = true)
  private void craftingDead$mythicDestroyProgress(BlockState state, Player player,
      BlockGetter level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
    if (MythicBlockBreak.canMine(state, level, pos, player)) {
      cir.setReturnValue(MythicBlockBreak.PROGRESS_PER_TICK);
    }
  }
}
