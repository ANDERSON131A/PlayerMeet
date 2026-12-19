package one.ancraft.bridge.paper;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.paper.Wire.*;

/** Called on the destination's serialized mutation lane. Only the message ID is persisted. */
final class PresenceCard {
    private static final String PREFIX="囗 線上 ";
    private final Path root;
    private final DiscordRest rest;
    private final Supplier<List<String>> players;
    private final Consumer<String> log;

    PresenceCard(Path root,DiscordRest rest,Supplier<List<String>> players,Consumer<String> log){
        this.root=root;this.rest=rest;this.players=players;this.log=log;
    }
    boolean render(Content c,Map<String,Object> body){
        if(c.format()!=Format.RICH||c.entries().isEmpty())return false;
        String last=c.entries().getLast();
        if(!last.startsWith("join:")&&!last.startsWith("quit:"))return false;
        var names=players.get();
        StringBuilder footer=new StringBuilder(PREFIX).append(names.size()).append(" 人");
        for(int i=0;i<names.size();i++){
            String name=names.get(i);
            if(footer.length()+name.length()>1980){footer.append("…另 ").append(names.size()-i).append(" 人");break;}
            footer.append(i==0?" 丨 ":"、").append(name);
        }
        String text=str(body,"content").replace("```","｀｀｀");
        body.put("content","");
        body.put("embeds",List.of(map("description","```\n"+text+"\n```",
            "color",last.startsWith("join:")?0x00a163:0xed1e79,"footer",map("text",footer.toString()))));
        return true;
    }
    private Path pointer(String channel){return root.resolve("presence-"+channel+".id");}
    void remember(String channel,String message){
        Path file=pointer(channel),temp=file.resolveSibling(file.getFileName()+".tmp");
        try{
            Files.writeString(temp,message);
            Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException e){log.accept("PlayerMeet: 無法儲存上下線訊息 ID，下次可能保留舊名單");}
    }
    Status detach(String channel,String bot){
        Path file=pointer(channel);
        if(!Files.exists(file))return Status.CONFIRMED;
        try{
            String old=Files.readString(file).strip();
            if(!id(old))return Status.CONFIRMED;
            String path="channels/"+channel+"/messages/"+old;
            var reply=rest.get(path);
            if(reply.code()==404)return Status.CONFIRMED;
            if(reply.code()!=200||bot.isEmpty())return Status.TRANSIENT;
            var message=reply.object();
            var embeds=arr(message.get("embeds"));
            if(!bot.equals(str(obj(message.get("author")),"id"))||embeds.size()!=1)return Status.CONFIRMED;
            var card=obj(embeds.getFirst());
            if(!str(obj(card.get("footer")),"text").startsWith(PREFIX))return Status.CONFIRMED;
            var archive=map("description",str(card,"description"),"color",lng(card,"color"));
            int code=rest.request("PATCH",path,map("embeds",List.of(archive)),true).code();
            if(code==404||code/100==2)return Status.CONFIRMED;
            return code==403?Status.FORBIDDEN:Status.TRANSIENT;
        }catch(InterruptedException e){Thread.currentThread().interrupt();return Status.TRANSIENT;}
        catch(IOException e){return Status.TRANSIENT;}
    }
}
