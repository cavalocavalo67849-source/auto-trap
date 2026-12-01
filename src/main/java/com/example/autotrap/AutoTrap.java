package com.example.autotrap;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;

/**
 * AutoTrap (guia de mira): NAO coloca blocos. Gira a camera suavemente ate o
 * proximo ponto onde voce deve colocar um bloco. Quem clica e voce.
 * Use apenas em singleplayer ou em servidores que permitam.
 */
@Mod(modid = "autotrap", name = "AutoTrap", version = "1.3",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
public class AutoTrap {

    // ----- configuracoes -----
    private static final double TRAP_RANGE = 5.0;
    private static final double REACH = 5.0;
    private static final float AIM_TOLERANCE = 2.0F;
    private static final float AIM_SPEED = 180.0F;  // graus maximos por tick (180 = mira em 1 tick)
    private static final int MAX_TICKS = 600;
    private static final int MAX_IDLE = 60;         // ticks sem nenhum ponto alcancavel
    // -------------------------

    private static final EnumFacing[] SIDES = {
            EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};

    private final KeyBinding toggleKey =
            new KeyBinding("AutoTrap (guia de mira)", Keyboard.KEY_G, "AutoTrap");

    private boolean active = false;
    private EntityLivingBase target;
    private int ticksLeft, idle;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        ClientRegistry.registerKeyBinding(toggleKey);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) { active = false; return; }

        if (toggleKey.isPressed()) {
            if (active) { finish(mc, "cancelada."); return; }
            if (mc.currentScreen == null) start(mc);
        }

        if (!active || mc.currentScreen != null) return;
        if (--ticksLeft <= 0) { finish(mc, "tempo esgotado."); return; }
        if (target == null || !target.isEntityAlive()
                || mc.thePlayer.getDistanceToEntity(target) > TRAP_RANGE + 2.0) {
            finish(mc, "alvo perdido.");
            return;
        }
        step(mc);
    }

    private void start(Minecraft mc) {
        EntityLivingBase t = findTarget(mc);
        if (t == null) { say(mc, "nenhum alvo por perto."); return; }
        target = t;
        active = true;
        ticksLeft = MAX_TICKS;
        idle = 0;
        say(mc, "guiando mira em " + t.getName());
    }

    private void finish(Minecraft mc, String msg) {
        active = false;
        target = null;
        say(mc, msg);
    }

    private void say(Minecraft mc, String msg) {
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText("[AutoTrap] " + msg));
        }
    }

    // ---------------------------------------------------------------
    // Logica principal: so guia a mira, nunca coloca nada
    // ---------------------------------------------------------------
    private void step(Minecraft mc) {
        WorldClient w = mc.theWorld;
        EntityPlayerSP p = mc.thePlayer;

        BlockPos feet = new BlockPos(
                MathHelper.floor_double(target.posX),
                MathHelper.floor_double(target.posY),
                MathHelper.floor_double(target.posZ));
        BlockPos cap = feet.up(2);

        // trap completa quando os 4 lados e a tampa estiverem preenchidos
        boolean pending = isReplaceable(w, cap);
        for (EnumFacing dir : SIDES) {
            if (isReplaceable(w, feet.offset(dir))) pending = true;
        }
        if (!pending) { finish(mc, "trap completa!"); return; }

        // so guia a mira se voce estiver segurando um bloco colocavel
        if (!holdingBlock(p)) {
            if (ticksLeft % 40 == 0) say(mc, "segure um bloco na mao.");
            return;
        }

        // ordem dos alvos: 4 lados, tampa, depois coluna de apoio (c1, c2) de cada lado
        List<BlockPos> order = new ArrayList<BlockPos>();
        for (EnumFacing dir : SIDES) order.add(feet.offset(dir));
        order.add(cap);
        for (EnumFacing dir : SIDES) {
            order.add(feet.up().offset(dir));
            order.add(feet.up(2).offset(dir));
        }

        for (BlockPos pos : order) {
            if (!isReplaceable(w, pos)) continue;
            Vec3 aim = findAimPoint(mc, pos);
            if (aim == null) continue;
            idle = 0;
            guideTo(p, p.getPositionEyes(1.0F), aim);
            return;
        }

        // ha blocos pendentes, mas nenhum ponto alcancavel agora (chegue mais perto)
        if (idle % 20 == 0) say(mc, "nenhum ponto alcancavel, chegue mais perto.");
        if (++idle > MAX_IDLE) finish(mc, "sem alcance para os blocos restantes.");
    }

    // ---------------------------------------------------------------
    // Acha o ponto onde voce deve clicar para colocar um bloco em 'pos'
    // ---------------------------------------------------------------
    private Vec3 findAimPoint(Minecraft mc, BlockPos pos) {
        WorldClient w = mc.theWorld;
        EntityPlayerSP p = mc.thePlayer;

        AxisAlignedBB box = new AxisAlignedBB(pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
        if (p.getEntityBoundingBox().intersectsWith(box)) return null;

        Vec3 eyes = p.getPositionEyes(1.0F);
        Vec3 best = null;
        double bestD = Double.MAX_VALUE;

        for (EnumFacing side : EnumFacing.values()) {
            BlockPos support = pos.offset(side);
            Block sb = w.getBlockState(support).getBlock();
            if (!sb.getMaterial().isSolid()) continue;

            EnumFacing face = side.getOpposite();
            Vec3 hit = new Vec3(
                    support.getX() + 0.5 + face.getFrontOffsetX() * 0.5,
                    support.getY() + 0.5 + face.getFrontOffsetY() * 0.5,
                    support.getZ() + 0.5 + face.getFrontOffsetZ() * 0.5);
            double d = eyes.distanceTo(hit);
            if (d > REACH) continue;

            // nada no caminho entre seus olhos e a face
            Vec3 end = eyes.addVector((hit.xCoord - eyes.xCoord) * 1.1,
                    (hit.yCoord - eyes.yCoord) * 1.1, (hit.zCoord - eyes.zCoord) * 1.1);
            MovingObjectPosition mop = w.rayTraceBlocks(eyes, end, false, true, false);
            if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
                    || !mop.getBlockPos().equals(support)) continue;

            if (d < bestD) { bestD = d; best = hit; }
        }
        return best;
    }

    // ---------------------------------------------------------------
    // Utilitarios
    // ---------------------------------------------------------------
    /** Gira a camera em direcao ao ponto, no maximo AIM_SPEED graus por tick. */
    private void guideTo(EntityPlayerSP p, Vec3 eyes, Vec3 aim) {
        double dx = aim.xCoord - eyes.xCoord;
        double dy = aim.yCoord - eyes.yCoord;
        double dz = aim.zCoord - eyes.zCoord;
        double hd = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
        float pitch = (float) -(Math.atan2(dy, hd) * 180.0 / Math.PI);

        float dyaw = MathHelper.wrapAngleTo180_float(yaw - p.rotationYaw);
        float dpitch = pitch - p.rotationPitch;
        if (Math.abs(dyaw) <= AIM_TOLERANCE && Math.abs(dpitch) <= AIM_TOLERANCE) return;

        p.rotationYaw += MathHelper.clamp_float(dyaw, -AIM_SPEED, AIM_SPEED);
        p.rotationPitch = MathHelper.clamp_float(
                p.rotationPitch + MathHelper.clamp_float(dpitch, -AIM_SPEED, AIM_SPEED),
                -90.0F, 90.0F);
    }

    private boolean holdingBlock(EntityPlayerSP p) {
        ItemStack s = p.inventory.getCurrentItem();
        if (s == null || !(s.getItem() instanceof ItemBlock)) return false;
        Block b = ((ItemBlock) s.getItem()).getBlock();
        return !(b instanceof BlockFalling) && !(b instanceof ITileEntityProvider);
    }

    private EntityLivingBase findTarget(Minecraft mc) {
        EntityLivingBase best = null;
        double bestDist = TRAP_RANGE;
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            if (!(e instanceof EntityLivingBase) || !e.isEntityAlive()) continue;
            boolean isPlayer = e instanceof EntityPlayer && e != mc.thePlayer
                    && !((EntityPlayer) e).isSpectator();
            if (!(e instanceof IMob) && !isPlayer) continue;
            double d = mc.thePlayer.getDistanceToEntity(e);
            if (d <= bestDist) {
                bestDist = d;
                best = (EntityLivingBase) e;
            }
        }
        return best;
    }

    private boolean isReplaceable(WorldClient w, BlockPos pos) {
        return w.getBlockState(pos).getBlock().isReplaceable(w, pos);
    }
}
