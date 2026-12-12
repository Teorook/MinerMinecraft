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

    @Override public String getUsage(ICommandSender s) {
        return "/miner pos1|pos2 [x y z] | home [x y z] | mode move|stand | speed walk|sprint | height 1-6 | fast on|off | multi 1-10 | tool on|off | reset | run on|off | radius 0-6 | reach 3-5.8 | far <n> | start | stop | status";
    }

    @Override public int getRequiredPermissionLevel() { return 0; }

    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) { return true; }

    private BlockPos parse(String[] a) {
        if (a.length >= 4) {
            return new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        }
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        return new BlockPos(p.posX, p.posY - 0.5, p.posZ); // блок під ногами
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] a) throws CommandException {
        if (a.length == 0) { AutoMiner.msg(getUsage(sender)); return; }
        try {
            switch (a[0].toLowerCase()) {
                case "pos1": AutoMiner.pos1 = parse(a); AutoMiner.msg("pos1 = " + AutoMiner.pos1); break;
                case "pos2": AutoMiner.pos2 = parse(a); AutoMiner.msg("pos2 = " + AutoMiner.pos2); break;
                case "home": {
                    EntityPlayerSP p = Minecraft.getMinecraft().player;
                    AutoMiner.home = (a.length >= 4) ? parse(a) : new BlockPos(p.posX, p.posY, p.posZ);
                    AutoMiner.msg("Старт (home) = " + AutoMiner.home);
                    break;
                }
                case "mode": {
                    if (a.length < 2) { AutoMiner.msg("/miner mode move|stand"); break; }
                    if (a[1].equalsIgnoreCase("move")) {
                        AutoMiner.moveMode = true;
                        AutoMiner.msg("Режим: рух по кубу (шар за шаром зверху вниз).");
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
                case "radius": {
                    if (a.length < 2) { AutoMiner.msg("/miner radius 0-6 (зараз " + AutoMiner.radius + ")"); break; }
                    int r = Integer.parseInt(a[1]);
                    if (r < 0 || r > 6) { AutoMiner.msg("Радіус має бути від 0 до 6."); break; }
                    AutoMiner.radius = r;
                    AutoMiner.msg("Радіус ламання: " + r + (r == 0 ? " (лише клітинка попереду)" : ""));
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
                    if (a.length < 2) { AutoMiner.msg("/miner run on|off (зараз " + (AutoMiner.runWhileMining ? "on" : "off") + ")"); break; }
                    if (a[1].equalsIgnoreCase("on")) {
                        AutoMiner.runWhileMining = true;
                        AutoMiner.msg("Бот рухається під час копання.");
                    } else if (a[1].equalsIgnoreCase("off")) {
                        AutoMiner.runWhileMining = false;
                        AutoMiner.msg("Бот зупиняється, поки ламає блоки.");
                    } else AutoMiner.msg("/miner run on|off");
                    break;
                }
                case "fast": {
                    if (a.length < 2) { AutoMiner.msg("/miner fast on|off (зараз " + (AutoMiner.fast ? "on" : "off") + ")"); break; }
                    if (a[1].equalsIgnoreCase("on")) {
                        AutoMiner.fast = true;
                        AutoMiner.msg("Fast: без паузи між блоками + до " + AutoMiner.multi + " миттєвих блоків за тік. Увага: античіт може це помітити.");
                    } else if (a[1].equalsIgnoreCase("off")) {
                        AutoMiner.fast = false;
                        AutoMiner.msg("Fast вимкнено.");
                    } else AutoMiner.msg("/miner fast on|off");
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
                    if (a.length < 2) { AutoMiner.msg("/miner tool on|off (зараз " + (AutoMiner.autoTool ? "on" : "off") + ")"); break; }
                    if (a[1].equalsIgnoreCase("on")) {
                        AutoMiner.autoTool = true;
                        AutoMiner.msg("Автовибір найшвидшого інструмента з хотбару: увімкнено.");
                    } else if (a[1].equalsIgnoreCase("off")) {
                        AutoMiner.autoTool = false;
                        AutoMiner.msg("Автовибір інструмента вимкнено.");
                    } else AutoMiner.msg("/miner tool on|off");
                    break;
                }
                case "reset": AutoMiner.mined = 0; AutoMiner.activeTicks = 0; AutoMiner.msg("Лічильник обнулено."); break;
                case "reach": {
                    if (a.length < 2) { AutoMiner.msg("/miner reach 3-5.8 (зараз " + AutoMiner.reach + ")"); break; }
                    double d = Double.parseDouble(a[1].replace(',', '.'));
                    if (d < 3.0 || d > 5.8) { AutoMiner.msg("Дальність від 3 до 5.8 (сервер зазвичай не дозволяє більше 6)."); break; }
                    AutoMiner.reach = d;
                    AutoMiner.msg("Дальність руки: " + d);
                    break;
                }
                case "far": {
                    if (a.length < 2) { AutoMiner.msg("/miner far <блоків> (зараз " + AutoMiner.far + ")"); break; }
                    int n = Integer.parseInt(a[1]);
                    if (n < 3 || n > 500) { AutoMiner.msg("Значення від 3 до 500."); break; }
                    AutoMiner.far = n;
                    AutoMiner.msg("Якщо зсунуло далі ніж " + n + " блоків - піде на стартову точку, інакше на місце зупинки.");
                    break;
                }
                case "start": {
                    if (AutoMiner.pos1 == null || AutoMiner.pos2 == null) {
                        AutoMiner.msg("Спочатку задай /miner pos1 та /miner pos2"); break;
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
                            + " speed=" + (AutoMiner.sprint ? "sprint" : "walk") + " height=" + AutoMiner.height + " run=" + AutoMiner.runWhileMining + " fast=" + AutoMiner.fast + " multi=" + AutoMiner.multi + " tool=" + AutoMiner.autoTool + " mined=" + AutoMiner.mined + " radius=" + AutoMiner.radius + " reach=" + AutoMiner.reach + " far=" + AutoMiner.far
                            + " pos1=" + AutoMiner.pos1 + " pos2=" + AutoMiner.pos2 + " home=" + AutoMiner.home);
                    break;
                default: AutoMiner.msg(getUsage(sender));
            }
        } catch (NumberFormatException e) {
            AutoMiner.msg("Координати мають бути цілими числами.");
        }
    }
}
