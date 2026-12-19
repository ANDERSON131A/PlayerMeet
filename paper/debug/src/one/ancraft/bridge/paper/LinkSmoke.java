package one.ancraft.bridge.paper;
import java.util.*;
import java.nio.file.*;
import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;

public final class LinkSmoke {
    static String copy(DebugWorld w,String who)throws Exception{
        w.command(who,"/playermeet link");
        var player=w.paper.player(who);
        var clicks=player.messages.getLast().fixtureSegments().stream().filter(p->p.click()!=null).toList();
        assert clicks.size()==1;
        var click=clicks.getFirst().click();
        assert click.fixtureAction().equals("copy_to_clipboard");
        String command=click.fixtureValue();
        assert command.matches("/link [A-Z0-9]{5}")&&command.equals("/link "+w.linkCode(who));
        return command;
    }
    public static void main(String[] args)throws Exception{
        assert LinkRegistry.format(0).equals("00000");
        assert LinkRegistry.format(35).equals("0000Z");
        assert LinkRegistry.format(60466175).equals("ZZZZZ");
        Path root=Files.createTempDirectory("link-test");
        try{
            var links=new LinkRegistry(root.resolve("links.properties"));
            Set<String> codes=new HashSet<>();
            for(int i=0;i<1000;i++){
                String c=links.issue("mc:"+i,0,30000);
                assert c.matches("[A-Z0-9]{5}")&&codes.add(c);
            }
            for(String c:codes)assert links.consume(c.toLowerCase(Locale.ROOT),1).isPresent();
            assert links.consume("12345678",1).isEmpty()&&links.consume("A!BCD",1).isEmpty();
            System.out.println("PASS L1 Base36 endpoints, leading zeros, 1000 distinct pending codes, lowercase, invalid input");
        }finally{Files.delete(root);}
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n");w.enable();
            String old=copy(w,"alice"),cmd=copy(w,"alice");
            assert w.paper.alice.last().contains("5 分鐘");
            assert w.interaction("link",OTHER,old.substring(6)).equals("Invalid or expired code.");
            System.out.println("PASS L2 single native copy action, exact /link XXXXX, previous code invalidated");
            int before=w.paper.bob.messages.size();
            w.incoming(cmd.toLowerCase(Locale.ROOT),false);
            assert str(w.messages("chat").getLast(),"content").equals("Account linked.");
            assert w.paper.bob.messages.size()==before;
            w.chat("alice","hi",false);
            assert str(obj(w.messages("chat").getLast().get("author")),"username").equals("小明");
            w.advance(3100);assert w.interaction("link",OTHER,cmd.substring(6)).equals("Invalid or expired code.");
            System.out.println("PASS L3 clipboard paste through MESSAGE_CREATE, identity verified, no MC echo or cross-path replay");
            w.command("alice","unlink");
            String code=copy(w,"bob").substring(6);
            w.advance(3100);
            assert w.interaction("link",USER,code.toLowerCase(Locale.ROOT)).equals("Account linked.");
            System.out.println("PASS L4 native slash option accepts lowercase");
        }
        try(var w=new DebugWorld()){
            w.enable();String cmd=copy(w,"bob");
            assert w.paper.bob.last().contains("30 秒");
            w.disconnect();w.missed(cmd,false);w.reconnect();
            String last=str(w.messages("chat").getLast(),"id");w.await(()->w.status().contains("cursor="+last+" recovered=0"));
            assert w.paper.alice.messages.isEmpty();
            assert w.interaction("link",OTHER,cmd).equals("Account linked.");
            System.out.println("PASS L5 history ignored, configured TTL, full pasted slash option");
        }
        Path risk=Files.createTempDirectory("link-risk");
        try{
            var links=new LinkRegistry(risk.resolve("links.properties"));
            for(int i=0;i<1000;i++)links.issue("mc:"+i,0,30000);
            boolean capped=false;
            try{links.issue("mc:overflow",0,30000);}catch(IllegalStateException e){capped=true;}
            assert capped:"1001st concurrent pending code must be refused";
            String a=links.issue("mc:7",0,30000),b=links.issue("mc:7",0,30000);
            assert !a.equals(b)&&links.consume(a,1).isEmpty()&&links.consume(b,1).isPresent():"re-issue must invalidate the actor's previous code without growing pending set";
            assert links.consume(null,1).isEmpty();
        }finally{Files.delete(risk);}
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n");w.enable();
            assert w.interaction("link",OTHER,"ZZZZZ").equals("Invalid or expired code.");
            assert w.interaction("link",OTHER,"YYYYY").equals("Wait before retrying.");
            w.advance(3100);
            assert w.interaction("link",OTHER,"XXXXX").equals("Invalid or expired code.");
            System.out.println("PASS L6 pending cap 1000, same-actor re-issue replaces, generic error text, 3s per-user bind throttle");
        }
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n");w.enable();
            String code=copy(w,"alice").substring(6);
            int before=w.messages("chat").size();
            int received=w.paper.bob.messages.size();
            var botAuthor=map("id","877777777777777701","channel_id",CHAT,"guild_id",GUILD,"author",map("id","877777777777777702","username","EvilBot","bot",true),"member",map(),"content","/link "+code,"mentions",List.of(),"attachments",List.of());
            var webhookAuthor=map("id","877777777777777703","channel_id",CHAT,"guild_id",GUILD,"webhook_id",WEBHOOK,"author",map("id",WEBHOOK,"username","SpoofedHook","bot",true),"member",map(),"content","/link "+code,"mentions",List.of(),"attachments",List.of());
            var foreignGuild=map("id","877777777777777704","channel_id",CHAT,"guild_id",EVENTS,"author",user("877777777777777705","Attacker"),"member",map("nick","Attacker"),"content","/link "+code,"mentions",List.of(),"attachments",List.of());
            var foreignChannel=map("id","877777777777777706","channel_id",EVENTS,"guild_id",GUILD,"author",user("877777777777777705","Attacker"),"member",map("nick","Attacker"),"content","/link "+code,"mentions",List.of(),"attachments",List.of());
            w.replay(botAuthor);w.replay(webhookAuthor);w.replay(foreignGuild);w.replay(foreignChannel);
            assert w.messages("chat").size()==before:"spoofed or out-of-scope link texts must not bind, reply or relay";
            assert w.paper.bob.messages.size()==received:"out-of-scope codes must not appear in game";
            assert w.interaction("link",USER,code).equals("Account linked."):"code must remain redeemable after spoofed attempts";
            System.out.println("PASS L7 bot, webhook, foreign guild and foreign channel authors cannot consume codes or trigger replies");
        }
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n");w.enable();
            String code=copy(w,"alice").substring(6);
            assert w.interaction("link",OTHER,code).equals("Account linked."):"code is a bearer capability: any authenticated member may redeem";
            w.chat("alice","leak check",false);
            assert str(obj(obj(w.messages("chat").getLast()).get("author")),"username").equals("小明"):"redeemer's Discord identity takes over the bound player";
            w.command("alice","unlink");
            assert w.paper.alice.last().contains("已解除綁定");
            w.chat("alice","after unlink",false);
            assert str(obj(w.messages("chat").getLast().get("author")),"username").equals("Alice"):"unlink restores MC identity";
            assert w.interaction("link",USER,code).equals("Invalid or expired code."):"unlink must not reactivate a used code";
            System.out.println("PASS L8 documented exposure: redeemed by any authenticated member, bounded by one-time use and TTL; unlink restores");
        }
        System.out.println("RESULT: 8 clipboard and link groups passed");
    }
}
