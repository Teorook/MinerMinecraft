package com.example.autominer;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.MovementInput;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod(modid = AutoMiner.MODID, name = "AutoMiner", version = "1.8",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]")
public class AutoMiner {
    public static final String MODID = "autominer";

    // ---- налаштування (керуються командами) ----
    public static volatile boolean active = false;
    public static boolean moveMode = true;   // true = ходить по кубу, false = стоїть на місці
    public static boolean sprint = false;    // false = крок, true = біг
    public static int height = 4;            // скільки блоків заввишки копає за прохід (1..6)
    public static boolean runWhileMining = true; // true = не зупиняється під час копання
    public static boolean autoTool = true;   // автовибір найшвидшого інструмента з хотбару
    public static boolean fast = false;      // прибрати паузу між блоками + кілька миттєвих блоків за тік
    public static int multi = 3;             // скільки миттєвих блоків за тік (працює з fast)
    public static int mined = 0;             // лічильник викопаних блоків
    public static int activeTicks = 0;       // тіків роботи (для блоків/хв)

    // ---- продаж при повному інвентарі ----
    public static boolean autoSell = true;
    public static int sellSlot = 1;                          // слот хотбару зі "зіркою" (1..9)
    public static String sellItem = "minecraft:nether_star"; // який предмет натискати ("any" = будь-який)
    public static String menuItem = "minecraft:gold_block";  // який предмет натиснути в меню
    public static int menuSlot = -1;                         // номер слота в меню (-1 = шукати menuItem)
    public static int sellFree = 0;                          // продавати, коли вільних слотів <= цього
    public static int sellDelay = 20;                        // пауза (тіків) після відкриття меню / кліку
    public static int moneyWindow = 15;                      // скільки секунд після продажу читати чат (0 = завжди)
    public static volatile boolean sellNow = false;
    public static double money = 0;
    public static int sales = 0;
    public static Pattern customRegex = null;
    public static final List<String> recent = new ArrayList<String>();
    private static final String NUM = "(\\d{1,3}(?:[ ,.]\\d{3})+(?:[.,]\\d+)?|\\d+(?:[.,]\\d+)?)";
    private static final String SUF = "(?:\\s?([kKкК]|[mM]|[bB])(?![\\p{L}]))?";
    private static final Pattern M1 = Pattern.compile("(?iu)[$€£₴]\\s*" + NUM + SUF);
    private static final Pattern M2 = Pattern.compile("(?iu)" + NUM + SUF
            + "\\s*(?:[$€£₴]|грн|гривн|монет|коін|коин|койн|руб|долар|money|coins?|bucks)");

    // ---- заготовки координат ----
    public static final String[] presets = new String[10];
    public static int radius = 3;            // радіус ламання навколо бота (0..6)
    public static double reach = 5.0;        // дальність руки (3.0..5.8)
    public static BlockPos home, pos1, pos2;
    public static Vec3d startPos;            // де була введена команда start

    // ---- внутрішній стан ----
    private static boolean pendingInit = false;
    private boolean walking = false;
    private int idleTicks = 0;
    private BlockPos current = null;
    private RayTraceResult candHit;
    private final List<BlockPos> watch = new ArrayList<BlockPos>();
    private Field hitDelayField;
    private boolean delayFailed = false;

    // стан продажу
    private static final int SALE_NONE = 0, SALE_PREP = 1, SALE_USE = 2, SALE_WAITMENU = 3, SALE_CLICK = 4, SALE_WAIT2 = 5;
    private int saleState = SALE_NONE, saleTimer, saleTries, saleUses, saleCooldown, saleCheck, saleFails;
    private double saleX, saleY, saleZ;
    private long lastSaleMs = 0;


    private int slabTop, slabBot;   // поточна "плита": від slabBot до slabTop
    private int stuck;
    private double bestDist = Double.MAX_VALUE;
    private int[] tcell;
    private int band;
    private boolean bandFromMaxZ;

    // рух через InputUpdateEvent (можна бігти в одну сторону, дивлячись на блок)
    private boolean moving = false;
    private boolean moveJump = false;
    private float moveYaw = 0;
    private final Set<Long> bad = new HashSet<Long>();

