package one.ancraft.bridge.paper;

import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;
import net.kyori.adventure.text.format.TextColor;

public class StyleSmoke {
    public static void main(String[] args)throws Exception{
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n  chat: '"+CHAT+"'\n");
            w.enable();
            w.incoming("hi",false);
            var received=w.paper.alice.messages.getLast();
            assert w.visible(received).equals("丨 小明 丨↣ hi"):w.visible(received);
            var parts=received.fixtureSegments();
            var author=parts.stream().filter(p->p.text().equals("小明")).findFirst().orElseThrow();
            assert author.color().equals(TextColor.color(0x6283a0));
            assert author.click().fixtureValue().equals("/playermeet say "+USER+" ");
            assert parts.stream().filter(p->!p.text().isBlank()&&p!=author).allMatch(p->p.color().equals(TextColor.color(0xffffff))&&p.click()==null);
            System.out.println("PASS S1 MC "+w.visible(received)+" | author #6283A0 clickable, text #FFFFFF");
            w.paper.alice.display="[一般玩家]POTOCO76";
            Thread async=Thread.startVirtualThread(()->w.paper.chat("alice","hi",false));
            async.join();w.ticks(2);
            var sent=w.messages("chat").getLast();
            assert WEBHOOK.equals(sent.get("webhook_id"))&&str(sent,"content").equals("hi");
            var user=obj(sent.get("author"));
            assert str(user,"username").equals("[一般玩家]POTOCO76")&&str(user,"avatar_url").contains("mc-heads.net");
            assert w.discord.hookCreates==1;
            assert str(user,"avatar_url").equals("https://mc-heads.net/avatar/Alice/128"):"offline UUID fallback";
            for(String hash:java.util.List.of("a".repeat(64),"b".repeat(64))){
                w.paper.alice.skin=java.net.URI.create("http://textures.minecraft.net/texture/"+hash).toURL();
                w.chat("alice","skin",false);
                var authorSkin=obj(w.messages("chat").getLast().get("author"));
                assert str(authorSkin,"avatar_url").equals("https://mc-heads.net/avatar/"+hash+"/128"):"current skin";
            }
            w.paper.alice.skin=java.net.URI.create("https://example.org/texture/"+"a".repeat(64)).toURL();
            w.chat("alice","fallback",false);
            assert str(obj(w.messages("chat").getLast().get("author")),"avatar_url").equals("https://mc-heads.net/avatar/Alice/128");
            w.paper.alice.skin=java.net.URI.create("https://textures.minecraft.net/texture/"+"b".repeat(64)).toURL();
            System.out.println("PASS S2 Discord webhook username="+str(user,"username")+" content="+str(sent,"content")+" avatar=MC");
            w.command("alice","link");assert w.interaction("link",USER,w.linkCode("alice")).equals("Account linked.");
            w.chat("alice","hi",false);sent=w.messages("chat").getLast();user=obj(sent.get("author"));
            assert WEBHOOK.equals(sent.get("webhook_id"))&&str(user,"username").equals("小明")&&str(user,"avatar_url").contains("guildAvatar")&&str(sent,"content").equals("hi");
            System.out.println("PASS S3 Discord webhook username=小明 content=hi avatar=Discord");
            w.templates("chat:\n  discord-prefix: \"[DC] \"\n  discord-name: \"{name}: \"\n");
            w.command("alice","reload");w.incoming("&f%name%",true);
            assert w.paper.alice.last().equals("丨 小明 丨↣ &f%name% [house.png]"):w.paper.alice.last();
            System.out.println("PASS S4 previous defaults, literal user text, filename preserved");
        }
        try(var w=new DebugWorld()){
            w.legacyAuto();w.discord.onlyApplication=true;w.enable();w.chat("alice","hi",false);
            assert w.discord.hookCreates==1&&WEBHOOK.equals(w.messages("chat").getLast().get("webhook_id"));
            w.disable();w.enable();assert w.discord.hookCreates==1;
            System.out.println("PASS S5 legacy properties, application ownership, restart reuse");
        }
        try(var w=new DebugWorld()){
            w.yaml("discord:\n  token: fixture-token\n");w.discord.hookDenied=true;w.enable();
            assert w.status().contains("list HTTP 403")&&!w.status().contains("fixture-token");
            w.discord.hookDenied=false;w.command("alice","reload");
            assert w.status().contains("webhook=managed"):w.status();
            w.chat("alice","hi",false);assert WEBHOOK.equals(w.messages("chat").getLast().get("webhook_id"));
            System.out.println("PASS S6 precise list HTTP 403, reload repairs without waiting, confirmed webhook");
            int before=w.messages("chat").size();
            w.discord.hookExists=false;
            w.chat("alice","hi",false);
            w.advance(2500);
            assert w.discord.hookCreates==2&&w.messages("chat").size()==before+1;
            assert WEBHOOK.equals(w.messages("chat").getLast().get("webhook_id"));
            System.out.println("PASS S7 deleted webhook: 404, auto-create and one confirmed delivery");
        }
        System.out.println("RESULT: 7 style and webhook groups passed");
    }
}
