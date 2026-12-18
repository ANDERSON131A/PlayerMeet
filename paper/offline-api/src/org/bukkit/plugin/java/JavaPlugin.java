package org.bukkit.plugin.java;
import org.bukkit.plugin.Plugin; import org.bukkit.command.*; import java.io.*; import java.util.logging.*;
public class JavaPlugin implements Plugin {
    private static File directory; public static void fixtureDataFolder(File f){directory=f;}
    public void onEnable(){} public void onDisable(){}
    public File getDataFolder(){return directory;}
    public InputStream getResource(String n){return getClass().getClassLoader().getResourceAsStream(n);}
    public Logger getLogger(){return Logger.getLogger("PaperFixture");}
    public boolean onCommand(CommandSender s,Command c,String l,String[] a){return false;}
    public java.util.List<String> onTabComplete(CommandSender s,Command c,String l,String[] a){return java.util.List.of();}
    public boolean isEnabled(){return true;}
}