    // відстеження зміщення / телепорту
    private EntityPlayerSP lastPlayer;
    private World lastWorld;
    private double lastX, lastY, lastZ;
    private boolean returning;
    private double retX, retZ;         // куди зараз повертається (стартова точка)
    private boolean waiting;           // куб порожній - чекаємо появи блоків
    private int waitTicks, waitBase;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        MinecraftForge.EVENT_BUS.register(this);
        ClientCommandHandler.instance.registerCommand(new MinerCommand());
        loadPresets();
    }

    public static void msg(String s) {
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p != null) p.sendMessage(new TextComponentString("[AutoMiner] " + s));
    }

    /** Повідомлення без префікса (для довідки), підтримує кольори через \u00a7. */
    public static void raw(String s) {
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p != null) p.sendMessage(new TextComponentString(s));
    }

    public static void begin() {
        pendingInit = true;
        active = true;
        mined = 0;
        activeTicks = 0;
        money = 0;
        sales = 0;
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
        moving = false;
        moveJump = false;
    }

    @SubscribeEvent
    public void onInput(InputUpdateEvent ev) {
        if (!active || !moving) return;
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p == null) return;
        MovementInput mi = ev.getMovementInput();
        double delta = Math.toRadians(moveYaw - p.rotationYaw);
        mi.moveForward = (float) Math.cos(delta);
        mi.moveStrafe = (float) -Math.sin(delta);
        if (moveJump) mi.jump = true;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != null) countBroken(mc);
        if (active && mc.player != null) {
            activeTicks++;
            if (saleCooldown > 0) saleCooldown--;
            if (saleCheck > 0 && --saleCheck == 0) verifySale(mc.player);
        }
        if (!active || mc.player == null || mc.world == null) {
            if (walking) releaseKeys();
            current = null;
            return;
        }
        EntityPlayerSP p = mc.player;
        if (pendingInit) {
            resetSale();
            if (moveMode) initMove(p);
            pendingInit = false;
        }
        if (moveMode) {
            tickMove(mc, p);
        } else {
            tickStand(mc, p);
        }
    }

    // =====================================================================
    //  РЕЖИМ РУХУ: шар за шаром зверху вниз, іде до найближчих блоків, що лишились
    // =====================================================================

    private void initMove(EntityPlayerSP p) {
        chooseStartSlab(p);
        tcell = null;
        stuck = 0;
        bestDist = Double.MAX_VALUE;
        bad.clear();
        returning = false;
        waiting = false;
        lastPlayer = null;
        startBands(p);
        startPos = new Vec3d(p.posX, p.posY, p.posZ);
        msg("Старт. Плита Y=" + slabBot + ".." + slabTop + " (вниз до Y=" + minY() + "). Стартова точка: "
                + (int) Math.floor(p.posX) + " " + (int) Math.floor(p.posY) + " " + (int) Math.floor(p.posZ));
    }

    /** Починаємо з верхньої плити; якщо бот уже глибоко в кубі - з його рівня. */
    private void chooseStartSlab(EntityPlayerSP p) {
        int topBot = Math.max(minY(), maxY() - height + 1);
        int feet = (int) Math.floor(p.posY);
        if (feet >= topBot - 1) {
            slabTop = maxY();
            slabBot = topBot;
        } else {
            rebaseToBot(p);
        }
    }

    /** Плита від рівня ніг бота вгору. */
    private void rebaseToBot(EntityPlayerSP p) {
        int feet = Math.max(minY(), Math.min(maxY(), (int) Math.floor(p.posY)));
        slabBot = feet;
        slabTop = Math.min(maxY(), feet + height - 1);
    }

    /** Усе спочатку: нова верхня плита, нові смуги, очищені пропуски. */
    private void restartSlabs(EntityPlayerSP p) {
        chooseStartSlab(p);
        tcell = null;
        stuck = 0;
        bestDist = Double.MAX_VALUE;
        bad.clear();
        startBands(p);
    }

    private void startBands(EntityPlayerSP p) {
        band = 0;
        bandFromMaxZ = Math.abs(p.posZ - maxZ()) < Math.abs(p.posZ - minZ());
    }

    /** Помічає телепорт/зміщення (стрибок >3 блоків за тік, нова гра/світ) -> все спочатку. */
    private void trackDisplacement(Minecraft mc, EntityPlayerSP p) {
        boolean changed = false;
        if (lastPlayer != null && saleState == SALE_NONE) {
            changed = (lastPlayer != p) || (lastWorld != mc.world);
            if (!changed) {
                double jx = p.posX - lastX, jz = p.posZ - lastZ;
                changed = (jx * jx + jz * jz) > 9.0;
            }
        }
        lastPlayer = p;
        lastWorld = mc.world;
        lastX = p.posX; lastY = p.posY; lastZ = p.posZ;
        if (changed) beginRestart(p, "Мене зсунуло.");
    }

    /** Іде на стартову точку, після чого починає все спочатку. */
    private void beginRestart(EntityPlayerSP p, String reason) {
        waiting = false;
        returning = true;
        stuck = 0;
        bestDist = Double.MAX_VALUE;
        releaseKeys();
        if (startPos == null) startPos = new Vec3d(p.posX, p.posY, p.posZ);
        retX = startPos.x;
        retZ = startPos.z;
        double sx = retX - p.posX, sz = retZ - p.posZ;
        if (Math.sqrt(sx * sx + sz * sz) > 500) {
            msg(reason + " Стартова точка занадто далеко (понад 500 блоків). Зупинено.");
            active = false;
            returning = false;
            return;
        }
        msg(reason + " Іду на стартову точку й починаю спочатку.");
    }

    /** Кількість блоків у кубі, які можна копати. */
    private int countWork(Minecraft mc) {
        int n = 0;
        for (int x = minX(); x <= maxX(); x++)
            for (int z = minZ(); z <= maxZ(); z++)
                for (int y = minY(); y <= maxY(); y++)
                    if (blockState(mc, new BlockPos(x, y, z)) == 1) n++;
        return n;
    }

    /** Задає напрямок руху. face=true: бот ще й дивиться туди; false: погляд лишається на блоці. */
    private void walkTo(Minecraft mc, EntityPlayerSP p, double tx, double tz, boolean face, boolean jump) {
        double dx = tx - p.posX, dz = tz - p.posZ;
        moveYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        if (face) {
            p.rotationYaw = moveYaw;
            p.rotationPitch = 0;
        }
        moving = true;
        moveJump = jump && p.collidedHorizontally && p.onGround;
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), sprint);
        walking = true;
    }

    private void tickMove(Minecraft mc, EntityPlayerSP p) {
        trackDisplacement(mc, p);
        if (!active) { releaseKeys(); return; }

        if (saleState != SALE_NONE) { tickSale(mc, p); return; }
        if (!returning && (sellNow || sellTriggered(p))) { sellNow = false; startSale(p); return; }

        // 1) повернення на старт після зміщення, потім усе спочатку
        if (returning) {
            double dx = retX - p.posX, dz = retZ - p.posZ;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist < 0.8) {
                returning = false;
                releaseKeys();
                restartSlabs(p);
                msg("Я на старті. Починаю копати спочатку.");
            } else {
                walkTo(mc, p, retX, retZ, true, true);
                if (dist < bestDist - 0.3) {
                    bestDist = dist;
                    stuck = 0;
                } else if (++stuck > 80) {
                    returning = false;
                    releaseKeys();
                    restartSlabs(p);
                    msg("Не можу дійти до старту. Починаю спочатку з поточного місця.");
                }
            }
            return;
        }

        // 1b) куб порожній - чекаємо, поки з'являться нові блоки (без обмеження часу)
        if (waiting) {
            releaseKeys();
            waitTicks++;
            if (waitTicks % 1200 == 0) msg("Чекаю на нові блоки вже " + (waitTicks / 1200) + " хв...");
            if (waitTicks % 60 == 0) {
                int c = countWork(mc);
                if (c < waitBase) waitBase = c;
                if (c > waitBase) beginRestart(p, "З'явились нові блоки (" + c + ").");
            }
            return;
        }

        if (p.posY < minY() - 1.5) {
            beginRestart(p, "Бот випав нижче куба.");
            return;
        }
        if (p.posY < slabBot - 1.5) {
            msg("Бот на нижчій плиті, продовжую звідси.");
            rebaseToBot(p);
            tcell = null;
            stuck = 0;
            bestDist = Double.MAX_VALUE;
            bad.clear();
            startBands(p);
            return;
        }

        // 2) цільова клітинка: найближча в поточній смузі, де ще є блоки
        if (tcell == null || !cellHasWork(mc, tcell[0], tcell[1])) {
            tcell = findCell(mc, p);
            stuck = 0;
            bestDist = Double.MAX_VALUE;
            if (tcell == null) {
                if (!bad.isEmpty()) msg("Плита Y=" + slabBot + ".." + slabTop + ": пропущено клітинок: " + bad.size());
                if (slabBot <= minY()) {
                    waitBase = countWork(mc);
                    waitTicks = 0;
                    waiting = true;
                    releaseKeys();
                    msg("Куб викопано. Чекаю на появу нових блоків (5 хв і більше)...");
                    return;
                }
                slabTop = slabBot - 1;
                slabBot = Math.max(minY(), slabTop - height + 1);
                bad.clear();
                startBands(p);
                msg("Плита Y=" + slabBot + ".." + slabTop);
                releaseKeys();
                return;
            }
        }
        double tx = tcell[0] + 0.5, tz = tcell[1] + 0.5;
        double ddx = tx - p.posX, ddz = tz - p.posZ;
        double dist = Math.sqrt(ddx * ddx + ddz * ddz);

        Vec3d eyes = p.getPositionEyes(1.0F);

        // 3) ламаємо все навколо себе в радіусі (і, за бажанням, рухаємось одночасно)
        BlockPos around = pickTarget(mc, p, eyes);
        current = around;
        if (around != null) {
            doMine(mc, p, eyes, around, candHit, true);
            if (runWhileMining && dist > 0.35) walkTo(mc, p, tx, tz, false, false);
            else releaseKeys();
            return;
        }

        // 4) якщо бот високо над плитою (вхід зверху) - копаємо вниз під собою
        int bx = (int) Math.floor(p.posX), bz = (int) Math.floor(p.posZ);
        boolean insideXZ = bx >= minX() && bx <= maxX() && bz >= minZ() && bz <= maxZ();
        if (p.posY > slabBot + 1.6 && p.onGround && insideXZ) {
            BlockPos under = new BlockPos(p.posX, p.posY - 0.5, p.posZ);
            if (under.getY() <= maxY() && blockState(mc, under) == 1) {
                RayTraceResult h = visible(mc, eyes, under);
                if (h != null) {
                    releaseKeys();
                    doMine(mc, p, eyes, under, h, false);
                    return;
                }
            }
        }

        // 5) йдемо до клітинки; "застряг" = немає наближення до цілі
        walkTo(mc, p, tx, tz, true, true);
        if (dist < bestDist - 0.3) {
            bestDist = dist;
            stuck = 0;
        } else if (++stuck > 100) {
            bad.add(key(tcell[0], tcell[1]));
            tcell = null;
            stuck = 0;
        }
    }

    private static long key(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }

    private boolean cellHasWork(Minecraft mc, int x, int z) {
        for (int y = slabBot; y <= slabTop; y++) {
            if (blockState(mc, new BlockPos(x, y, z)) == 1) return true;
        }
        return false;
    }

    /** Найближча клітинка в межах смуги zlo..zhi, де ще лишились блоки. */
    private int[] scan(Minecraft mc, EntityPlayerSP p, int zlo, int zhi) {
        double best = Double.MAX_VALUE;
        int[] res = null;
        for (int x = minX(); x <= maxX(); x++) {
            for (int z = zlo; z <= zhi; z++) {
                if (bad.contains(key(x, z))) continue;
                double dx = x + 0.5 - p.posX, dz = z + 0.5 - p.posZ;
                double d = dx * dx + dz * dz;
                if (d >= best) continue;
                if (cellHasWork(mc, x, z)) { best = d; res = new int[]{x, z}; }
            }
        }
        return res;
    }

    /** Іде смугами шириною 2*radius+1: спершу дочищає поточну смугу, потім наступну; в кінці підчистка решти. */
    private int[] findCell(Minecraft mc, EntityPlayerSP p) {
        int w = 2 * radius + 1;
        int total = maxZ() - minZ() + 1;
        int bandCount = (total + w - 1) / w;
        while (band < bandCount) {
            int zlo, zhi;
            if (bandFromMaxZ) {
                zhi = maxZ() - band * w;
                zlo = Math.max(minZ(), zhi - w + 1);
            } else {
                zlo = minZ() + band * w;
                zhi = Math.min(maxZ(), zlo + w - 1);
            }
            int[] c = scan(mc, p, zlo, zhi);
            if (c != null) return c;
            band++;
        }
        return scan(mc, p, minZ(), maxZ());
    }

    /** Найближчий видимий блок поточної плити в квадраті radius навколо бота (в межах куба). */
    private BlockPos pickTarget(Minecraft mc, EntityPlayerSP p, Vec3d eyes) {
        candHit = null;
        if (current != null && current.getY() >= slabBot && current.getY() <= slabTop
                && blockState(mc, current) == 1) {
            RayTraceResult h = visible(mc, eyes, current);
            if (h != null) { candHit = h; return current; }
        }
        int px = (int) Math.floor(p.posX), pz = (int) Math.floor(p.posZ);
        int x1 = Math.max(px - radius, minX()), x2 = Math.min(px + radius, maxX());
        int z1 = Math.max(pz - radius, minZ()), z2 = Math.min(pz + radius, maxZ());
        double reachSq = reach * reach;
        BlockPos bestPos = null;
        double best = Double.MAX_VALUE;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = slabBot; y <= slabTop; y++) {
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
        if (saleState != SALE_NONE) { tickSale(mc, p); return; }
        if (sellNow || sellTriggered(p)) { sellNow = false; startSale(p); return; }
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
                walkTo(mc, p, home.getX() + 0.5, home.getZ() + 0.5, true, true);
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
        doMine(mc, p, eyes, target, hit, false);
    }

    // =====================================================================

    // ---------- лічильник ----------

    private void countBroken(Minecraft mc) {
        if (watch.isEmpty()) return;
        for (BlockPos pos : watch) {
            if (blockState(mc, pos) != 1) mined++;
        }
        watch.clear();
    }

    /** 100000 -> 100K, 2000000 -> 2M, 40000000000 -> 40B. */
    public static String abbr(double v) {
        double a = Math.abs(v);
        double d = v;
        String suf = "";
        if (a >= 1e12) { d = v / 1e12; suf = "T"; }
        else if (a >= 1e9) { d = v / 1e9; suf = "B"; }
        else if (a >= 1e6) { d = v / 1e6; suf = "M"; }
        else if (a >= 1e3) { d = v / 1e3; suf = "K"; }
        String t = String.format(java.util.Locale.US, "%.1f", d);
        if (t.endsWith(".0")) t = t.substring(0, t.length() - 2);
        return t + suf;
    }

    public static String uptime() {
        long sec = activeTicks / 20;
        return String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
    }

    public static String blocksLine() {
        double perMin = activeTicks >= 100 ? mined * 1200.0 / activeTicks : 0;
        return "Blocks " + abbr(mined) + " | " + abbr(perMin) + "/min | " + abbr(perMin * 60) + "/h";
    }

    public static String moneyLine() {
        double perMin = activeTicks >= 200 ? money * 1200.0 / activeTicks : 0;
        return "Money " + abbr(money) + " | " + abbr(perMin) + "/min | " + abbr(perMin * 60) + "/h";
    }

    private String statusLabel() {
        if (!active) return "OFF";
        if (saleState != SALE_NONE) return "SELL";
        if (returning) return "RETURN";
        if (waiting) {
            int sec = waitTicks / 20;
            return "WAIT " + (sec / 60) + ":" + String.format(java.util.Locale.US, "%02d", sec % 60);
        }
        return "ON";
    }

    @SubscribeEvent
    public void onRender(RenderGameOverlayEvent.Post ev) {
        if (ev.getType() != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) return;
        if (!active && mined == 0 && money == 0) return;
        ScaledResolution res = ev.getResolution();
        FontRenderer fr = mc.fontRenderer;

        List<String> lines = new ArrayList<String>();
        List<Integer> colors = new ArrayList<Integer>();
        String st = statusLabel();
        lines.add("AutoMiner " + st);
        colors.add(!active ? 0xAAAAAA : st.equals("ON") ? 0x55FF55 : st.startsWith("WAIT") ? 0xFFFF55 : 0x55FFFF);
        lines.add(blocksLine()); colors.add(0xFFFFFF);
        if (autoSell || money > 0 || sales > 0) {
            lines.add(moneyLine()); colors.add(0xFFDD55);
        }
        lines.add("Sales " + sales + " | Time " + uptime()); colors.add(0xBBBBBB);

        int w = res.getScaledWidth(), h = res.getScaledHeight();
        int y = h - 12;
        for (int i = lines.size() - 1; i >= 0; i--) {
            String t = lines.get(i);
            fr.drawStringWithShadow(t, w - fr.getStringWidth(t) - 4, y, colors.get(i));
            y -= 10;
        }
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.005) return String.valueOf((long) Math.rint(v));
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    // ---------- гроші з чату ----------

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent ev) {
        if (!active) return;
        boolean inWindow = moneyWindow <= 0 || saleState != SALE_NONE
                || System.currentTimeMillis() - lastSaleMs <= moneyWindow * 1000L;
        if (!inWindow) return;
        String t = TextFormatting.getTextWithoutFormattingCodes(ev.getMessage().getUnformattedText());
        if (t == null || t.trim().isEmpty()) return;
        synchronized (recent) {
            recent.add(t);
            while (recent.size() > 8) recent.remove(0);
        }
        Double v = parseMoney(t);
        if (v != null && v > 0) money += v;
    }

    private static Double parseMoney(String t) {
        Matcher m;
        if (customRegex != null) {
            m = customRegex.matcher(t);
            if (!m.find()) return null;
            return parseNum(m.groupCount() >= 1 ? m.group(1) : m.group());
        }
        m = M1.matcher(t);
        if (!m.find()) {
            m = M2.matcher(t);
            if (!m.find()) return null;
        }
        Double v = parseNum(m.group(1));
        if (v == null) return null;
        String suf = m.group(2);
        if (suf != null) {
            if (suf.equalsIgnoreCase("k") || suf.equalsIgnoreCase("к")) v *= 1000.0;
            else if (suf.equalsIgnoreCase("m")) v *= 1000000.0;
            else if (suf.equalsIgnoreCase("b")) v *= 1000000000.0;
        }
        return v;
    }

    private static Double parseNum(String s) {
        if (s == null) return null;
        s = s.trim().replace(" ", "").replaceAll("[,.]+$", "");
        if (s.isEmpty()) return null;
        try {
            if (s.matches("\\d{1,3}([,.]\\d{3})+")) return Double.parseDouble(s.replaceAll("[,.]", ""));
            int last = Math.max(s.lastIndexOf(','), s.lastIndexOf('.'));
            if (last < 0) return Double.parseDouble(s);
            String before = s.substring(0, last).replaceAll("[,.]", "");
            return Double.parseDouble(before + "." + s.substring(last + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---------- продаж: зірка (ПКМ) -> меню -> золотий блок (ЛКМ) ----------

    private void resetSale() {
        saleState = SALE_NONE;
        saleCooldown = 0;
        saleCheck = 0;
        saleFails = 0;
    }

    private int freeSlots(EntityPlayerSP p) {
        int n = 0;
        for (int i = 0; i < 36; i++) if (p.inventory.getStackInSlot(i).isEmpty()) n++;
        return n;
    }

    private boolean sellTriggered(EntityPlayerSP p) {
        return autoSell && saleCooldown <= 0 && freeSlots(p) <= sellFree;
    }

    private void startSale(EntityPlayerSP p) {
        saleX = p.posX; saleY = p.posY; saleZ = p.posZ;
        releaseKeys();
        Minecraft.getMinecraft().playerController.resetBlockRemoving();   // скасувати поточне ламання
        saleState = SALE_PREP;
        saleTimer = 6;                                                    // даємо боту зупинитись
        saleUses = 0;
        saleTries = 0;
        lastSaleMs = System.currentTimeMillis();
        msg("Інвентар заповнений, продаю...");
    }

    private void abortSale(String reason) {
        msg(reason);
        saleState = SALE_NONE;
        saleCooldown = 600;
        releaseKeys();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null && mc.currentScreen instanceof GuiContainer) mc.player.closeScreen();
    }

    private void finishSale(EntityPlayerSP p) {
        saleState = SALE_NONE;
        sales++;
        lastSaleMs = System.currentTimeMillis();
        saleCooldown = 100;
        saleCheck = 60;
        releaseKeys();
        double dx = p.posX - saleX, dz = p.posZ - saleZ;
        if (moveMode && dx * dx + dz * dz > 2.25) beginRestart(p, "Після продажу мене перенесло.");
        msg("Продаж #" + sales + " виконано.");
    }

    private void verifySale(EntityPlayerSP p) {
        if (freeSlots(p) <= sellFree) {
            if (++saleFails >= 3) {
                autoSell = false;
                msg("Інвентар не звільняється після 3 продажів. Автопродаж вимкнено (/miner sell on).");
            } else {
                msg("Інвентар усе ще заповнений після продажу.");
            }
        } else {
            saleFails = 0;
        }
    }

    private Slot findMenuSlot(EntityPlayerSP p) {
        Container c = p.openContainer;
        if (menuSlot >= 0) return menuSlot < c.inventorySlots.size() ? c.inventorySlots.get(menuSlot) : null;
        for (Slot sl : c.inventorySlots) {
            if (sl.inventory == p.inventory) continue;   // лише слоти самого меню
            ItemStack st = sl.getStack();
            if (st.isEmpty()) continue;
            ResourceLocation rl = st.getItem().getRegistryName();
            if (rl != null && rl.toString().equals(menuItem)) return sl;
        }
        return null;
    }

    private boolean menuOpen(Minecraft mc, EntityPlayerSP p) {
        return mc.currentScreen instanceof GuiContainer && p.openContainer != null && p.openContainer != p.inventoryContainer;
    }

    private boolean checkSellItem(EntityPlayerSP p) {
        ItemStack st = p.inventory.getStackInSlot(sellSlot - 1);
        if (st.isEmpty()) {
            abortSale("У слоті " + sellSlot + " порожньо, продаж скасовано.");
            return false;
        }
        if (!"any".equalsIgnoreCase(sellItem)) {
            ResourceLocation rl = st.getItem().getRegistryName();
            if (rl == null || !rl.toString().equals(sellItem)) {
                abortSale("У слоті " + sellSlot + " має бути " + sellItem + ", а там " + rl + ". Продаж скасовано.");
                return false;
            }
        }
        return true;
    }

    private void tickSale(Minecraft mc, EntityPlayerSP p) {
        switch (saleState) {
            case SALE_PREP:                       // обираємо слот і чекаємо, поки сервер це "побачить"
                p.inventory.currentItem = sellSlot - 1;
                if (!checkSellItem(p)) return;
                if (--saleTimer <= 0) saleState = SALE_USE;
                break;
            case SALE_USE:
                p.inventory.currentItem = sellSlot - 1;
                if (!checkSellItem(p)) return;
                saleUses++;
                if (saleUses > 1) msg("ПКМ по предмету, спроба " + saleUses + "/3...");
                mc.playerController.processRightClick(p, mc.world, EnumHand.MAIN_HAND);
                p.swingArm(EnumHand.MAIN_HAND);
                saleTries = 0;
                saleState = SALE_WAITMENU;
                break;
            case SALE_WAITMENU:
                if (menuOpen(mc, p)) {
                    saleTimer = sellDelay;        // даємо серверу наповнити меню
                    saleTries = 0;
                    saleState = SALE_CLICK;
                } else if (++saleTries > 40) {
                    if (saleUses < 3) {
                        msg("Меню не відкрилось, пробую ще раз...");
                        saleState = SALE_PREP;
                        saleTimer = 5;
                    } else {
                        abortSale("Меню не відкрилось після 3 спроб. Продаж скасовано.");
                    }
                }
                break;
            case SALE_CLICK: {
                if (saleTimer > 0) { saleTimer--; break; }
                if (!menuOpen(mc, p)) { abortSale("Меню закрилось раніше, ніж я натиснув. Продаж скасовано."); break; }
                Slot target = findMenuSlot(p);
                if (target == null) {
                    if (++saleTries > 60) abortSale("У меню не знайдено " + (menuSlot >= 0 ? "слот " + menuSlot : menuItem) + ". Продаж скасовано.");
                    break;
                }
                mc.playerController.windowClick(p.openContainer.windowId, target.slotNumber, 0, ClickType.PICKUP, p);
                saleTimer = sellDelay;
                saleState = SALE_WAIT2;
                break;
            }
            case SALE_WAIT2:
                if (--saleTimer <= 0) {
                    if (mc.currentScreen instanceof GuiContainer) p.closeScreen();
                    finishSale(p);
                }
                break;
            default:
                saleState = SALE_NONE;
        }
    }

    // ---------- заготовки координат ----------

    private static File presetFile() {
        return new File(Minecraft.getMinecraft().mcDataDir, "config/autominer-presets.properties");
    }

    public static void loadPresets() {
        try {
            File f = presetFile();
            if (!f.exists()) return;
            Properties pr = new Properties();
            FileInputStream in = new FileInputStream(f);
            try { pr.load(in); } finally { in.close(); }
            for (int i = 0; i < 10; i++) presets[i] = pr.getProperty(String.valueOf(i + 1));
        } catch (Exception e) {
            // ігноруємо: заготовки просто будуть порожні
        }
    }

    public static void savePresets() {
        try {
            File f = presetFile();
            f.getParentFile().mkdirs();
            Properties pr = new Properties();
            for (int i = 0; i < 10; i++) if (presets[i] != null) pr.setProperty(String.valueOf(i + 1), presets[i]);
            FileOutputStream out = new FileOutputStream(f);
            try { pr.store(out, "AutoMiner presets: x1,y1,z1,x2,y2,z2"); } finally { out.close(); }
        } catch (Exception e) {
            msg("Не вдалося зберегти заготовки у файл: " + e.getMessage());
        }
    }

    /** Завантажує заготовку n (1..10) у pos1/pos2. */
    public static boolean applyPreset(int n) {
        if (n < 1 || n > 10 || presets[n - 1] == null) return false;
        try {
            String[] a = presets[n - 1].split(",");
            pos1 = new BlockPos(Integer.parseInt(a[0].trim()), Integer.parseInt(a[1].trim()), Integer.parseInt(a[2].trim()));
            pos2 = new BlockPos(Integer.parseInt(a[3].trim()), Integer.parseInt(a[4].trim()), Integer.parseInt(a[5].trim()));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean setPattern(String regex) {
        try {
            customRegex = (regex == null) ? null : Pattern.compile(regex);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- швидкість ----------

    private void selectBestTool(EntityPlayerSP p, IBlockState st) {
        int best = p.inventory.currentItem;
        float bestSpeed = p.inventory.getStackInSlot(best).getDestroySpeed(st);
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            float sp = stack.getDestroySpeed(st);
            if (sp > bestSpeed + 0.01F) { bestSpeed = sp; best = i; }
        }
        if (best != p.inventory.currentItem) p.inventory.currentItem = best;
    }

    /** Скидає внутрішню паузу (5 тіків) між зламаними блоками. */
    private void freeDelay(Minecraft mc) {
        if (delayFailed) return;
        try {
            if (hitDelayField == null) {
                hitDelayField = ReflectionHelper.findField(PlayerControllerMP.class, "field_78781_i", "blockHitDelay");
            }
            hitDelayField.setInt(mc.playerController, 0);
        } catch (Exception e) {
            delayFailed = true;
            msg("Fast: не вдалося прибрати паузу ламання (" + e.getClass().getSimpleName() + "). Працює без неї.");
        }
    }

    private boolean instamine(Minecraft mc, EntityPlayerSP p, BlockPos pos) {
        if (mc.playerController.isInCreativeMode()) return true;
        IBlockState st = mc.world.getBlockState(pos);
        return st.getPlayerRelativeBlockHardness(p, mc.world, pos) >= 1.0F;
    }

    private static class Cand {
        final BlockPos pos;
        final double d;
        Cand(BlockPos pos, double d) { this.pos = pos; this.d = d; }
    }

    /** Ламає ще до max миттєвих блоків за цей самий тік. */
    private void mineExtras(Minecraft mc, EntityPlayerSP p, Vec3d eyes, BlockPos exclude, int max) {
        int px = (int) Math.floor(p.posX), pz = (int) Math.floor(p.posZ);
        int x1 = Math.max(px - radius, minX()), x2 = Math.min(px + radius, maxX());
        int z1 = Math.max(pz - radius, minZ()), z2 = Math.min(pz + radius, maxZ());
        double reachSq = reach * reach;
        List<Cand> list = new ArrayList<Cand>();
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = slabBot; y <= slabTop; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (pos.equals(exclude) || blockState(mc, pos) != 1) continue;
                    double d = eyes.squareDistanceTo(x + 0.5, y + 0.5, z + 0.5);
                    if (d > reachSq || !instamine(mc, p, pos)) continue;
                    list.add(new Cand(pos, d));
                }
        Collections.sort(list, new Comparator<Cand>() {
            @Override public int compare(Cand a, Cand b) { return Double.compare(a.d, b.d); }
        });
        int done = 0;
        for (Cand c : list) {
            if (done >= max) break;
            RayTraceResult h = visible(mc, eyes, c.pos);
            if (h == null) continue;
            freeDelay(mc);
            mc.playerController.onPlayerDamageBlock(c.pos, h.sideHit);
            watch.add(c.pos);
            done++;
        }
    }

    /** Один "удар" по цілі + (якщо fast) додаткові миттєві блоки в той самий тік. */
    private void doMine(Minecraft mc, EntityPlayerSP p, Vec3d eyes, BlockPos target, RayTraceResult hit, boolean extras) {
        if (autoTool) selectBestTool(p, mc.world.getBlockState(target));
        boolean insta = extras && fast && multi > 1 && instamine(mc, p, target);
        if (fast) freeDelay(mc);
        mineBlock(mc, p, eyes, target, hit);
        watch.add(target);
        if (insta) mineExtras(mc, p, eyes, target, multi - 1);
    }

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
