package com.example.autominer;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

@Mod(modid = AutoMiner.MODID, name = "AutoMiner", version = "1.0",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]")
public class AutoMiner {
    public static final String MODID = "autominer";
    private static final double REACH_SQ = 4.5 * 4.5;

    public static volatile boolean active = false;
    public static BlockPos home, pos1, pos2;

    private boolean walking = false;
    private int idleTicks = 0;
    private BlockPos current = null;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        MinecraftForge.EVENT_BUS.register(this);
        ClientCommandHandler.instance.registerCommand(new MinerCommand());
    }

    public static void msg(String s) {
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p != null) p.sendMessage(new TextComponentString("[AutoMiner] " + s));
    }

    private void releaseKeys() {
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
        walking = false;
    }

    public static void stopMiner() {
        active = false;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!active || mc.player == null || mc.world == null) {
            if (walking) releaseKeys();
            current = null;
            return;
        }
        EntityPlayerSP p = mc.player;

        // 1) Якщо координати змінились - повертаємось на старт
        if (home != null) {
            double dx = home.getX() + 0.5 - p.posX;
            double dz = home.getZ() + 0.5 - p.posZ;
            double distSq = dx * dx + dz * dz;

            if (Math.abs(p.posY - home.getY()) > 4) {
                msg("Висота сильно змінилась, зупиняюсь.");
                releaseKeys();
                active = false;
                return;
            }
            if (distSq > (walking ? 0.04 : 0.64)) {
                p.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                p.rotationPitch = 0;
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), p.collidedHorizontally);
                walking = true;
                return;
            } else if (walking) {
                releaseKeys();
            }
        }

        // 2) Копаємо блоки із зони
        Vec3d eyes = p.getPositionEyes(1.0F);
        BlockPos target = null;
        RayTraceResult hit = null;

        if (current != null) {
            hit = visible(mc, eyes, current);
            if (hit != null) target = current;
        }
        if (target == null) {
            double best = Double.MAX_VALUE;
            BlockPos pp = new BlockPos(p.posX, p.posY, p.posZ);
            int r = 5;
            int x1 = Math.max(pp.getX() - r, Math.min(pos1.getX(), pos2.getX()));
            int x2 = Math.min(pp.getX() + r, Math.max(pos1.getX(), pos2.getX()));
            int y1 = Math.max(pp.getY() - r, Math.min(pos1.getY(), pos2.getY()));
            int y2 = Math.min(pp.getY() + r + 1, Math.max(pos1.getY(), pos2.getY()));
            int z1 = Math.max(pp.getZ() - r, Math.min(pos1.getZ(), pos2.getZ()));
            int z2 = Math.min(pp.getZ() + r, Math.max(pos1.getZ(), pos2.getZ()));
            for (int x = x1; x <= x2; x++)
                for (int y = y1; y <= y2; y++)
                    for (int z = z1; z <= z2; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        double d = eyes.squareDistanceTo(x + 0.5, y + 0.5, z + 0.5);
                        if (d > REACH_SQ || d >= best) continue;
                        RayTraceResult rt = visible(mc, eyes, pos);
                        if (rt != null) { best = d; target = pos; hit = rt; }
                    }
        }
        current = target;

        if (target == null) {
            if (++idleTicks > 40) {
                msg("Немає що копати в зоні досяжності. Зупинено.");
                active = false;
                idleTicks = 0;
            }
            return;
        }
        idleTicks = 0;

        // повертаємо погляд на блок
        double dx = hit.hitVec.x - eyes.x, dy = hit.hitVec.y - eyes.y, dz = hit.hitVec.z - eyes.z;
        p.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        p.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));

        mc.playerController.onPlayerDamageBlock(target, hit.sideHit);
        p.swingArm(EnumHand.MAIN_HAND);
    }

    /** Повертає результат рейтрейсу, якщо блок можна копати і він видимий. */
    private RayTraceResult visible(Minecraft mc, Vec3d eyes, BlockPos pos) {
        IBlockState st = mc.world.getBlockState(pos);
        if (st.getBlock() == Blocks.AIR || st.getMaterial().isLiquid()) return null;
        if (st.getBlockHardness(mc.world, pos) < 0) return null; // бедрок тощо
        if (eyes.squareDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH_SQ) return null;
        Vec3d center = new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        RayTraceResult rt = mc.world.rayTraceBlocks(eyes, center, false, true, false);
        if (rt != null && rt.typeOfHit == RayTraceResult.Type.BLOCK && rt.getBlockPos().equals(pos)) return rt;
        return null;
    }
}
