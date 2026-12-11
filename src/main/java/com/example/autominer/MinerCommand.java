package com.example.autominer;

import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;

public class MinerCommand extends CommandBase {
    @Override public String getName() { return "miner"; }

    @Override public String getUsage(ICommandSender s) {
        return "/miner <pos1|pos2|home> [x y z] | start | stop | status";
    }

    @Override public int getRequiredPermissionLevel() { return 0; }

    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) { return true; }

    private BlockPos parse(String[] a) {
        if (a.length >= 4) {
            return new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        }
        net.minecraft.client.entity.EntityPlayerSP p = Minecraft.getMinecraft().player;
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
                    net.minecraft.client.entity.EntityPlayerSP p = Minecraft.getMinecraft().player;
                    AutoMiner.home = (a.length >= 4) ? parse(a) : new BlockPos(p.posX, p.posY, p.posZ);
                    AutoMiner.msg("Старт (home) = " + AutoMiner.home);
                    break;
                }
                case "start": {
                    if (AutoMiner.pos1 == null || AutoMiner.pos2 == null) {
                        AutoMiner.msg("Спочатку задай /miner pos1 та /miner pos2"); break;
                    }
                    if (AutoMiner.home == null) {
                        net.minecraft.client.entity.EntityPlayerSP p = Minecraft.getMinecraft().player;
                        AutoMiner.home = new BlockPos(p.posX, p.posY, p.posZ);
                    }
                    AutoMiner.active = true;
                    AutoMiner.msg("Запущено. Старт: " + AutoMiner.home);
                    break;
                }
                case "stop": AutoMiner.stopMiner(); AutoMiner.msg("Зупинено."); break;
                case "status":
                    AutoMiner.msg("active=" + AutoMiner.active + " home=" + AutoMiner.home
                            + " pos1=" + AutoMiner.pos1 + " pos2=" + AutoMiner.pos2);
                    break;
                default: AutoMiner.msg(getUsage(sender));
            }
        } catch (NumberFormatException e) {
            AutoMiner.msg("Координати мають бути цілими числами.");
        }
    }
}
