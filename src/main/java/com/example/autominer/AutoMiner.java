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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Mod(modid = AutoMiner.MODID, name = "AutoMiner", version = "1.2",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]")
public class AutoMiner {
    public static final String MODID = "autominer";
    private static final double REACH_SQ = 4.5 * 4.5;

    // ---- налаштування (керуються командами) ----
    public static volatile boolean active = false;
    public static boolean moveMode = true;   // true = ходить по кубу, false = стоїть на місці
    public static boolean sprint = false;    // false = крок, true = біг
    public static int radius = 1;            // радіус ламання навколо бота (0 = лише клітинка попереду)
    public static BlockPos home, pos1, pos2;

    // ---- внутрішній стан ----
    private static boolean pendingInit = false;
    private boolean walking = false;
    private int idleTicks = 0;
    private BlockPos current = null;

    private int layer;
    private int wpIdx;
    private int stuck;
    private List<int[]> wps;
    private RayTraceResult candHit;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        MinecraftForge.EVENT_BUS.register(this);
        ClientCommandHandler.instance.registerCommand(new MinerCommand());
    }

    public static void msg(String s) {
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p != null) p.sendMessage(new TextComponentString("[AutoMiner] " + s));
    }

    public static void begin() {
        pendingInit = true;
        active = true;
    }

    public static void stopMiner() {
        active = false;
    }

    // ---- межі куба ----
    private static int minX() { return Math.min(pos1.getX(), pos2.getX()); }
    private static int maxX() { return Math.max(pos1.getX(), pos2.getX()); }
    private static int minY() { return Math.min(pos1.getY(), pos2.getY()); }
    private static int maxY() { return Math.max(pos1.getY(), pos2.getY()); }
    private static int minZ() { return Math.min(pos1.getZ(), pos2.getZ()); }
    private static int maxZ() { return Math.max(pos1.getZ(), pos2.getZ()); }

    private void releaseKeys() {
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
        walking = false;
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
        if (moveMode) {
            if (pendingInit) { initMove(p); pendingInit = false; }
            tickMove(mc, p);
        } else {
            tickStand(mc, p);
        }
    }

    // =====================================================================
    //  РЕЖИМ РУХУ: шар за шаром зверху вниз, змійкою по всьому кубу
    // =====================================================================

    private void initMove(EntityPlayerSP p) {
        layer = (int) Math.floor(p.posY);
        layer = Math.max(minY(), Math.min(maxY(), layer)); // якщо бот над кубом, починає з верхнього шару
        boolean fromMaxX = Math.abs(p.posX - maxX()) < Math.abs(p.posX - minX());
        boolean fromMaxZ = Math.abs(p.posZ - maxZ()) < Math.abs(p.posZ - minZ());
        wps = build(fromMaxX, fromMaxZ);
        wpIdx = 0;
        stuck = 0;
        msg("Старт. Шар Y=" + layer + " (вниз до Y=" + minY() + "), клітинок у шарі: " + wps.size());
    }

    private List<int[]> build(boolean fromMaxX, boolean fromMaxZ) {
        List<int[]> l = new ArrayList<int[]>();
        int rows = maxZ() - minZ();
        int cols = maxX() - minX();
        for (int k = 0; k <= rows; k++) {
            int z = fromMaxZ ? maxZ() - k : minZ() + k;
            boolean desc = fromMaxX ^ (k % 2 == 1);
            for (int i = 0; i <= cols; i++) {
                int x = desc ? maxX() - i : minX() + i;
                l.add(new int[]{x, z});
            }
        }
        return l;
    }

    private void tickMove(Minecraft mc, EntityPlayerSP p) {
        if (wps == null) { active = false; return; }

        // шар завершено -> наступний вниз, обхід у зворотному порядку
        if (wpIdx >= wps.size()) {
            if (layer <= minY()) {
                msg("Готово! Куб викопано.");
                active = false;
                releaseKeys();
                return;
            }
            layer--;
            Collections.reverse(wps);
            wpIdx = 0;
            stuck = 0;
            msg("Шар Y=" + layer);
            return;
        }

        if (p.posY < layer - 1.5) {
            msg("Бот опинився нижче за поточний шар. Зупинено.");
            active = false;
            releaseKeys();
            return;
        }

        int[] c = wps.get(wpIdx);
        BlockPos feet = new BlockPos(c[0], layer, c[1]);
        BlockPos head = feet.up();
        int sf = blockState(mc, feet);
        int sh = head.getY() <= maxY() ? blockState(mc, head) : 0;

        if (sf == 2 || sh == 2) {
            msg("Незламний блок, пропускаю клітинку " + c[0] + " " + c[1]);
            wpIdx++;
            stuck = 0;
            return;
        }

        Vec3d eyes = p.getPositionEyes(1.0F);

        // ламаємо все навколо себе в заданому радіусі (поточний шар)
        BlockPos around = pickTarget(mc, p, eyes);
        current = around;
        if (around != null) {
            releaseKeys();
            mineBlock(mc, p, eyes, around, candHit);
            return;
        }

        BlockPos toMine = sf == 1 ? feet : (sh == 1 ? head : null);

        if (toMine != null) {
            RayTraceResult hit = visible(mc, eyes, toMine);
            if (hit != null) {
                releaseKeys();
                mineBlock(mc, p, eyes, toMine, hit);
                return;
            }
        }

        boolean inCell = toMine == null
                && (int) Math.floor(p.posX) == c[0]
                && (int) Math.floor(p.posZ) == c[1];
        if (inCell) {
            wpIdx++;
            stuck = 0;
            return;
        }

        // йдемо до центру клітинки
        double dx = c[0] + 0.5 - p.posX;
        double dz = c[1] + 0.5 - p.posZ;
        p.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        p.rotationPitch = 0;
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), sprint);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), p.collidedHorizontally && p.onGround);
        walking = true;

        if (++stuck > 200) {
            msg("Застряг, пропускаю клітинку " + c[0] + " " + c[1]);
            wpIdx++;
            stuck = 0;
        }
    }

    /** Обирає найближчий видимий блок поточного шару в квадраті radius навколо бота (в межах куба). */
    private BlockPos pickTarget(Minecraft mc, EntityPlayerSP p, Vec3d eyes) {
        candHit = null;
        if (current != null && (current.getY() == layer || current.getY() == layer + 1)
                && blockState(mc, current) == 1) {
            RayTraceResult h = visible(mc, eyes, current);
            if (h != null) { candHit = h; return current; }
        }
        int px = (int) Math.floor(p.posX), pz = (int) Math.floor(p.posZ);
        int x1 = Math.max(px - radius, minX()), x2 = Math.min(px + radius, maxX());
        int z1 = Math.max(pz - radius, minZ()), z2 = Math.min(pz + radius, maxZ());
        int yTop = Math.min(layer + 1, maxY());
        BlockPos bestPos = null;
        double best = Double.MAX_VALUE;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = layer; y <= yTop; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (blockState(mc, pos) != 1) continue;
                    double d = eyes.squareDistanceTo(x + 0.5, y + 0.5, z + 0.5);
                    if (d > REACH_SQ || d >= best) continue;
                    RayTraceResult rt = visible(mc, eyes, pos);
                    if (rt != null) { best = d; bestPos = pos; candHit = rt; }
                }
        return bestPos;
    }

    /** 0 = вільно, 1 = можна копати, 2 = незламний. */
    private int blockState(Minecraft mc, BlockPos pos) {
        IBlockState st = mc.world.getBlockState(pos);
        if (st.getBlock() == Blocks.AIR || st.getMaterial().isLiquid()) return 0;
        if (!st.getMaterial().blocksMovement()) return 0; // трава, факели тощо не заважають
        if (st.getBlockHardness(mc.world, pos) < 0) return 2;
        return 1;
    }

    // =====================================================================
    //  РЕЖИМ "СТОЇТЬ": копає зону навколо себе, при зсуві повертається на home
    // =====================================================================

    private void tickStand(Minecraft mc, EntityPlayerSP p) {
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
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), sprint);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), p.collidedHorizontally);
                walking = true;
                return;
            } else if (walking) {
                releaseKeys();
            }
        }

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
            int r = Math.max(radius, 1);
            int x1 = Math.max(pp.getX() - r, minX());
            int x2 = Math.min(pp.getX() + r, maxX());
            int y1 = Math.max(pp.getY() - r, minY());
            int y2 = Math.min(pp.getY() + r + 1, maxY());
            int z1 = Math.max(pp.getZ() - r, minZ());
            int z2 = Math.min(pp.getZ() + r, maxZ());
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
        mineBlock(mc, p, eyes, target, hit);
    }

    // =====================================================================

    private void mineBlock(Minecraft mc, EntityPlayerSP p, Vec3d eyes, BlockPos target, RayTraceResult hit) {
        double dx = hit.hitVec.x - eyes.x, dy = hit.hitVec.y - eyes.y, dz = hit.hitVec.z - eyes.z;
        p.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        p.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        mc.playerController.onPlayerDamageBlock(target, hit.sideHit);
        p.swingArm(EnumHand.MAIN_HAND);
    }

    /** Повертає результат рейтрейсу, якщо блок можна копати і він видимий у межах досяжності. */
    private RayTraceResult visible(Minecraft mc, Vec3d eyes, BlockPos pos) {
        IBlockState st = mc.world.getBlockState(pos);
        if (st.getBlock() == Blocks.AIR || st.getMaterial().isLiquid()) return null;
        if (st.getBlockHardness(mc.world, pos) < 0) return null;
        if (eyes.squareDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH_SQ) return null;
        Vec3d center = new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        RayTraceResult rt = mc.world.rayTraceBlocks(eyes, center, false, true, false);
        if (rt != null && rt.typeOfHit == RayTraceResult.Type.BLOCK && rt.getBlockPos().equals(pos)) return rt;
        return null;
    }
}
