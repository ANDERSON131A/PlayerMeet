package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Material;
import org.bukkit.event.block.BlockDropItemEvent;
import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;

public final class DebugCli {
    static void require(boolean b,String detail){if(!b)throw new AssertionError(detail);}
    static void equal(Object a,Object b,String detail){require(Objects.equals(a,b),detail+": expected "+b+", got "+a);}
    private static int passed;
    private static void pass(String text){passed++;System.out.println("PASS "+text);}
    private static String lastContent(DebugWorld w,String channel){return str(w.messages(channel).getLast(),"content");}
    static void all()throws Exception{
        passed=0;
        try(var w=new DebugWorld()){
            w.writeConfig(false);w.enable();require(w.status().contains("not configured"),"missing settings safe");equal(w.scheduled(),0,"no tasks");w.command("alice","status");require(w.paper.alice.last().contains("not configured"),"status");
            w.disable();w.writeConfig(true);w.enable();require(w.status().startsWith("ready"),"ready");equal(w.paper.plugins.listeners.size(),1,"listener");pass("P01 onEnable missing settings / configured startup and listener registration");
            w.command("bob","status");equal(w.paper.bob.last(),"你沒有權限執行這個指令","operator only");w.command("alice","status");require(w.paper.alice.last().contains("ready"),"status ready");pass("P02 command permissions and status");
            int before=w.messages("chat").size();
            w.chat("alice","hello from Minecraft",false);equal(w.messages("chat").size(),before+1,"chat relay");require(lastContent(w,"chat").contains("hello from Minecraft"),"relay text");
            w.chat("alice","CANCELLED",true);w.chat("hidden","NO_PERMISSION",false);equal(w.messages("chat").size(),before+1,"cancelled and denied not forwarded");
            w.paper.chat("alice","LOCAL_ONLY",false,false,List.of(w.paper.alice,w.paper.bob));w.flush();
            equal(w.messages("chat").size(),before+1,"P03 restricted chat must not reach Discord even if only Hidden is excluded");
            w.paper.chat("alice","SYNC_CANCELLED",false,true,w.paper.players.values());w.flush();
            equal(w.messages("chat").size(),before+1,"P03 sync cancellation");
            require(lastContent(w,"chat").contains("hello from Minecraft")&&!lastContent(w,"chat").contains("LOCAL_ONLY"),"P03 public message preserved");
            pass("P03 public chat, restricted viewers, cancellation and permission gating");
            w.event("death","Steve died");String aggregate=str(w.messages("chat").getLast(),"id");
            w.event("death","Alex fell");equal(str(w.messages("chat").getLast(),"id"),aggregate,"adaptive same id");require(lastContent(w,"chat").contains("Steve died\nAlex fell"),"aggregated");
            equal(w.messages("events").size(),1,"event fixed block");equal(w.messages("alerts").size(),2,"individual alerts");
            w.event("achievement","Kuro advancement");require(lastContent(w,"events").contains("Kuro advancement"),"achievement appended");
            w.event("join","NULL");w.event("quit","");pass("P04 death and achievement fanout plus same-message aggregation");
            int aliceBefore=w.paper.alice.messages.size(),hiddenBefore=w.paper.hidden.messages.size();
            w.incoming("看這張圖",true);
            require(w.paper.alice.messages.size()>aliceBefore,"Discord chat delivered to Paper");equal(w.paper.hidden.messages.size(),hiddenBefore,"unauthorized recipient");
            var c=w.paper.alice.messages.getLast();require(w.visible(c).contains("house.png")&&!w.visible(c).contains("https://"),"filename only");
            require(c.fixtureSegments().stream().anyMatch(s->s.click()!=null&&s.click().fixtureAction().equals("open_url")&&s.click().fixtureValue().contains("house.png")),"attachment click target");
            require(c.fixtureSegments().stream().anyMatch(s->s.click()!=null&&s.click().fixtureAction().equals("suggest_command")&&s.click().fixtureValue().contains(USER)),"mention click target");pass("P05 Discord message -> scheduled main-thread Adventure components + click/hover");
            w.event("death","Luna lava");require(!str(w.messages("chat").getLast(),"id").equals(aggregate),"human boundary");
            w.snapshot();pass("P06 human message cuts adaptive aggregation");
            w.command("alice","say "+USER+" hi from MC");require(lastContent(w,"chat").contains("<@"+USER+">"),"actual mention");
            equal(arr(obj(w.messages("chat").getLast().get("allowed_mentions")).get("users")),List.of(USER),"explicit mention allowlist");
            int mentionCount=w.messages("chat").size();w.command("alice","say "+USER+" second ping");equal(w.messages("chat").size(),mentionCount,"ping cooldown");
            w.command("alice","say "+OTHER+" unknown target");equal(w.messages("chat").size(),mentionCount,"unobserved ID rejected");pass("P07 click-suggested command, exact mention, cooldown, unknown target rejected");
            w.ownEcho();equal(w.messages("chat").size(),mentionCount,"own output no loop");pass("P08 own Gateway echo ignored");
            w.command("alice","link");String code=w.linkCode("alice");
            equal(w.interaction("link",USER,code),"Account linked.","verified pair");
            w.advance(4000);equal(w.interaction("link",USER,code),"Invalid or expired code.","single-use");
            w.chat("alice","linked message",false);require(lastContent(w,"chat").contains("[小明]"),"linked profile rendered");
            w.command("bob","link");String expired=w.linkCode("bob");w.advance(31000);equal(w.interaction("link",OTHER,expired),"Invalid or expired code.","expiry");pass("P09 two-sided link, replay rejection, expiry and linked profile");
            w.ticks(30);equal(w.interaction("topmoney",OTHER,null),"You are not authorized to create a public panel.","unauthorized command");equal(w.interaction("topmoney",USER,null),"Panel requested.","authorized command");
            require(lastContent(w,"rank").contains("Alice: 1200.0")&&lastContent(w,"rank").contains("Partial data"),"Vault snapshot");String panel=str(w.messages("rank").getLast(),"id");
            w.paper.bob.balance=3500;w.advance(60000);w.ticks(30);w.advance(60000);require(lastContent(w,"rank").contains("1. Bob: 3500.0"),"Vault re-scan rank refresh");equal(str(w.messages("rank").getLast(),"id"),panel,"same panel id");pass("P10 Vault reflection, main-thread scan, authorized slash command and refresh");
            equal(w.messages("alerts").size(),0,"TTL expired");require(w.messages("events").size()==1,"permanent record intact");pass("P11 virtual time expires alerts but preserves history");w.snapshot();
            w.disconnect();int count=w.messages("chat").size();w.chat("alice","queued offline",false);equal(w.messages("chat").size(),count,"offline held");w.reconnect();require(lastContent(w,"chat").contains("queued offline"),"reconnect delivery");pass("P12 gateway offline / reconnect drains queue");
            w.discord.rateLimit();count=w.messages("chat").size();w.chat("alice","retry 429",false);equal(w.messages("chat").size(),count,"429 held");w.advance(5000);require(lastContent(w,"chat").contains("retry 429"),"retry succeeded");pass("P13 actual HTTP 429 retry through plugin");
            w.discord.denyNext();count=w.messages("chat").size();w.chat("alice","denied HTTP",false);equal(w.messages("chat").size(),count,"403 no send");w.chat("alice","next OK",false);require(lastContent(w,"chat").contains("next OK"),"403 does not stall later work");pass("P14 HTTP 403 rejection and continued service");
            w.disable();equal(w.scheduled(),0,"tasks cancelled");w.enable();w.chat("alice","after restart",false);require(lastContent(w,"chat").contains("[小明]"),"linked pair survives restart");
            w.command("alice","unlink");w.chat("alice","unlinked",false);require(lastContent(w,"chat").contains("[Alice]"),"unlink profile fallback");pass("P15 disable cleanup, restart persisted link, unlink");
            w.disable();equal(w.scheduled(),0,"tasks stopped");w.snapshot();

        }
        try(var w=new DebugWorld()){
            w.enable();w.ticks(30);w.interaction("topmoney",USER,null);
            String panel=str(w.messages("rank").getFirst(),"id");
            String good=lastContent(w,"rank");
            require(good.contains("1. Alice: 1200.0"),"initial ranking");
            w.paper.plugins.hasVault=false;
            w.advance(60000);w.ticks(5);w.command("alice","panel refresh wealth");
            require(lastContent(w,"rank").contains("Alice: 1200.0")&&lastContent(w,"rank").contains("[Stale data]"),
                "missing Vault must retain the previous ranking and mark it stale: "+lastContent(w,"rank"));
            String stale=lastContent(w,"rank");
            w.paper.plugins.hasVault=true;w.paper.alice.balance=Double.NaN;
            w.advance(30000);w.ticks(5);w.command("alice","panel refresh wealth");
            equal(lastContent(w,"rank"),stale,"invalid balance cannot replace good data or repeat stale marker");
            w.paper.alice.balance=850;
            w.advance(60000);w.ticks(5);w.command("alice","panel refresh wealth");
            String recovered=lastContent(w,"rank");
            require(recovered.contains("1. Alice: 850.0\n2. Bob: 850.0")&&!recovered.contains("[Stale data]"),"tie ordering and recovery");
            equal(w.messages("rank").size(),1,"only one ranking");
            equal(str(w.messages("rank").getFirst(),"id"),panel,"same ranking ID after recovery");
            pass("P26 missing Vault, invalid balance, stale panel, tie ordering and same-ID recovery");
            w.paper.players.values().forEach(player->w.paper.withoutAccount.add(player.getUniqueId()));
            w.advance(60000);w.ticks(5);w.command("alice","panel refresh wealth");
            String empty=lastContent(w,"rank");
            require(empty.contains("No records")&&empty.contains("[Partial data]")&&!empty.contains("[Stale data]"),
                "successful empty scan must not be mistaken for a provider outage");
            equal(str(w.messages("rank").getFirst(),"id"),panel,"empty panel keeps ID");
            pass("P27 valid empty economy is partial, not stale");
        }
        try(var w=new DebugWorld()){
            w.writeConfig(true,true);w.enable();
            w.command("alice","link");equal(w.interaction("link",USER,w.linkCode("alice")),"Account linked.","webhook account linked");
            w.chat("alice","webhook first",false);var m=w.messages("chat").getLast();
            equal(str(m,"webhook_id"),WEBHOOK,"sent via webhook");equal(str(obj(m.get("author")),"username"),"小明","linked webhook nickname");
            require(str(obj(m.get("author")),"avatar_url").contains("guildAvatar"),"linked webhook guild avatar");
            w.chat("alice","webhook second",false);equal(w.messages("chat").size(),1,"webhook edit instead of new message");equal(str(w.messages("chat").getFirst(),"id"),str(m,"id"),"webhook same id");
            require(lastContent(w,"chat").contains("webhook first\nwebhook second"),"webhook aggregated content");
            w.snapshot();pass("P16 actual HTTP webhook auth/linked nickname+avatar/create/edit");
        }
        try(var w=new DebugWorld()){
            w.enable();w.ticks(30);w.interaction("topmoney",USER,null);
            String ranking=str(w.messages("rank").getFirst(),"id");
            w.event("death","before process restart");
            String history=str(w.messages("events").getFirst(),"id");
            equal(w.messages("alerts").size(),1,"alert before restart");
            w.disconnect();w.chat("alice","durable queued while offline",false);w.disable();
            w.advance(61000);w.enable();w.ticks(30);w.advance(61000);
            equal(w.messages("alerts").size(),0,"persisted TTL expired");
            require(w.messages("chat").stream().anyMatch(m->str(m,"content").contains("durable queued while offline")),"queued message recovered");
            w.event("achievement","after restart");
            equal(w.messages("events").size(),1,"one persistent history");equal(str(w.messages("events").getFirst(),"id"),history,"history ref");
            require(lastContent(w,"events").contains("before process restart")&&lastContent(w,"events").contains("after restart"),"history retained");
            w.paper.bob.balance=9000;w.advance(61000);w.ticks(30);w.advance(61000);
            equal(w.messages("rank").size(),1,"one persistent panel");equal(str(w.messages("rank").getFirst(),"id"),ranking,"same panel ref");
            require(lastContent(w,"rank").contains("9000.0"),"panel refresh");
            w.command("bob","queue");equal(w.paper.bob.last(),"你沒有權限執行這個指令","admin queue permission");
            w.command("alice","queue");require(w.paper.alice.last().contains("uncertain="),"queue diagnosis");
            w.command("alice","abandon op-1");require(w.paper.alice.last().contains("confirm"),"abandon confirmation required");
            w.snapshot();pass("P17 actual checkpoint file / plugin instance restart: TTL, history, queued chat, panel same id, admin recovery");
        }
        try(var w=new DebugWorld()){
            w.discord.foreignCommand("foreign");w.enable();
            w.command("bob","reload");equal(w.paper.bob.last(),"你沒有權限執行這個指令","admin reload permission");
            w.policy("{bad");w.command("alice","reload");require(w.paper.alice.last().contains("失敗"),"invalid reload rejected");
            w.chat("alice","old policy",false);require(lastContent(w,"chat").contains("old policy"),"old policy preserved");
            w.policy("""
                {"schemaVersion":1,"routes":[{"id":"chat-out","source":"mc:chat","destination":"dc:%s","kind":"chat.received","template":"[new] {message}"}],
                "panels":[{"id":"stats","command":"stats","provider":"custom.stats","destination":"dc:%s","style":"metrics","title":"Server metrics","refreshInterval":"PT10S","format":"codeblock"}]}
                """.formatted(CHAT,RANK));
            w.disconnect();w.chat("alice","offline policy",false);w.command("alice","reload");require(w.paper.alice.last().contains("暫緩"),"pending work blocks reload");
            w.reconnect();w.command("alice","reload");require(w.paper.alice.last().contains("已重載"),"valid reload");
            w.await(()->w.discord.commandNames().contains("stats")&&!w.discord.commandNames().contains("topmoney"));
            require(w.discord.commandNames().contains("foreign"),"foreign command retained");
            w.chat("alice","custom template",false);require(lastContent(w,"chat").contains("[new] custom template"),"new policy active");
            var sample=new one.ancraft.bridge.core.Model.Snapshot(List.of(new one.ancraft.bridge.core.Model.Rank("TPS",20)),true);
            require(w.publish("custom.stats",sample),"custom publish");
            equal(w.interaction("stats",USER,null),"Panel requested.","custom slash command");
            String id=str(w.messages("rank").getFirst(),"id");require(lastContent(w,"rank").contains("TPS: 20.0"),"custom metric");
            w.publish("custom.stats",new one.ancraft.bridge.core.Model.Snapshot(List.of(new one.ancraft.bridge.core.Model.Rank("TPS",19)),true));w.advance(11000);
            equal(str(w.messages("rank").getFirst(),"id"),id,"same custom panel ID");require(lastContent(w,"rank").contains("TPS: 19.0"),"custom refresh");
            w.command("alice","panel stop stats");w.publish("custom.stats",sample);w.advance(11000);require(lastContent(w,"rank").contains("TPS: 19.0"),"stopped");
            w.command("alice","panel refresh stats");require(lastContent(w,"rank").contains("TPS: 20.0"),"manual resume");
            w.command("alice","metrics");require(w.paper.alice.last().contains("REST requests="),"metrics");
            w.snapshot();pass("P18 policy rollback, offline refusal, command reconciliation, custom provider and panel controls");
        }
        try(var w=new DebugWorld()){
            w.missed("before first installation",false);w.enable();
            require(!w.paper.alice.last().contains("before first installation"),"do not replay old install history");
            w.incoming("live before disconnect",false);
            equal(w.complete("alice","小"),List.of(USER,"小明"),"tab completion observed name + ID");
            equal(w.complete("hidden","小"),List.of(),"no permission for completion");
            w.command("alice","tag 小明 hello by name");require(lastContent(w,"chat").contains("<@"+USER+">"),"resolved name tag");
            w.command("alice","tag unknown nope");require(w.paper.alice.last().contains("找不到"),"invalid name feedback");
            w.disconnect();w.missed("lost one",false);w.missed("lost two",true);w.reconnect();
            w.await(()->w.status().contains("recovered=2"));w.flush();
            require(w.paper.alice.messages.stream().anyMatch(c->w.visible(c).contains("lost one")),"recover first");
            require(w.paper.alice.messages.stream().anyMatch(c->w.visible(c).contains("lost two")&&w.visible(c).contains("house.png")),"recover second attachment");
            long count=w.paper.alice.messages.stream().filter(c->w.visible(c).contains("lost two")).count();
            w.replay(w.messages("chat").getLast());equal(w.paper.alice.messages.stream().filter(c->w.visible(c).contains("lost two")).count(),count,"gateway replay dedup");
            w.snapshot();pass("P19 startup baseline, name tag, permission gated completion, reconnect history, late Gateway dedup");
            w.disable();w.missed("while server down",false);w.enable();w.advance(31000);
            w.await(()->w.paper.alice.messages.stream().anyMatch(c->w.visible(c).contains("while server down")));
            require(w.cursor().contains(str(w.messages("chat").getLast(),"id")),"persisted cursor advanced");
            String prior=w.cursor();w.discord.historyDenied(true);w.missed("history temporarily denied",false);w.command("alice","recover-history");
            w.await(()->w.status().contains("History HTTP 403"));equal(w.cursor(),prior,"failed history read leaves cursor");
            w.chat("alice","outgoing still works",false);require(lastContent(w,"chat").contains("outgoing still works"),"outbound unaffected");
            w.discord.historyDenied(false);w.command("alice","recover-history");
            w.await(()->w.paper.alice.messages.stream().anyMatch(c->w.visible(c).contains("history temporarily denied")));
            pass("P20 persistent cursor restart, HTTP 403 isolation, manual recovery retries");
        }
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n  rankings: '"+RANK+"'\n");w.enable();
            equal(w.discord.hookCreates,1,"auto webhook creation ignoring same-name foreign hook");
            w.chat("alice","managed",false);equal(str(w.messages("chat").getLast(),"webhook_id"),WEBHOOK,"managed delivery");
            w.event("death","first death");w.event("achievement","achievement");require(lastContent(w,"chat").contains("```")&&lastContent(w,"chat").contains("first death"),"single-channel codeblock");
            w.disable();w.enable();equal(w.discord.hookCreates,1,"reuse on restart");pass("P21 token-only guild/chat discovery, webhook ownership, creation, reuse and codeblock");
            require(w.tabs("bob","").containsAll(List.of("link","unlink","help","tag","say"))&&!w.tabs("bob","").contains("reload"),"player suggestions");
            equal(w.tabs("alice","pa"),List.of("panel"),"partial root");
            equal(w.tabs("alice","panel","refresh","w"),List.of("wealth"),"panel ID");
            require(w.tabs("bob","panel","").isEmpty(),"no admin completions");
            w.command("bob","help");require(w.paper.bob.messages.getLast().fixtureSegments().stream().anyMatch(x->x.click()!=null&&x.click().fixtureValue().contains("link")),"clickable help");
            w.command("alice","help admin");require(w.paper.alice.last().contains("recover-history"),"admin help");
            pass("P22 clickable help, command permissions, root, prefix and live panel completion");
        }
        try(var w=new DebugWorld()){
            w.discord.hookDenied=true;w.yaml("discord:\n  chat: '"+CHAT+"'\n");w.enable();
            w.chat("alice","fallback",false);require(lastContent(w,"chat").contains("[Alice]")&&w.status().contains("fallback"),"no webhook permission");
            w.discord.hookDenied=false;w.advance(31000);w.chat("alice","repaired",false);
            equal(str(w.messages("chat").getLast(),"webhook_id"),WEBHOOK,"permission restored");
            pass("P23 configured chat resolves guild, permission fallback and repair");
        }
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  chat: '"+CHAT+"'\n");
            w.templates("replies:\n  r1:\n    trigger: '!ip'\n    text: '範例回覆'\n");
            w.enable();w.ticks(25);w.incoming("list",false);
            w.await(()->w.messages("chat").stream().anyMatch(m->str(m,"content").contains("Alice")));
            require(!lastContent(w,"chat").contains("Hidden"),"list respects chat permission");
            w.paper.alice.vanished=true;w.paper.bob.visible=false;w.ticks(21);
            w.incoming("list",false);
            equal(lastContent(w,"chat"),"**`〖⚠〗⫸`沒有可顯示的線上玩家**","empty public roster");
            w.paper.alice.display="§a[一般玩家]Alice";
            w.paper.alice.vanished=false;w.paper.bob.visible=true;w.ticks(21);
            w.incoming("list",false);
            equal(lastContent(w,"chat"),"**正在公開顯示的線上玩家有 〖`✔`〗⫸2/91 》**\n```\n丨✅丨《[一般玩家]Alice》丨+丨 \r\n丨✅丨《Bob》丨\n```",
                "list must restore unvanished display names and original separator");
            w.incoming("!ip",false);w.await(()->lastContent(w,"chat").equals("範例回覆"));
            pass("P24 online list permissions, visibility, vanish/unvanish counts and exact-match replies");
        }
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n");w.discord.multi=true;
            try{BotSetup.resolve(w.settings(),new DiscordRest("fixture-token",w.discord.base()));throw new AssertionError("ambiguous guild selected");}
            catch(IOException e){require(e.getMessage().contains("multi-guild"),"ambiguous guild rejection");}
            equal(w.discord.hookCreates,0,"no webhook on ambiguous guild");
            pass("P25 multi-guild discovery fails closed");
        }
        try(var w=new DebugWorld()){
            w.enable();w.discord.failAfterCreate();w.chat("alice","lost ack",false);
            var original=w.messages("chat").getFirst();
            w.chat("bob","behind uncertain",false);w.advance(5000);
            equal(w.messages("chat"),List.of(original),"lost acknowledgement must block later sends");
            w.command("alice","queue");require(w.paper.alice.last().contains("uncertain=1"),"missing uncertain operation");
            w.command("alice","retry");w.advance(5000);
            equal(w.messages("chat"),List.of(original),"reconciliation without evidence cannot resend");
            equal(w.discord.trace().stream().filter(op->op.equals("POST channels/"+CHAT+"/messages")).count(),1L,
                "nonce deduplication must not mask a blind retry");
            w.replay(original);w.command("alice","retry");w.flush();
            equal(w.messages("chat").size(),2,"nonce echo must release the next send exactly once");
            equal(w.messages("chat").getFirst(),original,"lost acknowledgement keeps its original ID");
            require(lastContent(w,"chat").contains("behind uncertain"),"FIFO after reconciliation");
            w.command("alice","queue");require(w.paper.alice.last().contains("uncertain=0"),"still blocked after proof");
            pass("P28 HTTP 503 after create, no blind resend, nonce echo recovers FIFO");
        }
        try(var w=new DebugWorld()){
            w.enable();w.discord.failAfterCreate();w.chat("alice","before restart",false);
            var original=w.messages("chat").getFirst();
            w.disable();w.enable();w.advance(60000);w.command("alice","retry");w.flush();
            w.command("alice","queue");
            var match=java.util.regex.Pattern.compile("operation=(op-[0-9]+)").matcher(w.paper.alice.last());
            require(match.find(),"unknown operation lost on restart: "+w.paper.alice.last());
            String op=match.group(1);
            w.command("bob","abandon "+op+" confirm");w.command("alice","abandon "+op);
            w.command("alice","queue");require(w.paper.alice.last().contains("uncertain=1"),"unconfirmed abandon lost pending operation");
            w.command("alice","abandon "+op+" confirm");w.chat("bob","after abandon",false);
            equal(w.messages("chat").size(),2,"abandon must not send a duplicate");
            equal(w.messages("chat").getFirst(),original,"abandon must not delete the original");
            require(lastContent(w,"chat").contains("after abandon"),"queue blocked after abandon");
            pass("P29 uncertain create survives restart, only explicit admin abandon unblocks");
        }
        try(var w=new DebugWorld()){
            w.enable();w.event("death","transient delete");
            var history=w.messages("events");var alerts=w.messages("alerts");
            equal(alerts.size(),1,"expected one temporary alert");
            w.discord.failDelete();w.advance(60000);
            equal(w.messages("alerts"),alerts,"failed delete must not lose the target");
            w.advance(5000);
            require(w.messages("alerts").isEmpty(),"failed DELETE not retried");
            equal(w.messages("events"),history,"DELETE retry changed permanent history");
            pass("P30 HTTP 503 on TTL delete, retry removes only the alert");
        }
        try(var w=new DebugWorld()){
            w.enable();w.ticks(30);w.interaction("topmoney",USER,null);
            w.discord.externalDelete(RANK,str(w.messages("rank").getFirst(),"id"));
            w.advance(60000);w.command("alice","panel list");
            require(w.paper.alice.last().contains("stopped"),"deleted panel not stopped");
            w.disable();w.enable();w.ticks(30);w.advance(120000);
            require(w.messages("rank").isEmpty(),"deleted STOP panel resurrected on restart");
            pass("P31 external panel deletion stops refresh across restart");
        }
        try(var w=new DebugWorld()){
            w.enable();
            var message=new LinkedHashMap<>(w.discord.human("",false));
            String first="https://cdn.discordapp.com/attachments/123/456/a.png?sig=fixture";
            String second="https://media.discordapp.net/attachments/123/789/b.jpg";
            message.put("attachments",List.of(map("url",first,"filename","&f%name%.png"),
                map("url","https://example.org/invalid.png","filename","invalid.png"),
                map("url",second,"filename","第二張.jpg")));
            w.replay(message);
            var line=w.paper.bob.messages.getLast();
            require(w.visible(line).endsWith("[&f%name%.png] [第二張.jpg]")&&!w.visible(line).contains("https://"),
                "attachment-only message must retain literal names and hide raw URLs");
            equal(line.fixtureSegments().stream().filter(p->p.click()!=null&&p.click().fixtureAction().equals("open_url"))
                .map(p->p.click().fixtureValue()).toList(),List.of(first,second),"attachment targets and order");
            w.chat("alice","@everyone @here <@"+USER+">",false);
            var sent=w.messages("chat").getLast();
            var allowed=obj(sent.get("allowed_mentions"));
            require(!str(sent,"content").contains("@")&&arr(allowed.get("parse")).isEmpty()&&arr(allowed.get("users")).isEmpty(),
                "literal chat must not ping users or groups");
            pass("P32 attachment-only message, multiple files, ignored foreign URL and literal mentions");
        }
        try(var w=new DebugWorld()){
            w.enable();w.event("join","丨上線丨↢丨[一般玩家]Bob丨↢");
            var first=w.messages("chat").getFirst();
            var green=obj(arr(first.get("embeds")).getFirst());
            equal(lng(green,"color"),0x00a163L,"join green");
            equal(str(obj(green.get("footer")),"text"),"囗 線上 2 人 丨 Alice、Bob","public roster");
            w.event("quit","丨離線丨↣丨Bob丨↣");
            equal(w.messages("chat").size(),1,"presence aggregation");
            var latest=w.messages("chat").getFirst();
            equal(str(latest,"id"),str(first,"id"),"same card");
            var pink=obj(arr(latest.get("embeds")).getFirst());
            equal(lng(pink,"color"),0xed1e79L,"quit pink");
            equal(str(obj(pink.get("footer")),"text"),"囗 線上 1 人 丨 Alice","departing player excluded");
            require(str(pink,"description").contains("[一般玩家]Bob丨↢\n丨離線"),"event lines retained");
            w.incoming("插話",false);w.event("join","Bob 上線");
            equal(w.messages("chat").size(),3,"human boundary");
            var archive=obj(arr(w.messages("chat").getFirst().get("embeds")).getFirst());
            equal(str(archive,"description"),str(pink,"description"),"archived description");
            require(!archive.containsKey("footer"),"old footer removed");
            w.disable();w.enable();w.event("quit","Bob 離線");
            var cards=w.messages("chat").stream().flatMap(m->arr(m.get("embeds")).stream()).map(Wire::obj).toList();
            equal(cards.stream().filter(m->m.containsKey("footer")).count(),1L,"one footer after restart");
            equal(str(obj(cards.getLast().get("footer")),"text"),"囗 線上 1 人 丨 Alice","latest footer");
            pass("P33 presence embed aggregation, visibility, human boundary and roster migration across restart");
        }
        try(var w=new DebugWorld()){
            w.paper.bob.display="Alice";
            w.enable();w.ticks(25);w.incoming("list",false);
            String expected="**正在公開顯示的線上玩家有 〖`✔`〗⫸2/91 》**\n```\n丨✅丨《Alice》丨+丨 \r\n丨✅丨《Alice》丨\n```";
            equal(lastContent(w,"chat"),expected,"packaged template and shared nickname");
            w.advance(120000);
            equal(w.messages("chat").stream().map(m->str(m,"content")).toList(),List.of("list",expected),"request and response retained");
            w.templates("list:\n  format: '線上 {count} 人　{players}'\n");
            w.command("alice","reload");w.incoming("LIST",false);
            equal(lastContent(w,"chat"),expected,"legacy default migration");
            w.templates("list:\n  format: '{count}: {players}'\n");
            w.command("alice","reload");w.incoming("list",false);
            equal(lastContent(w,"chat"),"2: Alice、Alice","custom template retained");
            pass("P34 ANCRAFT list retention, duplicate display names, legacy and custom templates");
        }
        try(var w=new DebugWorld()){
            w.enable();w.ticks(25);w.incoming("list",false);
            String plain=lastContent(w,"chat");
            w.templates("list:\n  embed: true\nreplies:\n  r1:\n    trigger: 'QQ'\n    text: '幫QQ'\n");
            w.command("alice","reload");w.incoming("list",false);
            var reply=w.messages("chat").getLast();
            var card=obj(arr(reply.get("embeds")).getFirst());
            equal(str(card,"description"),plain,"same roster template");
            equal(lng(card,"color"),0x6283a0L,"brand color");
            equal(str(reply,"content"),"","no duplicate text");
            w.incoming("QQ",false);
            equal(lastContent(w,"chat"),"幫QQ","other replies stay plain");
            w.paper.alice.vanished=true;w.paper.bob.visible=false;w.ticks(21);
            w.incoming("list",false);
            var empty=obj(arr(w.messages("chat").getLast().get("embeds")).getFirst());
            equal(str(empty,"description"),"**`〖⚠〗⫸`沒有可顯示的線上玩家**","empty card");
            w.templates("list:\n  embed: false\n");w.command("alice","reload");w.incoming("list",false);
            equal(lastContent(w,"chat"),str(empty,"description"),"restore plain on reload");
            equal(w.messages("chat").size(),10,"one reply per request");
            pass("P35 optional list embed, reload both ways, empty roster and unrelated replies");
        }
        try(var w=new DebugWorld()){
            w.enable();w.command("bob","link");
            equal(w.interaction("link",USER,w.linkCode("bob")),"Account linked.","linked player");
            w.event("join","丨上線丨↢丨[一般玩家]Bob丨↢");
            var card=w.messages("chat").getLast();
            String line="丨上線丨↢丨[一般玩家]Bob丨+丨<@"+USER+">";
            equal(str(obj(arr(card.get("embeds")).getFirst()),"description"),line,"one-line linked join");
            var allowed=obj(card.get("allowed_mentions"));
            require(allowed.containsKey("parse")&&arr(allowed.get("parse")).isEmpty()&&arr(allowed.get("users")).isEmpty(),"silent presence");
            w.incoming("list",false);
            require(lastContent(w,"chat").endsWith("《Bob》丨+丨@小明\n```"),"linked list literal nickname");
            equal(obj(w.messages("chat").getLast().get("allowed_mentions")).get("parse"),List.of(),"silent list");
            w.command("bob","unlink");w.event("quit","丨離線丨↣丨Bob丨↣");
            require(str(obj(arr(w.messages("chat").getLast().get("embeds")).getFirst()),"description").endsWith("Bob丨↣"),"unlinked departure");
            pass("P36 linked presence and list, no notification permissions, unlink");
        }
        try(var w=new DebugWorld()){
            w.enable();
            var ore=new org.bukkit.block.BlockState(Material.DEEPSLATE_DIAMOND_ORE);
            var drops=List.of(new org.bukkit.entity.Item(new org.bukkit.inventory.ItemStack(Material.DIAMOND,3)));
            w.paper.plugins.fire(new BlockDropItemEvent(w.paper.bob,ore,drops,true));
            w.paper.plugins.fire(new BlockDropItemEvent(w.paper.hidden,ore,drops,false));
            w.paper.plugins.fire(new BlockDropItemEvent(w.paper.bob,ore,List.of(),false));
            w.flush();equal(w.messages("chat").size(),0,"cancelled, hidden or no diamonds");
            var mine=new BlockDropItemEvent(w.paper.bob,ore,drops,false);
            w.paper.plugins.fire(mine);w.flush();
            String original=str(w.messages("chat").getFirst(),"id");
            w.incoming("hello",false);
            w.paper.plugins.fire(mine);w.flush();
            equal(w.messages("chat").size(),2,"mining must stay above chat");
            var first=w.messages("chat").getFirst();
            equal(str(first,"id"),original,"same window");
            String mined=str(obj(arr(first.get("embeds")).getFirst()),"description");
            equal(mined,"丨鑽石丨↣丨Bob丨↣ 3 顆\n丨鑽石丨↣丨Bob丨↣ 3 顆","actual drops");
            w.event("join","Bob 上線");
            equal(w.messages("chat").size(),3,"join brings window forward");
            String moved=str(w.messages("chat").getLast(),"id");
            equal(str(obj(arr(w.messages("chat").getLast().get("embeds")).getFirst()),"description"),mined+"\nBob 上線","carry recent rows");
            w.event("quit","Bob 離線");w.paper.plugins.fire(mine);w.flush();
            equal(str(w.messages("chat").getLast(),"id"),moved,"tail stays put");
            w.templates("window:\n  diamond: false\n  codeblock: true\n");w.command("alice","reload");
            String before=json(w.messages("chat"));w.paper.plugins.fire(mine);w.flush();
            equal(json(w.messages("chat")),before,"disabled hook");
            w.event("join","Bob 上線");
            require(str(obj(arr(w.messages("chat").getLast().get("embeds")).getFirst()),"description").startsWith("```"),"code block");
            pass("P37 diamond window edits above chat, presence moves it, hook toggle and code block");
        }
        try(var w=new DebugWorld()){
            w.enable();
            var file=w.data().resolve("hooks.yml");
            String defaults=Files.readString(file);
            var emerald=new org.bukkit.entity.Item(new org.bukkit.inventory.ItemStack(Material.EMERALD,2));
            var drop=new BlockDropItemEvent(w.paper.bob,new org.bukkit.block.BlockState(Material.EMERALD_ORE),
                List.of(emerald,emerald),false);
            w.paper.plugins.fire(drop);w.flush();
            equal(w.messages("chat").size(),0,"extra hooks opt-in");
            String enabled=defaults.replace("enabled: false","enabled: true").replace("max-entries: 10","max-entries: 2");
            Files.writeString(file,enabled);w.command("alice","reload");
            w.paper.plugins.fire(drop);w.flush();
            var first=w.messages("chat").getFirst();
            equal(str(obj(arr(first.get("embeds")).getFirst()),"description"),"丨採集丨↣丨Bob丨↣ 綠寶石 × 4","sum drops");
            var victim=new org.bukkit.entity.LivingEntity(){
                public org.bukkit.entity.Player getKiller(){return w.paper.alice;}
                public org.bukkit.entity.EntityType getType(){return org.bukkit.entity.EntityType.WITHER;}
            };
            w.paper.plugins.fire(new org.bukkit.event.entity.EntityDeathEvent(victim,false));w.flush();
            equal(w.messages("chat").size(),1,"same activity window");
            require(str(obj(arr(w.messages("chat").getFirst().get("embeds")).getFirst()),"description").endsWith("丨討伐丨↣丨Alice丨↣ 凋零怪"),"kill label");
            var book=new org.bukkit.entity.Item(new org.bukkit.inventory.ItemStack(Material.ENCHANTED_BOOK,1));
            w.paper.plugins.fire(new org.bukkit.event.player.PlayerFishEvent(w.paper.bob,org.bukkit.event.player.PlayerFishEvent.State.CAUGHT_FISH,book,false));
            w.flush();
            equal(lastContent(w,"chat"),"```\n丨釣魚丨↣丨Bob丨↣ 附魔書 × 1\n```","second window");
            String loot=str(w.messages("chat").getLast(),"id");
            require(!w.entry().publishEvent("custom.reward",w.paper.hidden.id,"hidden",1),"hidden API");
            require(!w.entry().publishEvent("custom.unknown",w.paper.bob.id,"unknown",1),"unregistered API");
            require(w.entry().publishEvent("custom.reward",w.paper.bob.id,"{player} @everyone",2),"custom reward");
            w.flush();
            require(lastContent(w,"chat").contains("{player} ＠everyone × 2"),"literal, no ping");
            require(w.entry().publishEvent("custom.reward",w.paper.bob.id,"寶箱",1),"second reward");
            w.flush();
            equal(str(w.messages("chat").getLast(),"id"),loot,"edit loot window");
            require(!lastContent(w,"chat").contains("附魔書")&&lastContent(w,"chat").contains("寶箱"),"rolling cap");
            w.event("join","Bob 上線");
            equal(w.messages("chat").size(),3,"only activity comes forward");
            equal(str(w.messages("chat").get(1),"id"),loot,"independent window");
            pass("P38 configurable drops, boss, fishing, API, separate windows and rolling limit");
        }
        try(var w=new DebugWorld()){
            w.enable();
            Path file=w.data().resolve("hooks.yml");
            String defaults=Files.readString(file);
            for(String bad:List.of(defaults.replace("window: activity","window: missing"),
                defaults.replace("{amount}","{invalid}"),defaults.replace("DIAMOND_ORE","FAKE_ORE"))){
                Files.writeString(file,bad);w.command("alice","reload");
                require(w.paper.alice.last().contains("保留原設定"),"reject invalid hooks");
            }
            w.event("join","Bob 上線");w.incoming("hello",false);w.event("quit","Bob 離線");
            equal(w.messages("chat").size(),3,"previous bring-forward policy retained");
            Files.writeString(file,defaults.replace("[\"player-join\", \"player-quit\"]","[]"));
            w.command("alice","reload");w.incoming("again",false);w.event("join","Bob 上線");
            equal(w.messages("chat").size(),4,"bring-forward disabled");
            equal(lastContent(w,"chat"),"again","chat still latest");
            pass("P39 reject bad hooks atomically and hot-reload window movement");
        }
        try(var w=new DebugWorld()){
            w.enable();
            Path file=w.data().resolve("hooks.yml");
            Files.writeString(file,Files.readString(file).replace("batch-ticks: 0","batch-ticks: 40"));
            w.command("alice","reload");
            var ore=new org.bukkit.block.BlockState(Material.DIAMOND_ORE);
            var drops=List.of(new org.bukkit.entity.Item(new org.bukkit.inventory.ItemStack(Material.DIAMOND,2)));
            var bob=new BlockDropItemEvent(w.paper.bob,ore,drops,false);
            var alice=new BlockDropItemEvent(w.paper.alice,ore,drops,false);
            w.paper.plugins.fire(bob);w.paper.plugins.fire(alice);w.paper.plugins.fire(bob);
            w.ticks(38);equal(w.messages("chat").size(),0,"no early batch");
            w.paper.alice.vanished=true;w.ticks(2);
            equal(str(obj(arr(w.messages("chat").getFirst().get("embeds")).getFirst()),"description"),
                "丨鑽石丨↣丨Bob丨↣ 4 顆","sum per player, recheck vanish");
            w.paper.plugins.fire(bob);w.event("quit","Bob 離線");
            String rows=str(obj(arr(w.messages("chat").getLast().get("embeds")).getFirst()),"description");
            require(rows.endsWith("丨鑽石丨↣丨Bob丨↣ 2 顆\nBob 離線"),"flush before quit");
            w.ticks(45);
            equal(str(obj(arr(w.messages("chat").getLast().get("embeds")).getFirst()),"description"),rows,"no second flush");
            pass("P40 time-bounded mining totals, vanish before flush, quit order and no replay");
        }
        try(var w=new DebugWorld()){
            w.templates("list:\n  format: \"**正在公開顯示的線上玩家有 〖`✔`〗⫸{count} 》**\\n{players}\"\n");
            w.paper.alice.display="[一般玩家]POTOCO76";w.paper.bob.vanished=true;
            w.enable();w.incoming("list",false);
            String expected="**正在公開顯示的線上玩家有 〖`✔`〗⫸1/91 》**\n```\n丨✅丨《[一般玩家]POTOCO76》丨\n```";
            equal(lastContent(w,"chat"),expected,"735 template upgrade");
            org.bukkit.Bukkit.fixtureMaxPlayers=120;w.ticks(21);w.incoming("list",false);
            equal(lastContent(w,"chat"),expected.replace("1/91","1/120"),"live capacity");
            w.paper.alice.display="```"+"x".repeat(2000);w.ticks(21);w.incoming("list",false);
            require(lastContent(w,"chat").endsWith("…另 1 人\n```"),"keep closing fence on overflow");
            pass("P41 735 list template, live server capacity, complete fenced rows");
        }finally{org.bukkit.Bukkit.fixtureMaxPlayers=91;}
        System.out.println("RESULT: "+passed+" Paper fixture integration groups passed");

    }
    private static final List<String> COMMANDS=List.of(
        "BridgePlugin.onEnable","BridgePlugin.onDisable","BridgePlugin.chat <player> <text>","BridgePlugin.chatCancelled <player> <text>",
        "BridgePlugin.join <text>","BridgePlugin.quit <text>","BridgePlugin.death <text>","BridgePlugin.advancement <text>",
        "BridgePlugin.onCommand <player> <subcommand>","Gateway.MESSAGE_CREATE <text>","Gateway.ATTACHMENT <text>",
        "Gateway.INTERACTION_LINK <player>","Gateway.INTERACTION_TOPMONEY","Gateway.disconnect","Gateway.reconnect","Gateway.MISSED <text>","BridgePlugin.complete <player> <prefix>",
        "VaultSnapshot.tick <ticks>","Clock.advance <milliseconds>","MockDiscord.rateLimit","MockDiscord.forbid","snapshot","trace");
    private static void list(){COMMANDS.forEach(System.out::println);}
    private static void call(DebugWorld w,String line)throws Exception{
        String[] split=line.strip().split(" ",3);String method=split[0],first=split.length>1?split[1]:"",rest=split.length>2?split[2]:"";
        String tail=line.strip().length()>method.length()?line.strip().substring(method.length()+1):"";
        switch(method){
            case "BridgePlugin.onEnable"->w.enable();case "BridgePlugin.onDisable"->w.disable();
            case "BridgePlugin.chat"->w.chat(first,rest,false);case "BridgePlugin.chatCancelled"->w.chat(first,rest,true);
            case "BridgePlugin.join"->w.event("join",tail);case "BridgePlugin.quit"->w.event("quit",tail);case "BridgePlugin.death"->w.event("death",tail);case "BridgePlugin.advancement"->w.event("achievement",tail);
            case "BridgePlugin.onCommand"->w.command(first,rest);
            case "Gateway.MESSAGE_CREATE"->w.incoming(tail,false);case "Gateway.ATTACHMENT"->w.incoming(tail,true);
            case "Gateway.INTERACTION_LINK"->System.out.println(w.interaction("link",USER,w.linkCode(first)));
            case "Gateway.INTERACTION_TOPMONEY"->System.out.println(w.interaction("topmoney",USER,null));
            case "Gateway.disconnect"->w.disconnect();case "Gateway.reconnect"->w.reconnect();
            case "Gateway.MISSED"->w.missed(tail,false);case "BridgePlugin.complete"->System.out.println(w.complete(first,rest));
            case "VaultSnapshot.tick"->w.ticks(Integer.parseInt(first));case "Clock.advance"->w.advance(Long.parseLong(first));
            case "MockDiscord.rateLimit"->w.discord.rateLimit();case "MockDiscord.forbid"->w.discord.denyNext();
            case "snapshot"->w.snapshot();case "trace"->w.discord.trace().forEach(System.out::println);
            default->throw new IllegalArgumentException("Unknown allowlisted command: "+method);
        }
        System.out.println("OK "+method);
    }
    public static void main(String[] args)throws Exception{
        if(args.length==0||args[0].equals("list")){list();return;}
        if(args[0].equals("selftest")){all();return;}
        if(args[0].equals("call")){
            if(args.length<2)throw new IllegalArgumentException("call requires a listed method");
            try(var w=new DebugWorld()){
                if(!args[1].equals("BridgePlugin.onEnable"))w.enable();
                call(w,String.join(" ",Arrays.copyOfRange(args,1,args.length)));w.snapshot();
            }return;
        }
        if(args[0].equals("shell")||args[0].equals("script")){
            try(var w=new DebugWorld();var reader=args[0].equals("script")?Files.newBufferedReader(Path.of(args[1])):new BufferedReader(new InputStreamReader(System.in))){
                String line;while((line=reader.readLine())!=null){
                    if(line.isBlank()||line.startsWith("#"))continue;if(line.equals("quit"))break;
                    try{call(w,line);}catch(Exception e){System.err.println("ERROR "+e.getClass().getSimpleName()+": "+e.getMessage());if(args[0].equals("script"))throw e;}
                }
            }return;
        }
        throw new IllegalArgumentException("Use list, selftest, call <method> [args], script <file>, shell");
    }
}
