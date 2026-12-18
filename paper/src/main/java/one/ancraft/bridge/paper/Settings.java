package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.*;
import java.net.URI;
import java.time.ZoneId;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;

record Settings(String token,String guild,String chat,String events,String alerts,String ranks,String webhook,Set<String> panelAdmins,boolean toDc,boolean toMc,boolean sameAuthor,boolean name,boolean avatar,boolean adaptive,boolean history,boolean temporary,long ttl,int maxEntries,boolean daily,ZoneId zone,boolean rank,long interval,int limit,int scan,long linkTtl) {
    static final String MC="mc:chat";
    static String ep(String channel){return "dc:"+channel;}
    static Settings load(Path path,InputStream defaults)throws IOException{
        Files.createDirectories(path.getParent());
        if(!Files.exists(path)){try(defaults){Files.copy(defaults,path);}}else defaults.close();
        Properties p=new Properties();try(var reader=Files.newBufferedReader(path)){p.load(reader);}
        String token=System.getenv("ANCRAFT_DISCORD_TOKEN");if(token==null||token.isBlank())token=p.getProperty("discord.token","").strip();
        String webhook=p.getProperty("discord.chat-webhook","").strip();
        if(!webhook.isBlank()&&!webhook.matches("https://discord\\.com/api(?:/v10)?/webhooks/[0-9]{16,22}/[A-Za-z0-9._-]+"))throw new IllegalArgumentException("Invalid webhook URL (Discord HTTPS only)");
        Set<String> admins=new HashSet<>();for(String s:p.getProperty("discord.panel-admins","").split(","))if(!s.isBlank()){if(!Wire.id(s.strip()))throw new IllegalArgumentException("Invalid admin id");admins.add(s.strip());}
        return new Settings(token,chan(p,"guild"),chan(p,"chat"),chan(p,"events"),chan(p,"alerts"),chan(p,"rankings"),webhook,Set.copyOf(admins),
            b(p,"chat.mc-to-discord",true),b(p,"chat.discord-to-mc",true),b(p,"chat.aggregate-same-author",false),b(p,"chat.linked-name",true),b(p,"chat.linked-avatar",true),
            b(p,"events.adaptive",true),b(p,"events.history",true),b(p,"events.temporary-death",true),n(p,"events.ttl-seconds",60,1,86400)*1000L,n(p,"events.max-entries",15,1,100),b(p,"events.rollover-daily",false),ZoneId.of(p.getProperty("events.timezone","Asia/Taipei")),
            b(p,"rank.enabled",true),n(p,"rank.refresh-seconds",60,10,86400)*1000L,n(p,"rank.limit",10,1,100),n(p,"rank.scan-per-tick",50,1,200),n(p,"identity.link-seconds",300,30,900)*1000L);
    }
    private static String chan(Properties p,String key){String s=p.getProperty("discord."+key,"").strip();if(!s.isEmpty()&&!Wire.id(s))throw new IllegalArgumentException("Invalid discord."+key);return s;}
    private static boolean b(Properties p,String k,boolean def){String v=p.getProperty(k,Boolean.toString(def));if(!v.equalsIgnoreCase("true")&&!v.equalsIgnoreCase("false"))throw new IllegalArgumentException("Invalid boolean "+k);return Boolean.parseBoolean(v);}
    private static int n(Properties p,String k,int def,int min,int max){int v=Integer.parseInt(p.getProperty(k,Integer.toString(def)));if(v<min||v>max)throw new IllegalArgumentException("Invalid range "+k);return v;}
    boolean ready(){return !token.isBlank()&&!guild.isBlank()&&!chat.isBlank();}
    Set<String> endpoints(){var set=new HashSet<String>();for(String c:List.of(chat,events,alerts,ranks))if(!c.isEmpty())set.add(ep(c));return set;}
    Configuration configuration(){
        var rules=new ArrayList<Rule>();var panels=new ArrayList<Panel>();
        if(toDc&&!chat.isBlank()){
            Rule r=Rule.of("mc-chat",MC,ep(chat),Set.of("chat.received"),sameAuthor?Mode.APPEND_ADAPTIVE:Mode.CREATE);
            rules.add(new Rule(r.id(),r.source(),r.destination(),r.kinds(),r.mode(),Format.PLAIN,true,"chat",0,maxEntries,0,0,Overflow.ROLLOVER,Missing.STOP,false,zone,
                name?r.namePriority():List.of("origin.label"),avatar?r.avatarPriority():List.of("origin.avatar")));
        }
        if(toMc&&!chat.isBlank())rules.add(Rule.of("dc-chat",ep(chat),MC,Set.of("chat.received"),Mode.CREATE));
        Set<String> kinds=Set.of("actor.death","actor.achievement","actor.joined","actor.left");
        if(adaptive&&!chat.isBlank())rules.add(Rule.of("activity",MC,ep(chat),kinds,Mode.APPEND_ADAPTIVE).options(Format.PLAIN,0,maxEntries,0,0,Overflow.ROLLOVER,Missing.STOP,false,zone));
        if(history&&!events.isBlank())rules.add(Rule.of("history",MC,ep(events),Set.of("actor.death","actor.achievement"),Mode.APPEND_FIXED).options(Format.CODEBLOCK,0,maxEntries,0,0,Overflow.ROLLING_WINDOW,Missing.RECREATE,daily,zone));
        if(temporary&&!alerts.isBlank())rules.add(Rule.of("death-alert",MC,ep(alerts),Set.of("actor.death"),Mode.CREATE).options(Format.PLAIN,ttl,maxEntries,0,0,Overflow.ROLLOVER,Missing.STOP,false,zone));
        if(rank&&!ranks.isBlank())panels.add(new Panel("wealth","topmoney","economy",ep(ranks),interval,limit,Format.CODEBLOCK,Missing.STOP));
        return new Configuration(rules,panels);
    }
}
