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
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashSet;
import java.util.Set;

@Mod(modid = AutoMiner.MODID, name = "AutoMiner", version = "1.3",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]")
public class AutoMiner {
    public static final String MODID = "autominer";

    // ---- налаштування (керуються командами) ----
    public static volatile boolean active = false;
    public static boolean moveMode = true;   // true = ходить по кубу, false = стоїть на місці
    public static boolean sprint = false;    // false = крок, true = біг
    public static int radius = 3;            // радіус ламання навколо бота (0..6)
    public static double reach = 5.0;        // дальність руки (3.0..5.8)
    public static int far = 20;              // якщо зміщений далі за це від місця зупинки -> іде на старт
    public static BlockPos home, pos1, pos2;
    public static Vec3d startPos;            // де була введена команда start

    // ---- внутрішній стан ----
    private static boolean pendingInit = false;
    private boolean walking = false;
    private int idleTicks = 0;
    private BlockPos current = null;
    private RayTraceResult candHit;

    private int layer;
    private int stuck;
    private int[] tcell;
    private final Set<Long> bad = new HashSet<Long>();

    // відстеження зміщення / телепорту
    private EntityPlayerSP lastPlayer;
    private World lastWorld;
    private double lastX, lastY, lastZ;
    private boolean returning;
    private double resX, resY, resZ;   // де бот зупинився
    private double retX, retZ;         // куди зараз повертається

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
    //  РЕЖИМ РУХУ: шар за шаром зверху вниз, іде до найближчих блоків, що лишились
    // =====================================================================

    private void initMove(EntityPlayerSP p) {
        layer = (int) Math.floor(p.posY);
        layer = Math.max(minY(), Math.min(maxY(), layer));
        tcell = null;
        stuck = 0;
        bad.clear();
        returning = false;
        lastPlayer = null;
        startPos = new Vec3d(p.posX, p.posY, p.posZ);
        msg("Старт. Шар Y=" + layer + " (вниз до Y=" + minY() + "). Стартова точка: "
                + (int) Math.floor(p.posX) + " " + (int) Math.floor(p.posY) + " " + (int) Math.floor(p.posZ));
    }

