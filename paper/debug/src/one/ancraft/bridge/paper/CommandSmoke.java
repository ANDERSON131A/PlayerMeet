package one.ancraft.bridge.paper;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.command.*;
import net.kyori.adventure.text.format.TextColor;
import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;

/** Only dispatch labels declared by the candidate JAR. Global /help belongs to the server. */
public final class CommandSmoke {
    private final DebugWorld w;
    private final Set<String> labels=new LinkedHashSet<>();
    private final Command command=new Command(){};
    private final List<String> output=new ArrayList<>();
    private final CommandSender console=new CommandSender(){
        public void sendMessage(String text){output.add(text);}
        public boolean hasPermission(String node){return true;}
    };
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    private List<String> ids(String channel){
        return w.messages(channel).stream().map(message->str(message,"id")).toList();
    }
    private CommandSmoke(DebugWorld world)throws Exception{
        w=world;
        try(var in=Objects.requireNonNull(getClass().getResourceAsStream("/plugin.yml"))){
            var manifest=YamlConfig.parse(new String(in.readAllBytes(),StandardCharsets.UTF_8));
            check(str(manifest,"main").equals(w.entry().getClass().getName()),"entrypoint");
            var commands=obj(manifest.get("commands"));
            check(!commands.containsKey("help"),"must not override global help");
            var spec=obj(commands.get("bridge"));
            check(!str(spec,"description").isBlank()&&str(spec,"usage").contains("help"),"global help metadata");
            labels.add("bridge");arr(spec.get("aliases")).forEach(a->labels.add(a.toString()));
            check(labels.equals(Set.of("bridge","playermeet","discord")),"aliases");
            check(obj(obj(manifest.get("permissions")).get("ancraftbridge.admin")).get("default").equals("op"),"admin default");
            System.out.println("PASS CLI01 packaged command metadata "+labels+" • "+spec.get("usage"));
        }
    }
    private String[] split(String line,boolean tab){
        String[] parts=(tab?line:line.strip()).substring(1).split(" +",-1);
        check(labels.contains(parts[0].toLowerCase(Locale.ROOT)),"unregistered "+parts[0]);return parts;
    }
    private String run(String who,String line,String expected)throws Exception{
        String[] p=split(line,false);
        var player=who.equals("console")?null:w.paper.player(who);
        if(player!=null)player.clear();output.clear();
        check(w.entry().onCommand(player==null?console:player,command,p[0],Arrays.copyOfRange(p,1,p.length)),line);
        if(!expected.equals("正在確認"))w.flush();
        String reply=player==null?String.join(" ",output):player.last();
        System.out.println(who+" > "+line+" => "+reply.replace("\n"," | "));
        check(reply.contains(expected),line+" expected "+expected);
        return reply;
    }
    private List<String> tab(String who,String line){
        var p=split(line,true);
        var result=w.entry().onTabComplete(w.paper.player(who),command,p[0],Arrays.copyOfRange(p,1,p.length));
        System.out.println(who+" > "+line+"<TAB> => "+result);return result;
    }
    private static void checkMenu(PaperFixture.SimPlayer player,String label,boolean admin){
        String title=admin?"管理工具":"跨服聊天";
        String first="/"+label+(admin?" status":" link");
        check(player.last().startsWith("丨 PlayerMeet 丨↣ "+title+"\n囗 "+first+" 丨↣ "),"ANCRAFT heading and command layout");
        var parts=player.messages.getLast().fixtureSegments();
        check(parts.stream().anyMatch(p->p.text().equals("PlayerMeet")&&TextColor.color(0x6283a0).equals(p.color())),"brand RGB");
        check(parts.stream().anyMatch(p->p.text().equals(first)&&TextColor.color(0x0071bc).equals(p.color())
            &&p.click()!=null&&p.click().fixtureAction().equals("suggest_command")&&p.click().fixtureValue().equals(first+" ")&&p.hover()!=null),"command RGB and action");
        check(parts.stream().anyMatch(p->p.text().equals(" 丨↣ ")&&TextColor.color(0xffffff).equals(p.color())&&p.click()==null),"white separator");
        String warning="/"+label+(admin?" abandon":" unlink");
        check(parts.stream().anyMatch(p->p.text().equals(warning)&&TextColor.color(0xed1e79).equals(p.color())),"destructive command RGB");
    }
    public static void main(String[] args)throws Exception{
        check(System.getenv("ANCRAFT_DISCORD_TOKEN")==null,"unset token before running");
        try(var w=new DebugWorld()){
            w.fresh();w.enable();var cli=new CommandSmoke(w);
            for(String label:cli.labels){
                String menu=cli.run("bob","/"+label,"/"+label+" link");
                check(!menu.contains("reload"),"admin controls leaked");
                checkMenu(w.paper.bob,label,false);
                cli.run("bob","/"+label+" help","按 Tab");
                cli.run("alice","/"+label+" help admin","/"+label+" reload");
                checkMenu(w.paper.alice,label,true);
            }
            cli.run("console","/playermeet","管理工具");
            cli.run("bob","/discord ?","跨服聊天");
            cli.run("bob","/bridge missing","未知指令");
            cli.run("bob","/playermeet reload","沒有權限");
            cli.run("alice","/playermeet reload extra","用法");
            cli.run("console","/bridge reload","discord.token");
            check(w.scheduled()==0,"unconfigured scheduled tasks");
            System.out.println("PASS CLI02 fresh install, root, help, aliases, console, missing token, permissions and invalid input");
            check(cli.tab("bob","/playermeet ").equals(List.of("help","link","unlink","tag","say")),"player Tab");
            check(cli.tab("bob","/discord re").isEmpty(),"permission Tab");
            for(String input:List.of("/bridge help ","/discord panel ","/playermeet re")){
                check(cli.tab("bob",input).isEmpty(),"guest saw restricted completions: "+input);
            }
            check(cli.tab("alice","/bridge rel").equals(List.of("reload")),"admin prefix");
            check(cli.tab("alice","/bridge help ").equals(List.of("admin")),"help Tab");
            System.out.println("PASS CLI03 Tab without Discord");
            w.yaml("discord:\n   token: broken\n");cli.run("console","/bridge reload","載入失敗");
            w.yaml("discord:\n  token: fixture-token\n");w.discord.multi=true;
            cli.run("alice","/playermeet reload","正在確認");
            cli.run("alice","/playermeet reload","正在確認");
            w.await(()->w.paper.alice.last().contains("初始化失敗"));
            w.discord.multi=false;cli.run("console","/bridge reload","正在確認");
            w.await(()->w.status().startsWith("ready"));w.flush();
            cli.run("alice","/discord status","ready");
            check(w.paper.plugins.listeners.size()==1&&w.discord.hookCreates==1,"one activation");
            System.out.println("PASS CLI04 bad YAML, discovery failure, retry and activation without restart");
            cli.run("bob","/discord help invalid","用法 /discord help");
            cli.run("alice","/playermeet say invalid hello","say <Discord ID>");
            cli.run("bob","/bridge tag","tag <暱稱或 ID>");
            cli.run("alice","/playermeet unlink accidental","用法 /playermeet unlink");
            cli.run("alice","/playermeet status extra","用法 /playermeet status");
            cli.run("bob","/playermeet help admin","沒有權限");
            cli.run("alice","/bridge panel stop","/bridge panel list");
            System.out.println("PASS CLI06 wrong syntax, aliases, permissions and destructive action guarded");
            int scheduled=w.scheduled();
            w.templates("command:\n  permission-denied: '禁止操作'\n");
            w.yaml("discord:\n  token: fixture-token\nevents:\n  adaptive: false\n");
            cli.run("alice","/playermeet reload","已重載");
            cli.run("bob","/bridge status","禁止操作");
            w.event("death","test");check(w.messages("chat").isEmpty(),"disabled route");
            w.templates("command:\n  permission-denied: bad\n  permission-denied: duplicate\n");
            cli.run("console","/bridge reload","載入失敗");cli.run("bob","/discord status","禁止操作");
            w.templates("command:\n  permission-denied: '第二版'\n");
            w.yaml("discord:\n  token: changed\n");cli.run("alice","/bridge reload","重啟");
            cli.run("bob","/bridge status","禁止操作");
            w.yaml("discord:\n  token: fixture-token\n");cli.run("console","/playermeet reload","已重載");
            cli.run("bob","/discord status","第二版");
            w.event("death","restored");check(w.messages("chat").size()==1,"restored route");
            check(w.paper.plugins.listeners.size()==1&&w.scheduled()==scheduled,"no duplicate tasks/listeners");
            check(cli.tab("alice","/playermeet panel refresh ").contains("wealth"),"panel Tab");
            System.out.println("PASS CLI05 live config, templates, rollback, restart notice, no duplicate listeners or timers");
        }
        try(var w=new DebugWorld()){
            String base="discord:\n  token: fixture-token\n  events: \""+EVENTS+"\"\n  alerts: \""+ALERTS+"\"\nidentity:\n  link-seconds: 300\nevents:\n  ttl-seconds: 60\n";
            w.yaml(base);w.enable();var cli=new CommandSmoke(w);
            w.event("death","agg-a");w.flush();
            check(w.messages("chat").size()==1,"activity entry posted");
            var activity=cli.ids("chat");
            var history=cli.ids("events");
            w.event("death","agg-b");w.flush();
            check(cli.ids("chat").equals(activity)&&str(w.messages("chat").getFirst(),"content").contains("agg-b"),
                "second event edits the same adaptive entry");
            var oldAlerts=cli.ids("alerts");
            check(oldAlerts.size()==2&&history.size()==1,"two individual alerts and one history entry");
            w.yaml(base.replace("ttl-seconds: 60","ttl-seconds: 5"));
            cli.run("alice","/playermeet reload","已重載");
            w.event("death","ttl");w.flush();
            var allAlerts=cli.ids("alerts");
            check(allAlerts.size()==3&&allAlerts.containsAll(oldAlerts),"reload keeps old alerts and adds a new one");
            w.advance(4999);
            check(cli.ids("alerts").equals(allAlerts),"all alerts still visible at 4999ms");
            w.advance(1);
            check(cli.ids("alerts").equals(oldAlerts),"only the reloaded 5s alert expires");
            w.advance(55000);
            check(cli.ids("alerts").isEmpty(),"original alerts expire at 60s");
            check(cli.ids("events").equals(history)&&str(w.messages("events").getFirst(),"content").contains("ttl"),
                "permanent history retains all events under the original ID");
            String updated=base.replace("link-seconds: 300","link-seconds: 30").replace("ttl-seconds: 60","ttl-seconds: 5");
            w.yaml(updated);
            cli.run("alice","/playermeet reload","已重載");
            w.command("bob","/playermeet link");
            check(w.paper.bob.last().contains("30 秒"),"hint ttl template reflects reloaded link-seconds");
            w.yaml(updated.replace(EVENTS,ALERTS));
            cli.run("alice","/playermeet reload","遷移");
            cli.run("alice","/discord status","ready");
            w.yaml(updated.replace("discord:\n","discord:\n  webhook:\n    enabled: false\n"));
            cli.run("alice","/playermeet reload","請重啟。保留原設定");
            w.yaml(updated+"chat:\n  mc-to-discord: false\n");
            cli.run("alice","/playermeet reload","請重啟。保留原設定");
            w.chat("alice","still connected",false);
            check(str(w.messages("chat").getLast(),"content").equals("still connected"),"rejected reload preserves outbound chat");
            w.yaml(updated);
            cli.run("alice","/playermeet reload","已重載");
            cli.run("alice","/discord status","ready");
            System.out.println("PASS CLI07 per-option reload matrix: adaptive aggregation, alert TTL, hint template, scope migration refusal, restart-required toggles");
        }
        System.out.println("RESULT: 7 CLI command groups passed");
    }
}
