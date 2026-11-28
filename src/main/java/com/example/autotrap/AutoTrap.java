package com.example.autotrap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Items;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

@Mod(modid = "autotrap", name = "AutoTrap", version = "1.3",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
public class AutoTrap {

    // ----- configuracoes -----
    static final double TRAP_RANGE = 5.0;
    static final double REACH = 4.5;
    static final int DELAY_TICKS = 0;      // ticks entre blocos (0 = o mais rapido)
    static final int MAX_TICKS = 200;
    static final boolean USE_OBSIDIAN = true;
    // -------------------------

    static final EnumFacing[] SIDES = {
            EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST};

    private final KeyBinding toggleKey =
            new KeyBinding("AutoTrap (1 trap)", Keyboard.KEY_G, "AutoTrap");

    // estado da trap (usado pelos outros arquivos)
    boolean active = false;
    EntityLivingBase target;
    int ticksLeft, cooldown, idle;
    int obsPhase = 0;           // 0 nada, 1 falta agua, 2 falta recolher agua
    boolean obsPending = false; // lava/agua ainda precisam ser feitas (depois dos blocos)
    EnumFacing gapDir = null;   // lado deixado aberto para a agua; fecha por ultimo
    BlockPos obsWater;
    BlockPos lavaCover;         // celula com lava que precisa ser coberta se der erro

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
        if (cooldown > 0) { cooldown--; return; }
        TrapStep.run(this, mc);
    }

    private void start(Minecraft mc) {
        EntityLivingBase t = TrapUtil.findTarget(mc, TRAP_RANGE);
        if (t == null) { say(mc, "nenhum alvo por perto."); return; }
        target = t;
        active = true;
        ticksLeft = MAX_TICKS;
        cooldown = 0;
        idle = 0;
        obsPhase = 0;
        gapDir = null;
        lavaCover = null;
        obsPending = USE_OBSIDIAN
                && TrapUtil.findItemSlot(mc.thePlayer, Items.lava_bucket) >= 0
                && TrapUtil.findItemSlot(mc.thePlayer, Items.water_bucket) >= 0;
        say(mc, "trap em " + t.getName());
    }

    void finish(Minecraft mc, String msg) {
        active = false;
        target = null;
        obsPhase = 0;
        obsPending = false;
        gapDir = null;
        say(mc, msg);
    }

    private void say(Minecraft mc, String msg) {
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText("[AutoTrap] " + msg));
        }
    }
}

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