    /** Помічає телепорт/зміщення (стрибок >3 блоків за тік, нова гра/світ) і обирає, куди повертатись. */
    private void trackDisplacement(Minecraft mc, EntityPlayerSP p) {
        boolean changed = false;
        if (lastPlayer != null) {
            changed = (lastPlayer != p) || (lastWorld != mc.world);
            if (!changed) {
                double jx = p.posX - lastX, jz = p.posZ - lastZ;
                changed = (jx * jx + jz * jz) > 9.0;
            }
        }
        if (changed) {
            if (!returning) { resX = lastX; resY = lastY; resZ = lastZ; }
            returning = true;
            stuck = 0;
            double dx = resX - p.posX, dz = resZ - p.posZ;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d <= far) {
                retX = resX; retZ = resZ;
                msg("Мене зсунуло. Повертаюсь туди, де зупинився.");
            } else if (startPos != null) {
                double sx = startPos.x - p.posX, sz = startPos.z - p.posZ;
                if (Math.sqrt(sx * sx + sz * sz) > 300) {
                    msg("Занадто далеко навіть до стартової точки. Зупинено.");
                    active = false;
                    returning = false;
                } else {
                    retX = startPos.x; retZ = startPos.z;
                    msg("Занадто далеко від місця зупинки. Іду на стартову точку.");
                }
            }
        }
        lastPlayer = p;
        lastWorld = mc.world;
        lastX = p.posX; lastY = p.posY; lastZ = p.posZ;
    }

    private void walkTo(Minecraft mc, EntityPlayerSP p, double tx, double tz) {
        double dx = tx - p.posX, dz = tz - p.posZ;
        p.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        p.rotationPitch = 0;
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), sprint);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), p.collidedHorizontally && p.onGround);
        walking = true;
    }

    private void tickMove(Minecraft mc, EntityPlayerSP p) {
        trackDisplacement(mc, p);
        if (!active) { releaseKeys(); return; }

        // 1) повернення після зміщення
        if (returning) {
            double dx = retX - p.posX, dz = retZ - p.posZ;
            if (dx * dx + dz * dz < 0.5) {
                returning = false;
                releaseKeys();
                stuck = 0;
                msg("Я на місці, продовжую копати.");
            } else {
                walkTo(mc, p, retX, retZ);
                if (++stuck > 600) {
                    msg("Не можу дійти до точки повернення. Зупинено.");
                    active = false;
                    releaseKeys();
                }
            }
            return;
        }

        if (p.posY < layer - 1.5) {
            msg("Бот опинився нижче за поточний шар. Зупинено.");
            active = false;
            releaseKeys();
            return;
        }

        Vec3d eyes = p.getPositionEyes(1.0F);

        // 2) ламаємо все навколо себе в радіусі
        BlockPos around = pickTarget(mc, p, eyes);
        current = around;
        if (around != null) {
            releaseKeys();
            stuck = 0;
            mineBlock(mc, p, eyes, around, candHit);
            return;
        }

        // 3) якщо бот високо над шаром (вхід зверху) - копаємо вниз під собою
        int bx = (int) Math.floor(p.posX), bz = (int) Math.floor(p.posZ);
        boolean insideXZ = bx >= minX() && bx <= maxX() && bz >= minZ() && bz <= maxZ();
        if (p.posY > layer + 1.6 && p.onGround && insideXZ) {
            BlockPos under = new BlockPos(p.posX, p.posY - 0.5, p.posZ);
            if (under.getY() <= maxY() && blockState(mc, under) == 1) {
                RayTraceResult h = visible(mc, eyes, under);
                if (h != null) {
                    releaseKeys();
                    mineBlock(mc, p, eyes, under, h);
                    return;
                }
            }
        }

        // 4) обираємо найближчу клітинку шару, де ще є блоки, і йдемо до неї
        if (tcell == null || !cellHasWork(mc, tcell[0], tcell[1])) {
            tcell = findCell(mc, p);
            stuck = 0;
            if (tcell == null) {
                if (!bad.isEmpty()) msg("Шар Y=" + layer + ": пропущено клітинок: " + bad.size());
                if (layer <= minY()) {
                    msg("Готово! Куб викопано.");
                    active = false;
                    releaseKeys();
                    return;
                }
                layer--;
                bad.clear();
                msg("Шар Y=" + layer);
                releaseKeys();
                return;
            }
        }

        walkTo(mc, p, tcell[0] + 0.5, tcell[1] + 0.5);
        if (++stuck > 150) {
            bad.add(key(tcell[0], tcell[1]));
            tcell = null;
            stuck = 0;
        }
    }

    private static long key(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }

    private boolean cellHasWork(Minecraft mc, int x, int z) {
        if (blockState(mc, new BlockPos(x, layer, z)) == 1) return true;
        return layer + 1 <= maxY() && blockState(mc, new BlockPos(x, layer + 1, z)) == 1;
    }

    /** Найближча (по горизонталі) клітинка шару, в якій ще лишились блоки. */
    private int[] findCell(Minecraft mc, EntityPlayerSP p) {
        double best = Double.MAX_VALUE;
        int[] res = null;
        for (int x = minX(); x <= maxX(); x++) {
            for (int z = minZ(); z <= maxZ(); z++) {
                if (bad.contains(key(x, z))) continue;
                double dx = x + 0.5 - p.posX, dz = z + 0.5 - p.posZ;
                double d = dx * dx + dz * dz;
                if (d >= best) continue;
                if (cellHasWork(mc, x, z)) { best = d; res = new int[]{x, z}; }
            }
        }
        return res;
    }

    /** Найближчий видимий блок поточного шару в квадраті radius навколо бота (в межах куба). */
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
        double reachSq = reach * reach;
        BlockPos bestPos = null;
        double best = Double.MAX_VALUE;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = layer; y <= yTop; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (blockState(mc, pos) != 1) continue;
                    double d = eyes.squareDistanceTo(x + 0.5, y + 0.5, z + 0.5);
                    if (d > reachSq || d >= best) continue;
                    RayTraceResult rt = visible(mc, eyes, pos);
                    if (rt != null) { best = d; bestPos = pos; candHit = rt; }
                }
        return bestPos;
    }

    /** 0 = вільно, 1 = можна копати, 2 = незламний. */
    private int blockState(Minecraft mc, BlockPos pos) {
        IBlockState st = mc.world.getBlockState(pos);
        if (st.getBlock() == Blocks.AIR || st.getMaterial().isLiquid()) return 0;
        if (!st.getMaterial().blocksMovement()) return 0;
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
                walkTo(mc, p, home.getX() + 0.5, home.getZ() + 0.5);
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
            double reachSq = reach * reach;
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
                        if (d > reachSq || d >= best) continue;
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
        if (eyes.squareDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > reach * reach) return null;
        Vec3d center = new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        RayTraceResult rt = mc.world.rayTraceBlocks(eyes, center, false, true, false);
        if (rt != null && rt.typeOfHit == RayTraceResult.Type.BLOCK && rt.getBlockPos().equals(pos)) return rt;
        return null;
    }
}
