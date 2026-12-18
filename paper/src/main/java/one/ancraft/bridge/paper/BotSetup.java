package one.ancraft.bridge.paper;

import java.io.IOException;
import java.util.*;
import static one.ancraft.bridge.paper.Wire.*;

/** No discovery by guessing which existing conversation should be public. */
final class BotSetup {
    static Settings resolve(Settings s,DiscordRest rest)throws Exception{
        String guild=s.guild(),chat=s.chat();
        if(chat.isEmpty()){
            if(guild.isEmpty()){
                var response=rest.get("users/@me/guilds?limit=2");
                var guilds=arr(response.body());
                if(response.code()!=200||guilds.size()!=1)throw new IOException("Set discord.chat for a multi-guild bot");
                guild=str(obj(guilds.getFirst()),"id");
            }
            if(!id(guild))throw new IOException("Invalid guild");
            var response=rest.get("guilds/"+guild+"/channels");
            var candidates=arr(response.body()).stream().map(Wire::obj).filter(m->str(m,"name").equals("playermeet")&&str(m,"type").equals("0")).toList();
            if(response.code()!=200||candidates.size()!=1)throw new IOException("Set discord.chat or use one #playermeet channel");
            chat=str(candidates.getFirst(),"id");
        }
        if(!id(chat))throw new IOException("Invalid channel");
        for(String channel:new LinkedHashSet<>(List.of(chat,s.events(),s.alerts(),s.ranks()))){
            if(channel.isEmpty())continue;
            var response=rest.get("channels/"+channel);var m=response.object();
            if(response.code()!=200||!channel.equals(str(m,"id"))||!id(str(m,"guild_id"))||!str(m,"type").equals("0"))
                throw new IOException("Check text channel access");
            if(guild.isEmpty())guild=str(m,"guild_id");
            if(!guild.equals(str(m,"guild_id")))throw new IOException("Channel guild mismatch");
        }
        return s.resolved(guild,chat);
    }
    static final class HookFailure extends IOException {
        private static final long serialVersionUID=1L;
        HookFailure(String reason){super(reason);}
        HookFailure(String step,DiscordRest.Reply reply){
            super(step+" HTTP "+reply.code()+" code="+lng(reply.object(),"code")+
                (reply.code()==403?" 請檢查此頻道的管理 Webhook 權限":""));
        }
    }
    private static boolean ours(Map<String,Object> m,String owner,String channel){
        return str(m,"name").equals("PlayerMeet")&&str(m,"type").equals("1")&&str(m,"channel_id").equals(channel)
            &&(str(obj(m.get("user")),"id").equals(owner)||str(obj(m.get("user")),"id").isEmpty()&&str(m,"application_id").equals(owner));
    }
    static String webhook(DiscordRest rest,String owner,String channel)throws Exception{
        String endpoint="channels/"+channel+"/webhooks";
        var list=rest.get(endpoint);
        if(list.code()!=200||!(list.body() instanceof List<?>))throw new HookFailure("list",list);
        var found=arr(list.body()).stream().map(Wire::obj).filter(m->ours(m,owner,channel)).toList();
        if(found.size()>1)throw new HookFailure("同一 Bot 有多個 PlayerMeet Webhook，請檢查重複項目");
        Map<String,Object> selected;
        if(found.isEmpty()){
            var created=rest.request("POST",endpoint,map("name","PlayerMeet"),true);
            if(created.code()/100!=2)throw new HookFailure("create",created);
            selected=created.object();
        }else selected=found.getFirst();
        String wid=str(selected,"id"),token=str(selected,"token");
        if(!ours(selected,owner,channel)||!id(wid)||!token.matches("[A-Za-z0-9._-]+"))throw new HookFailure("Webhook 擁有者、ID 或憑證驗證失敗");
        return "webhooks/"+wid+"/"+token;
    }
}
