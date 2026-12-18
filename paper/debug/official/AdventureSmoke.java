package one.ancraft.bridge.paper;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import static one.ancraft.bridge.core.Model.*;

/** Uses Maven's provided Paper dependencies and the official plugin JAR without test stubs. */
public final class AdventureSmoke {
    static String plain(Component c){return PlainTextComponentSerializer.plainText().serialize(c);}
    public static void main(String[] args) throws Exception {
        String uid="444444444444444444", url="https://cdn.discordapp.com/attachments/123/456/house.png";
        var parts=List.of(new Part(Kind.ACTION,"[@] ","dc:"+uid),Part.text("&f你好"),
                new Part(Kind.ATTACHMENT," [house.png]",url));
        var content=new Content("小明","","dc:"+uid,parts,Format.RICH,List.of(),false);
        var line=new ChatStyle(new Properties()).render(content,"提及","開啟 {name}");
        assert plain(line).equals("丨 小明 丨↣ &f你好 [house.png]"):plain(line);
        var name=line.children().stream().filter(c->plain(c).equals("小明")).findFirst().orElseThrow();
        assert name.color().value()==0x6283a0;
        assert ClickEvent.suggestCommand("/playermeet say "+uid+" ").equals(name.clickEvent());
        assert ClickEvent.openUrl(url).equals(line.children().getLast().clickEvent());
        assert line.children().stream().filter(c->c.clickEvent()!=null).count()==2;
        System.out.println("PASS official Adventure rendering, nickname action and attachment");
    }
}
