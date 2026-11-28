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
