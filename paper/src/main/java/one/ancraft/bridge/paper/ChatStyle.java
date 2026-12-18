package one.ancraft.bridge.paper;

import java.util.*;
import java.util.regex.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.*;
import net.kyori.adventure.text.format.TextColor;
import static one.ancraft.bridge.core.Model.*;

/** Only server-owned layout tokens are parsed. Names, message text and filenames are literal. */
final class ChatStyle {
    private static final String DEFAULT="&f丨 &#6283A0%name% &f丨↣ &f%message%";
    private static final Pattern TOKEN=Pattern.compile("%name%|%message%|&#[a-fA-F0-9]{6}|&[fFrR]");
    private final String layout;
    ChatStyle(Properties p){
        String prefix=p.getProperty("chat.discord-prefix","[DC] ");
        String name=p.getProperty("chat.discord-name","{name}: ");
        boolean previous=prefix.equals("[DC] ")&&name.equals("{name}: ")||prefix.equals("丨 ")&&name.equals("{name} 丨↣ ");
        layout=p.getProperty("chat.discord-format",previous?DEFAULT:prefix+name.replace("{name}","%name%")+"%message%");
        if(layout.indexOf("%name%")<0||layout.indexOf("%name%")>=layout.indexOf("%message%")||
            layout.indexOf("%name%")!=layout.lastIndexOf("%name%")||layout.indexOf("%message%")!=layout.lastIndexOf("%message%"))
            throw new IllegalArgumentException("chat.discord-format");
    }
    Component render(Content content,String tagHover,String attachmentHover){
        String user=content.parts().stream().filter(p->p.kind()==Kind.ACTION&&p.target().startsWith("dc:"))
            .map(p->p.target().substring(3)).filter(Wire::id).findFirst().orElse("");
        Component line=Component.text("");
        TextColor color=TextColor.color(0xffffff);
        Matcher matcher=TOKEN.matcher(layout);int pos=0;
        while(matcher.find()){
            if(matcher.start()>pos)line=line.append(Component.text(layout.substring(pos,matcher.start()),color));
            String token=matcher.group();pos=matcher.end();
            if(token.startsWith("&"))color=TextColor.color(token.startsWith("&#")?Integer.parseInt(token.substring(2),16):0xffffff);
            else if(token.equals("%name%")){
                Component author=Component.text(content.label(),color);
                if(!user.isEmpty())author=author.clickEvent(ClickEvent.suggestCommand("/playermeet say "+user+" "))
                    .hoverEvent(HoverEvent.showText(Component.text(tagHover)));
                line=line.append(author);
            }else for(Part part:content.parts()){
                if(part.kind()==Kind.ACTION)continue;
                Component segment=Component.text(part.label(),color);
                if((part.kind()==Kind.ATTACHMENT||part.kind()==Kind.LINK)&&part.target().startsWith("https://"))
                    segment=segment.color(TextColor.color(0x6283a0)).clickEvent(ClickEvent.openUrl(part.target()))
                        .hoverEvent(HoverEvent.showText(Component.text(attachmentHover.replace("{name}",part.label()))));
                line=line.append(segment);
            }
        }
        return pos==layout.length()?line:line.append(Component.text(layout.substring(pos),color));
    }
}
