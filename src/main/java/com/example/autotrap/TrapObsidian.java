package com.example.autotrap;

import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Items;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;

/** Lava na celula do alvo, agua no lado aberto, depois recolhe a agua. */
public final class TrapObsidian {

    private TrapObsidian() {}

    static boolean tryObsidian(AutoTrap a, Minecraft mc, BlockPos feet, EnumFacing dir) {
        if (dir == null) return false;
        WorldClient w = mc.theWorld;
        EntityPlayerSP p = mc.thePlayer;

        int lavaSlot = TrapUtil.findItemSlot(p, Items.lava_bucket);
        int waterSlot = TrapUtil.findItemSlot(p, Items.water_bucket);
        if (lavaSlot < 0 || waterSlot < 0) return false;

        BlockPos ground = feet.down();
        BlockPos q = feet.offset(dir);
        if (!w.getBlockState(ground).getBlock().getMaterial().isSolid()) return false;
        if (!w.isAirBlock(feet) || !w.isAirBlock(q)) return false;
        if (!w.getBlockState(q.down()).getBlock().getMaterial().isSolid()) return false;

        int r = TrapUtil.useBucket(mc, lavaSlot, TrapUtil.topPoint(ground), ground, EnumFacing.UP, false);
        if (r == 0) { a.idle = 0; return true; }   // ainda mirando
        if (r < 0) return false;                   // nao da, segue so com blocos

        a.obsPhase = 1;
        a.obsWater = q;
        a.lavaCover = feet;
        a.obsPending = false;
        a.idle = 0;
        a.cooldown = AutoTrap.DELAY_TICKS;
        return true;
    }

    static void obsidianStep(AutoTrap a, Minecraft mc) {
        WorldClient w = mc.theWorld;
        EntityPlayerSP p = mc.thePlayer;

        if (a.obsPhase == 1) {
            int ws = TrapUtil.findItemSlot(p, Items.water_bucket);
            if (ws < 0) { a.obsPhase = 0; return; }
            BlockPos ground = a.obsWater.down();
            int r = TrapUtil.useBucket(mc, ws, TrapUtil.topPoint(ground), ground, EnumFacing.UP, false);
            if (r == 0) return;
            if (r < 0) { a.obsPhase = 0; return; }   // lavaCover cobre a lava depois
            a.obsPhase = 2;
            a.cooldown = AutoTrap.DELAY_TICKS;
            return;
        }

        if (a.obsPhase == 2) {
            if (w.getBlockState(a.obsWater).getBlock().getMaterial() != Material.water) {
                a.obsPhase = 0;
                return;
            }
            int bs = TrapUtil.findItemSlot(p, Items.bucket);
            if (bs < 0) { a.obsPhase = 0; return; }
            Vec3 aim = new Vec3(a.obsWater.getX() + 0.5, a.obsWater.getY() + 0.9, a.obsWater.getZ() + 0.5);
            int r = TrapUtil.useBucket(mc, bs, aim, a.obsWater, null, true);
            if (r == 0) return;
            a.obsPhase = 0;          // recolheu, ou nao deu; o proximo passo fecha o lado com bloco
            a.cooldown = AutoTrap.DELAY_TICKS;
        }
    }
}
