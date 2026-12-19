package one.ancraft.bridge.paper;

import java.nio.file.*;
import java.util.*;
import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;

/** Launch seed and verify in separate JVMs, using only synthetic files under a temporary directory. */
public final class UpgradeSmoke {
    private static final List<String> DATA=List.of("config.yml","messages.yml","account-links.properties","history.cursor","runtime-state.bin");
    private static void copy(Path source,Path dest)throws Exception{
        for(String name:DATA)Files.copy(source.resolve(name),dest.resolve(name));
    }
    public static void main(String[] args)throws Exception{
        Path path=Path.of(args[1]);
        try(var w=new DebugWorld()){
            w.fresh();
            if(args[0].equals("seed")){
                w.yaml("discord:\n  token: fixture-token\n  chat: '"+CHAT+"'\n");
                w.templates("chat:\n  discord-prefix: \"[DC] \"\n  discord-name: \"{name}: \"\n");
                w.enable();w.await(()->w.status().startsWith("ready"));
                w.command("alice","link");
                String command=w.paper.alice.last();
                var match=java.util.regex.Pattern.compile("(?:code:|/link )([A-Z0-9]{5,8})").matcher(command);
                assert match.find();
                assert w.interaction("link",USER,match.group(1)).equals("Account linked.");
                w.disconnect();w.chat("alice","waiting-before-restart",false);w.disable();
                copy(w.data(),path);
                System.out.println("PASS U1 previous JVM persisted account, history cursor and pending chat");return;
            }
            if(args[0].equals("rollback")){
                // Restore only the original offline backup, in a separate mock destination.
                copy(path,w.data());
                for(String name:DATA)assert Files.mismatch(w.data().resolve(name),path.resolve(name))==-1:name;
                w.discord.hookExists=true;
                w.enable();w.await(()->w.status().startsWith("ready"));w.flush();
                assert w.messages("chat").stream().filter(m->str(m,"content").equals("waiting-before-restart")).count()==1;
                w.chat("alice","after-rollback",false);
                var restored=w.messages("chat").getLast();
                assert str(restored,"content").equals("after-rollback");
                assert str(obj(restored.get("author")),"username").equals("小明");
                w.disable();w.enable();w.flush();
                assert w.messages("chat").stream().filter(m->str(m,"content").equals("waiting-before-restart")).count()==1;
                System.out.println("PASS U5 original JAR + matched backup, linked identity, pending replay once in fresh mock, second restart");
                return;
            }
            copy(path,w.data());w.discord.hookExists=true;w.discord.staleLink();w.discord.foreignCommand("foreign");
            w.enable();w.await(()->w.status().startsWith("ready"));w.flush();
            assert w.discord.hookCreates==0&&w.discord.stringCode()&&w.discord.commandNames().contains("foreign");
            assert w.messages("chat").stream().filter(m->str(m,"content").equals("waiting-before-restart")).count()==1;
            System.out.println("PASS U2 pending sent once, webhook reused, stale link schema repaired, foreign command preserved");
            w.command("alice","unlink typo");assert w.paper.alice.last().contains("用法");
            w.chat("alice","hi",false);
            var m=w.messages("chat").getLast();
            assert WEBHOOK.equals(str(m,"webhook_id"))&&str(obj(m.get("author")),"username").equals("小明");
            var human=new LinkedHashMap<>(w.discord.human("hello",true));
            human.put("member",map("nick","群內暱稱"));w.replay(human);
            assert w.paper.alice.last().equals("丨 群內暱稱 丨↣ hello [house.png]"):w.paper.alice.last();
            var mention=new LinkedHashMap<>(w.discord.human("hi <@"+USER+">",false));
            mention.put("author",user(OTHER,"朋友"));mention.remove("member");
            mention.put("mentions",List.of(user(USER,"global")));
            w.replay(mention);
            assert w.paper.alice.last().contains("@群內暱稱"):w.paper.alice.last();
            w.chat("alice","after-mention",false);
            assert str(obj(w.messages("chat").getLast().get("author")),"username").equals("群內暱稱");
            var clear=new LinkedHashMap<>(w.discord.human("reset",false));
            var fields=new HashMap<String,Object>();fields.put("nick",null);fields.put("avatar",null);
            clear.put("member",fields);w.replay(clear);
            assert w.paper.alice.last().equals("丨 小明 丨↣ reset"):w.paper.alice.last();
            System.out.println("PASS U3 preserved link, nickname precedence, upgraded old layout, retained attachment");
            String original=Files.readString(path.resolve("config.yml"));
            w.yaml(original+"  alerts: '"+ALERTS+"'\n");w.command("alice","reload");
            assert w.paper.alice.last().contains("勿刪除"):w.paper.alice.last();
            w.yaml(original);w.command("alice","reload");assert w.paper.alice.last().contains("已重載");
            w.disable();w.enable();w.await(()->w.status().startsWith("ready"));w.flush();
            assert w.messages("chat").stream().filter(x->str(x,"content").equals("waiting-before-restart")).count()==1;
            for(String name:DATA.subList(0,3))assert Files.mismatch(w.data().resolve(name),path.resolve(name))==-1;
            System.out.println("PASS U4 scope change safely refused, settings restored, second restart without duplicates or overwrites");
            System.out.println("RESULT: 4 upgrade groups passed");
        }
    }
}
