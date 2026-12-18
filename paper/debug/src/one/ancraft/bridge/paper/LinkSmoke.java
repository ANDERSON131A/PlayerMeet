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
        System.out.println("RESULT: 5 clipboard and link groups passed");
    }
}
