package com.example.autominer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;

public class MinerCommand extends CommandBase {
    @Override public String getName() { return "miner"; }

    @Override public String getUsage(ICommandSender s) { return "/miner help"; }

    @Override public int getRequiredPermissionLevel() { return 0; }

    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) { return true; }

    private BlockPos parse(String[] a) {
        if (a.length >= 4) {
            return new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        }
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        return new BlockPos(p.posX, p.posY - 0.5, p.posZ); // блок під ногами
    }

    private static Boolean onOff(String s) {
        if ("on".equalsIgnoreCase(s)) return Boolean.TRUE;
        if ("off".equalsIgnoreCase(s)) return Boolean.FALSE;
        return null;
    }

    private static String c(String cmd, String desc) {
        return "\u00a7e/miner " + cmd + " \u00a77\u2014 " + desc;
    }

    private static void help(String topic) {
        String t = topic == null ? "" : topic.toLowerCase();
        boolean all = t.equals("all");
        if (t.isEmpty()) {
            AutoMiner.raw("\u00a76\u00a7l=== AutoMiner: довідка ===");
            AutoMiner.raw("\u00a7fШвидкий старт:");
            AutoMiner.raw(c("pos1", "стань на перший кут куба і введи (або вкажи x y z)"));
            AutoMiner.raw(c("pos2", "те саме для протилежного кута; різниця висот = скільки шарів копати"));
            AutoMiner.raw(c("start", "запустити бота (стій там, де він має починати). Можна з заготовкою: /miner start 3"));
            AutoMiner.raw(c("stop", "зупинити;  \u00a7e/miner status\u00a77 - налаштування;  \u00a7e/miner stats\u00a77 - статистика"));
            AutoMiner.raw("\u00a7fБот сам:\u00a77 копає плитами зверху вниз; коли інвентар повний - продає;");
            AutoMiner.raw("\u00a77якщо його зсунули/телепортували - іде на старт і починає спочатку;");
            AutoMiner.raw("\u00a77коли блоків немає - чекає, поки з'являться, і копає заново.");
            AutoMiner.raw("\u00a7fРозділи: \u00a7e/miner help zone\u00a77 (куб, заготовки), \u00a7e dig\u00a77 (режими, радіус), \u00a7e fast\u00a77 (швидкість),");
            AutoMiner.raw("\u00a7e sell\u00a77 (продаж), \u00a7e money\u00a77 (гроші, статистика), \u00a7e all\u00a77 (усе разом)");
            return;
        }
        boolean any = false;
        if (all || t.equals("zone")) {
            any = true;
            AutoMiner.raw("\u00a76--- Куб і заготовки ---");
            AutoMiner.raw(c("pos1 [x y z]", "перший кут куба; без чисел - блок під ногами"));
            AutoMiner.raw(c("pos2 [x y z]", "протилежний кут куба"));
            AutoMiner.raw(c("start [1-10]", "запустити; з номером - спершу завантажити заготовку"));
            AutoMiner.raw(c("stop", "зупинити бота"));
            AutoMiner.raw(c("preset save <1-10>", "зберегти поточні pos1/pos2 у заготовку"));
            AutoMiner.raw(c("preset set <1-10> x1 y1 z1 x2 y2 z2", "задати заготовку числами"));
            AutoMiner.raw(c("preset load <1-10>", "завантажити заготовку в pos1/pos2"));
            AutoMiner.raw(c("preset list", "показати всі 10 заготовок;  \u00a7epreset del <n>\u00a77 - видалити"));
            AutoMiner.raw(c("home [x y z]", "точка повернення (лише для режиму stand)"));
        }
        if (all || t.equals("dig")) {
            any = true;
            AutoMiner.raw("\u00a76--- Режими і копання ---");
            AutoMiner.raw(c("mode move|stand", "move = ходить по кубу (за замовч.), stand = стоїть на місці"));
            AutoMiner.raw(c("speed walk|sprint", "крок або біг (walk)"));
            AutoMiner.raw(c("run on|off", "рухатись під час копання (on) чи зупинятись на кожному блоці"));
            AutoMiner.raw(c("height 1-6", "скільки блоків заввишки копати за прохід (4)"));
            AutoMiner.raw(c("radius 0-6", "радіус ламання навколо бота (3)"));
            AutoMiner.raw(c("reach 3-5.8", "дальність руки (5.0); великі значення можуть не сподобатись античіту"));
        }
        if (all || t.equals("fast")) {
            any = true;
            AutoMiner.raw("\u00a76--- Швидкість копання ---");
            AutoMiner.raw(c("tool on|off", "сам вибирає найшвидший інструмент з хотбару (on)"));
            AutoMiner.raw(c("fast on|off", "без паузи між блоками + кілька миттєвих за тік (off, ризик для античіта)"));
            AutoMiner.raw(c("multi 1-10", "скільки миттєвих блоків за тік у режимі fast (3)"));
        }
        if (all || t.equals("sell")) {
            any = true;
            AutoMiner.raw("\u00a76--- Автопродаж (ПКМ по зірці, клік у меню) ---");
            AutoMiner.raw(c("sell on|off", "продавати, коли інвентар повний (on)"));
            AutoMiner.raw(c("sellnow", "продати просто зараз (для перевірки)"));
            AutoMiner.raw(c("sellslot 1-9", "слот хотбару зі зіркою (1)"));
            AutoMiner.raw(c("sellitem <id|any>", "який предмет натискати (minecraft:nether_star)"));
            AutoMiner.raw(c("menuitem <id>", "що натиснути в меню (minecraft:gold_block)"));
            AutoMiner.raw(c("menuslot <n|auto>", "або номер слота в меню (з 0), auto = шукати menuitem"));
            AutoMiner.raw(c("sellfree 0-35", "продавати, коли вільних слотів не більше N (0)"));
            AutoMiner.raw(c("selldelay 5-200", "пауза в тіках після відкриття меню/кліку (20)"));
        }
        if (all || t.equals("money")) {
            any = true;
            AutoMiner.raw("\u00a76--- Гроші і статистика ---");
            AutoMiner.raw(c("stats", "блоки і гроші: всього, за хвилину, за годину (100K, 2M, 40B...)"));
            AutoMiner.raw(c("reset", "обнулити лічильники"));
            AutoMiner.raw(c("moneyregex <regex|default>", "свій шаблон суми в чаті; перша група () = сума"));
            AutoMiner.raw(c("moneywin <сек>", "скільки секунд після продажу читати чат (15; 0 = завжди)"));
            AutoMiner.raw(c("lastmsg", "останні повідомлення чату, які бот бачив під час продажу"));
        }
        if (!any) AutoMiner.raw("\u00a7cНевідомий розділ. Спробуй: \u00a7e/miner help zone|dig|fast|sell|money|all");
    }

    private void preset(String[] a) {
        if (a.length < 2 || a[1].equalsIgnoreCase("list")) {
            for (int i = 0; i < 10; i++) {
                AutoMiner.msg((i + 1) + ": " + (AutoMiner.presets[i] == null ? "-" : AutoMiner.presets[i]));
            }
            return;
        }
        String sub = a[1].toLowerCase();
        if (a.length < 3) { AutoMiner.msg("/miner preset " + sub + " <1-10>"); return; }
        int n = Integer.parseInt(a[2]);
        if (n < 1 || n > 10) { AutoMiner.msg("Номер заготовки від 1 до 10."); return; }
        switch (sub) {
            case "save":
                if (AutoMiner.pos1 == null || AutoMiner.pos2 == null) {
                    AutoMiner.msg("Спочатку задай pos1 та pos2."); return;
                }
                AutoMiner.presets[n - 1] = AutoMiner.pos1.getX() + "," + AutoMiner.pos1.getY() + "," + AutoMiner.pos1.getZ() + ","
                        + AutoMiner.pos2.getX() + "," + AutoMiner.pos2.getY() + "," + AutoMiner.pos2.getZ();
                AutoMiner.savePresets();
                AutoMiner.msg("Заготовка " + n + " збережена: " + AutoMiner.presets[n - 1]);
                break;
            case "set":
                if (a.length < 9) { AutoMiner.msg("/miner preset set <n> x1 y1 z1 x2 y2 z2"); return; }
                AutoMiner.presets[n - 1] = Integer.parseInt(a[3]) + "," + Integer.parseInt(a[4]) + "," + Integer.parseInt(a[5]) + ","
                        + Integer.parseInt(a[6]) + "," + Integer.parseInt(a[7]) + "," + Integer.parseInt(a[8]);
                AutoMiner.savePresets();
                AutoMiner.msg("Заготовка " + n + " збережена: " + AutoMiner.presets[n - 1]);
                break;
            case "load":
                if (AutoMiner.applyPreset(n)) AutoMiner.msg("Заготовку " + n + " завантажено: pos1=" + AutoMiner.pos1 + " pos2=" + AutoMiner.pos2);
                else AutoMiner.msg("Заготовка " + n + " порожня.");
                break;
            case "del":
                AutoMiner.presets[n - 1] = null;
                AutoMiner.savePresets();
                AutoMiner.msg("Заготовку " + n + " видалено.");
                break;
            default:
                AutoMiner.msg("/miner preset list | save <n> | set <n> x1 y1 z1 x2 y2 z2 | load <n> | del <n>");
        }
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] a) throws CommandException {
        if (a.length == 0) { help(""); return; }
        try {
            switch (a[0].toLowerCase()) {
                case "help": help(a.length > 1 ? a[1] : ""); break;
                case "pos1": AutoMiner.pos1 = parse(a); AutoMiner.msg("pos1 = " + AutoMiner.pos1); break;
                case "pos2": AutoMiner.pos2 = parse(a); AutoMiner.msg("pos2 = " + AutoMiner.pos2); break;
                case "home": {
                    EntityPlayerSP p = Minecraft.getMinecraft().player;
                    AutoMiner.home = (a.length >= 4) ? parse(a) : new BlockPos(p.posX, p.posY, p.posZ);
                    AutoMiner.msg("Старт (home) = " + AutoMiner.home);
                    break;
                }
                case "preset": preset(a); break;
                case "mode": {
                    if (a.length < 2) { AutoMiner.msg("/miner mode move|stand"); break; }
                    if (a[1].equalsIgnoreCase("move")) {
                        AutoMiner.moveMode = true;
                        AutoMiner.msg("Режим: рух по кубу (плита за плитою зверху вниз).");
                    } else if (a[1].equalsIgnoreCase("stand")) {
                        AutoMiner.moveMode = false;
                        AutoMiner.msg("Режим: стоїть на місці, при зсуві повертається на home.");
                    } else AutoMiner.msg("/miner mode move|stand");
                    break;
                }
                case "speed": {
                    if (a.length < 2) { AutoMiner.msg("/miner speed walk|sprint"); break; }
                    if (a[1].equalsIgnoreCase("walk")) {
                        AutoMiner.sprint = false;
                        AutoMiner.msg("Швидкість: повільно (крок).");
                    } else if (a[1].equalsIgnoreCase("sprint")) {
                        AutoMiner.sprint = true;
                        AutoMiner.msg("Швидкість: біг.");
                    } else AutoMiner.msg("/miner speed walk|sprint");
                    break;
                }
                case "height": {
                    if (a.length < 2) { AutoMiner.msg("/miner height 1-6 (зараз " + AutoMiner.height + ")"); break; }
                    int h = Integer.parseInt(a[1]);
                    if (h < 1 || h > 6) { AutoMiner.msg("Висота від 1 до 6 блоків."); break; }
                    AutoMiner.height = h;
                    AutoMiner.msg("Висота копання: " + h + " блок(и) за прохід. Діє з наступної плити/старту.");
                    break;
                }
                case "run": {
                    Boolean v = a.length < 2 ? null : onOff(a[1]);
                    if (v == null) { AutoMiner.msg("/miner run on|off (зараз " + (AutoMiner.runWhileMining ? "on" : "off") + ")"); break; }
                    AutoMiner.runWhileMining = v;
                    AutoMiner.msg(v ? "Бот рухається під час копання." : "Бот зупиняється, поки ламає блоки.");
                    break;
                }
                case "radius": {
                    if (a.length < 2) { AutoMiner.msg("/miner radius 0-6 (зараз " + AutoMiner.radius + ")"); break; }
                    int r = Integer.parseInt(a[1]);
                    if (r < 0 || r > 6) { AutoMiner.msg("Радіус має бути від 0 до 6."); break; }
                    AutoMiner.radius = r;
                    AutoMiner.msg("Радіус ламання: " + r + (r == 0 ? " (лише клітинка попереду)" : ""));
                    break;
                }
                case "reach": {
                    if (a.length < 2) { AutoMiner.msg("/miner reach 3-5.8 (зараз " + AutoMiner.reach + ")"); break; }
                    double d = Double.parseDouble(a[1].replace(',', '.'));
                    if (d < 3.0 || d > 5.8) { AutoMiner.msg("Дальність від 3 до 5.8 (сервер зазвичай не дозволяє більше 6)."); break; }
                    AutoMiner.reach = d;
                    AutoMiner.msg("Дальність руки: " + d);
                    break;
                }
                case "fast": {
                    Boolean v = a.length < 2 ? null : onOff(a[1]);
                    if (v == null) { AutoMiner.msg("/miner fast on|off (зараз " + (AutoMiner.fast ? "on" : "off") + ")"); break; }
                    AutoMiner.fast = v;
                    AutoMiner.msg(v ? "Fast: без паузи між блоками + до " + AutoMiner.multi + " миттєвих блоків за тік. Увага: античіт може це помітити."
                            : "Fast вимкнено.");
                    break;
                }
                case "multi": {
                    if (a.length < 2) { AutoMiner.msg("/miner multi 1-10 (зараз " + AutoMiner.multi + ")"); break; }
                    int m = Integer.parseInt(a[1]);
                    if (m < 1 || m > 10) { AutoMiner.msg("Значення від 1 до 10."); break; }
                    AutoMiner.multi = m;
                    AutoMiner.msg("Миттєвих блоків за тік: " + m + " (діє лише з /miner fast on).");
                    break;
                }
                case "tool": {
                    Boolean v = a.length < 2 ? null : onOff(a[1]);
                    if (v == null) { AutoMiner.msg("/miner tool on|off (зараз " + (AutoMiner.autoTool ? "on" : "off") + ")"); break; }
                    AutoMiner.autoTool = v;
                    AutoMiner.msg(v ? "Автовибір найшвидшого інструмента: увімкнено." : "Автовибір інструмента вимкнено.");
                    break;
                }
                // ---------- продаж ----------
                case "sell": {
                    Boolean v = a.length < 2 ? null : onOff(a[1]);
                    if (v == null) { AutoMiner.msg("/miner sell on|off (зараз " + (AutoMiner.autoSell ? "on" : "off") + ")"); break; }
                    AutoMiner.autoSell = v;
                    AutoMiner.msg(v ? "Автопродаж при повному інвентарі: увімкнено." : "Автопродаж вимкнено.");
                    break;
                }
                case "sellnow": {
                    if (!AutoMiner.active) { AutoMiner.msg("Спочатку запусти бота (/miner start)."); break; }
                    AutoMiner.sellNow = true;
                    AutoMiner.msg("Запускаю продаж зараз.");
                    break;
                }
                case "sellslot": {
                    if (a.length < 2) { AutoMiner.msg("/miner sellslot 1-9 (зараз " + AutoMiner.sellSlot + ")"); break; }
                    int n = Integer.parseInt(a[1]);
                    if (n < 1 || n > 9) { AutoMiner.msg("Слот хотбару від 1 до 9."); break; }
                    AutoMiner.sellSlot = n;
                    AutoMiner.msg("Слот зі зіркою: " + n);
                    break;
                }
                case "sellitem": {
                    if (a.length < 2) { AutoMiner.msg("/miner sellitem <id|any> (зараз " + AutoMiner.sellItem + ")"); break; }
                    AutoMiner.sellItem = a[1].equalsIgnoreCase("any") ? "any" : a[1].toLowerCase();
                    AutoMiner.msg("Предмет для ПКМ: " + AutoMiner.sellItem);
                    break;
                }
                case "menuitem": {
                    if (a.length < 2) { AutoMiner.msg("/miner menuitem <id> (зараз " + AutoMiner.menuItem + ")"); break; }
                    AutoMiner.menuItem = a[1].toLowerCase();
                    AutoMiner.msg("Предмет для кліку в меню: " + AutoMiner.menuItem);
                    break;
                }
                case "menuslot": {
                    if (a.length < 2) { AutoMiner.msg("/miner menuslot <n|auto> (зараз " + (AutoMiner.menuSlot < 0 ? "auto" : String.valueOf(AutoMiner.menuSlot)) + ")"); break; }
                    if (a[1].equalsIgnoreCase("auto")) {
                        AutoMiner.menuSlot = -1;
                        AutoMiner.msg("Слот у меню: шукаю предмет " + AutoMiner.menuItem);
                    } else {
                        int n = Integer.parseInt(a[1]);
                        if (n < 0 || n > 200) { AutoMiner.msg("Номер слота від 0 до 200."); break; }
                        AutoMiner.menuSlot = n;
                        AutoMiner.msg("Слот у меню: " + n + " (нумерація з 0, зліва направо, зверху вниз).");
                    }
                    break;
                }
                case "sellfree": {
                    if (a.length < 2) { AutoMiner.msg("/miner sellfree 0-35 (зараз " + AutoMiner.sellFree + ")"); break; }
                    int n = Integer.parseInt(a[1]);
                    if (n < 0 || n > 35) { AutoMiner.msg("Значення від 0 до 35."); break; }
                    AutoMiner.sellFree = n;
                    AutoMiner.msg("Продаж, коли вільних слотів <= " + n);
                    break;
                }
                case "selldelay": {
                    if (a.length < 2) { AutoMiner.msg("/miner selldelay 5-200 тіків (зараз " + AutoMiner.sellDelay + ")"); break; }
                    int n = Integer.parseInt(a[1]);
                    if (n < 5 || n > 200) { AutoMiner.msg("Значення від 5 до 200 тіків."); break; }
                    AutoMiner.sellDelay = n;
                    AutoMiner.msg("Пауза після кліків: " + n + " тіків.");
                    break;
                }
                case "moneyregex": {
                    if (a.length < 2) { AutoMiner.msg("/miner moneyregex <regex|default>. Перша група () = сума грошей."); break; }
                    if (a[1].equalsIgnoreCase("default")) {
                        AutoMiner.setPattern(null);
                        AutoMiner.msg("Стандартний пошук грошей: $/€/£/₴ або слова грн/монет/руб/money/coins біля числа (k = тисячі).");
                    } else {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 1; i < a.length; i++) { if (i > 1) sb.append(' '); sb.append(a[i]); }
                        if (AutoMiner.setPattern(sb.toString())) AutoMiner.msg("Свій regex встановлено: " + sb);
                        else AutoMiner.msg("Неправильний regex.");
                    }
                    break;
                }
                case "moneywin": {
                    if (a.length < 2) { AutoMiner.msg("/miner moneywin <сек> (зараз " + AutoMiner.moneyWindow + ", 0 = завжди)"); break; }
                    int n = Integer.parseInt(a[1]);
                    if (n < 0 || n > 600) { AutoMiner.msg("Значення від 0 до 600."); break; }
                    AutoMiner.moneyWindow = n;
                    AutoMiner.msg("Гроші читаю з чату " + (n == 0 ? "завжди." : n + " с після продажу."));
                    break;
                }
                case "lastmsg": {
                    synchronized (AutoMiner.recent) {
                        if (AutoMiner.recent.isEmpty()) AutoMiner.msg("Повідомлень ще немає (вони записуються під час продажу).");
                        for (String m : AutoMiner.recent) AutoMiner.msg("> " + m);
                    }
                    break;
                }
                case "stats": {
                    AutoMiner.raw("\u00a76--- Статистика (час роботи " + AutoMiner.uptime() + ") ---");
                    AutoMiner.raw("\u00a7f" + AutoMiner.blocksLine() + "  \u00a77(точно: " + AutoMiner.mined + ")");
                    AutoMiner.raw("\u00a7e" + AutoMiner.moneyLine() + "  \u00a77(точно: " + Math.round(AutoMiner.money) + ")");
                    AutoMiner.raw("\u00a7fПродажів: " + AutoMiner.sales);
                    break;
                }
                case "reset":
                    AutoMiner.mined = 0; AutoMiner.activeTicks = 0; AutoMiner.money = 0; AutoMiner.sales = 0;
                    AutoMiner.msg("Лічильники обнулено.");
                    break;
                case "start": {
                    if (a.length >= 2) {
                        int n = Integer.parseInt(a[1]);
                        if (!AutoMiner.applyPreset(n)) { AutoMiner.msg("Заготовка " + n + " порожня або неправильна."); break; }
                        AutoMiner.msg("Заготовка " + n + ": pos1=" + AutoMiner.pos1 + " pos2=" + AutoMiner.pos2);
                    }
                    if (AutoMiner.pos1 == null || AutoMiner.pos2 == null) {
                        AutoMiner.msg("Спочатку задай pos1 та pos2 або /miner start <заготовка>"); break;
                    }
                    if (!AutoMiner.moveMode && AutoMiner.home == null) {
                        EntityPlayerSP p = Minecraft.getMinecraft().player;
                        AutoMiner.home = new BlockPos(p.posX, p.posY, p.posZ);
                    }
                    AutoMiner.begin();
                    AutoMiner.msg("Запущено. Режим: " + (AutoMiner.moveMode ? "рух" : "стоїть")
                            + ", швидкість: " + (AutoMiner.sprint ? "біг" : "крок"));
                    break;
                }
                case "stop": AutoMiner.stopMiner(); AutoMiner.msg("Зупинено."); break;
                case "status":
                    AutoMiner.msg("active=" + AutoMiner.active + " mode=" + (AutoMiner.moveMode ? "move" : "stand")
                            + " speed=" + (AutoMiner.sprint ? "sprint" : "walk") + " height=" + AutoMiner.height
                            + " run=" + AutoMiner.runWhileMining + " radius=" + AutoMiner.radius
                            + " reach=" + AutoMiner.reach);
                    AutoMiner.msg("fast=" + AutoMiner.fast + " multi=" + AutoMiner.multi + " tool=" + AutoMiner.autoTool
                            + " mined=" + AutoMiner.mined);
                    AutoMiner.msg("sell=" + AutoMiner.autoSell + " slot=" + AutoMiner.sellSlot + " item=" + AutoMiner.sellItem
                            + " menu=" + (AutoMiner.menuSlot >= 0 ? "slot " + AutoMiner.menuSlot : AutoMiner.menuItem)
                            + " free<=" + AutoMiner.sellFree + " sales=" + AutoMiner.sales + " money=" + AutoMiner.money);
                    AutoMiner.msg("pos1=" + AutoMiner.pos1 + " pos2=" + AutoMiner.pos2 + " home=" + AutoMiner.home);
                    break;
                default: help("");
            }
        } catch (NumberFormatException e) {
            AutoMiner.msg("Тут мають бути числа.");
        }
    }
}
