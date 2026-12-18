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
    private static boolean ours(Map<String,Object> m,String owner,String channel){
        return str(m,"name").equals("PlayerMeet")&&str(m,"type").equals("1")&&str(m,"channel_id").equals(channel)
            &&str(obj(m.get("user")),"id").equals(owner);
    }
    static String webhook(DiscordRest rest,String owner,String channel)throws Exception{
        String endpoint="channels/"+channel+"/webhooks";
        var list=rest.get(endpoint);
        if(list.code()!=200||!(list.body() instanceof List<?>))throw new IOException("Cannot list webhooks");
        var found=arr(list.body()).stream().map(Wire::obj).filter(m->ours(m,owner,channel)).toList();
        if(found.size()>1)throw new IOException("Ambiguous PlayerMeet webhooks");
        Map<String,Object> selected;
        if(found.isEmpty()){
            var created=rest.request("POST",endpoint,map("name","PlayerMeet"),true);
            if(created.code()/100!=2)throw new IOException("Cannot create webhook");
            selected=created.object();
        }else selected=found.getFirst();
        String wid=str(selected,"id"),token=str(selected,"token");
        if(!ours(selected,owner,channel)||!id(wid)||!token.matches("[A-Za-z0-9._-]+"))throw new IOException("Unexpected webhook owner or token");
        return "webhooks/"+wid+"/"+token;
    }
}
