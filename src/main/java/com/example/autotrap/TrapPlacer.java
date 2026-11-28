package com.example.autotrap;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;

/** Coloca um bloco normal em pos, apoiando-se num vizinho solido ao alcance. */
public final class TrapPlacer {

    static final int FAIL = 0, PLACED = 1, AIMING = 2;

    private TrapPlacer() {}

    static int tryPlace(AutoTrap a, Minecraft mc, BlockPos pos, int slot) {
        WorldClient w = mc.theWorld;
        EntityPlayerSP p = mc.thePlayer;

        if (!TrapUtil.isReplaceable(w, pos)) return FAIL;

        AxisAlignedBB box = new AxisAlignedBB(pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
        if (p.getEntityBoundingBox().intersectsWith(box)) return FAIL;

        Vec3 eyes = p.getPositionEyes(1.0F);

        for (EnumFacing side : EnumFacing.values()) {
            BlockPos support = pos.offset(side);
            Block sb = w.getBlockState(support).getBlock();
            if (!sb.getMaterial().isSolid()) continue;

            EnumFacing face = side.getOpposite();
            Vec3 hit = new Vec3(
                    support.getX() + 0.5 + face.getFrontOffsetX() * 0.5,
                    support.getY() + 0.5 + face.getFrontOffsetY() * 0.5,
                    support.getZ() + 0.5 + face.getFrontOffsetZ() * 0.5);
            if (eyes.distanceTo(hit) > AutoTrap.REACH) continue;

            if (!TrapUtil.lookAt(p, eyes, hit)) return AIMING;

            int prev = p.inventory.currentItem;
            p.inventory.currentItem = slot;
            boolean ok = mc.playerController.onPlayerRightClick(
                    p, w, p.inventory.getStackInSlot(slot), support, face, hit);
            p.inventory.currentItem = prev;
            if (ok) {
                p.swingItem();
                a.cooldown = AutoTrap.DELAY_TICKS;
                a.idle = 0;
                return PLACED;
            }
        }
        return FAIL;
    }
}
