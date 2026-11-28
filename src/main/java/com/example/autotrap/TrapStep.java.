package com.example.autotrap;

import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;

/** Ordem: blocos (3 lados + tampa), depois lava e agua, e por fim fecha o lado aberto. */
public final class TrapStep {

    private TrapStep() {}

    private static boolean place(AutoTrap a, Minecraft mc, BlockPos pos, int slot) {
        return slot >= 0 && TrapPlacer.tryPlace(a, mc, pos, slot) != TrapPlacer.FAIL;
    }

    static void run(AutoTrap a, Minecraft mc) {
        WorldClient w = mc.theWorld;
        EntityPlayerSP p = mc.thePlayer;

        if (a.obsPhase != 0) { TrapObsidian.obsidianStep(a, mc); return; }

        int slot = TrapUtil.findBlockSlot(p);
        BlockPos feet = new BlockPos(
                MathHelper.floor_double(a.target.posX),
                MathHelper.floor_double(a.target.posY),
                MathHelper.floor_double(a.target.posZ));

        // escolhe o lado que fica aberto (o mais perto de voce) enquanto lava/agua nao foram feitas
        if (a.obsPending && a.gapDir == null) {
            a.gapDir = TrapUtil.chooseGap(mc, feet, AutoTrap.SIDES);
            if (a.gapDir == null) a.obsPending = false;
        }

        // seguranca: se sobrou lava, cobre com bloco
        if (a.lavaCover != null) {
            if (w.getBlockState(a.lavaCover).getBlock().getMaterial() != Material.lava) {
                a.lavaCover = null;
            } else if (place(a, mc, a.lavaCover, slot)) {
                return;
            }
        }

        boolean pending = false;

        // blocos na parte de baixo (pula o lado aberto se vai fazer obsidian)
        for (EnumFacing dir : AutoTrap.SIDES) {
            if (a.obsPending && dir == a.gapDir) continue;
            BlockPos pos = feet.offset(dir);
            if (!TrapUtil.isReplaceable(w, pos)) continue;
            pending = true;
            if (place(a, mc, pos, slot)) return;
        }

        // tampa na cabeca (com coluna de apoio de 2 blocos num dos lados)
        BlockPos cap = feet.up(2);
        if (TrapUtil.isReplaceable(w, cap)) {
            pending = true;
            if (place(a, mc, cap, slot)) return;
            for (EnumFacing dir : AutoTrap.SIDES) {
                if (a.obsPending && dir == a.gapDir) continue;
                BlockPos c1 = feet.up().offset(dir);
                BlockPos c2 = feet.up(2).offset(dir);
                if (TrapUtil.isReplaceable(w, c1)) {
                    if (place(a, mc, c1, slot)) return;
                } else if (TrapUtil.isReplaceable(w, c2)) {
                    if (place(a, mc, c2, slot)) return;
                }
            }
        }

        if (pending) {
            if (++a.idle > 20) a.finish(mc, "sem alcance ou sem blocos na hotbar.");
            return;
        }

        // blocos prontos: agora lava no alvo e agua no lado aberto
        if (a.obsPending) {
            if (!TrapObsidian.tryObsidian(a, mc, feet, a.gapDir)) a.obsPending = false;
            return;
        }

        a.finish(mc, "trap completa!");
    }
}
