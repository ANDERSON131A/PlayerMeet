package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.*;
import java.net.URI;
import java.time.ZoneId;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;

record Settings(String token,String guild,String chat,String events,String alerts,String ranks,String webhook,boolean autoWebhook,String invite,Set<String> panelAdmins,boolean toDc,boolean toMc,boolean sameAuthor,boolean name,boolean avatar,boolean adaptive,boolean history,boolean temporary,long ttl,int maxEntries,boolean daily,ZoneId zone,boolean rank,long interval,int limit,int scan,long linkTtl,boolean recoverHistory,boolean activityCodeblock,Configuration custom) {
    static final String MC="mc:chat";
    static String ep(String channel){return "dc:"+channel;}
    static Settings load(Path path,InputStream defaults)throws IOException{
        Files.createDirectories(path.getParent());
        if(!Files.exists(path)){try(defaults){Files.copy(defaults,path);}}else defaults.close();
        boolean yaml=path.getFileName().toString().endsWith(".yml");
        Properties p;
        if(yaml)p=YamlConfig.properties(YamlConfig.read(path));else{p=new Properties();try(var reader=Files.newBufferedReader(path)){p.load(reader);}}
        String token=System.getenv("ANCRAFT_DISCORD_TOKEN");if(token==null||token.isBlank())token=p.getProperty("discord.token","").strip();
        if(yaml&&p.containsKey("BotToken"))throw new IllegalArgumentException("Use PlayerMeet config.yml");
        String webhook=p.getProperty("discord.chat-webhook","").strip();
        if(!webhook.isBlank()&&!webhook.matches("https://discord\\.com/api(?:/v10)?/webhooks/[0-9]{16,22}/[A-Za-z0-9._-]+"))throw new IllegalArgumentException("Invalid webhook URL (Discord HTTPS only)");
        Set<String> admins=new HashSet<>();for(String s:p.getProperty("discord.panel-admins","").split(","))if(!s.isBlank()){if(!Wire.id(s.strip()))throw new IllegalArgumentException("Invalid admin id");admins.add(s.strip());}
        Configuration custom=readPolicies(path.resolveSibling("policies.json"));
        Settings result=new Settings(token,chan(p,"guild"),chan(p,"chat"),chan(p,"events"),chan(p,"alerts"),chan(p,"rankings"),webhook,webhook.isBlank()&&b(p,"discord.webhook.enabled",true),p.getProperty("discord.invite","").strip(),Set.copyOf(admins),
            b(p,"chat.mc-to-discord",true),b(p,"chat.discord-to-mc",true),b(p,"chat.aggregate-same-author",false),b(p,"chat.linked-name",true),b(p,"chat.linked-avatar",true),
            b(p,"events.adaptive",true),b(p,"events.history",true),b(p,"events.temporary-death",true),n(p,"events.ttl-seconds",60,1,86400)*1000L,n(p,"events.max-entries",15,1,100),b(p,"events.rollover-daily",false),ZoneId.of(p.getProperty("events.timezone","Asia/Taipei")),
            b(p,"rank.enabled",true),n(p,"rank.refresh-seconds",60,10,86400)*1000L,n(p,"rank.limit",10,1,100),n(p,"rank.scan-per-tick",50,1,200),n(p,"identity.link-seconds",300,30,900)*1000L,b(p,"chat.recover-history",true),b(p,"events.codeblock",yaml),custom);
        if(!yaml||!result.chat.isEmpty())result.validateCustom(custom);return result;
    }
    private static String chan(Properties p,String key){String s=p.getProperty("discord."+key,"").strip();if(!s.isEmpty()&&!Wire.id(s))throw new IllegalArgumentException("Invalid discord."+key);return s;}
    private static boolean b(Properties p,String k,boolean def){String v=p.getProperty(k,Boolean.toString(def));if(!v.equalsIgnoreCase("true")&&!v.equalsIgnoreCase("false"))throw new IllegalArgumentException("Invalid boolean "+k);return Boolean.parseBoolean(v);}
    private static int n(Properties p,String k,int def,int min,int max){int v=Integer.parseInt(p.getProperty(k,Integer.toString(def)));if(v<min||v>max)throw new IllegalArgumentException("Invalid range "+k);return v;}
    Settings resolved(String server,String channel){
        Settings next=new Settings(token,server,channel,events,alerts,rank&&ranks.isBlank()?channel:ranks,webhook,autoWebhook,invite,panelAdmins,toDc,toMc,sameAuthor,name,avatar,adaptive,history,temporary,ttl,maxEntries,daily,zone,rank,interval,limit,scan,linkTtl,recoverHistory,activityCodeblock,custom);
        next.validateCustom(custom);return next;
    }
    @Override public String toString(){return "Settings[redacted]";}
    boolean ready(){return !token.isBlank()&&!guild.isBlank()&&!chat.isBlank();}
    Set<String> endpoints(){var set=new HashSet<String>();for(String c:List.of(chat,events,alerts,ranks))if(!c.isEmpty())set.add(ep(c));return set;}
    private static Configuration readPolicies(Path policy)throws IOException{
        Path yaml=policy.resolveSibling("policies.yml");
        if(Files.exists(yaml)&&Files.exists(policy))throw new IllegalArgumentException("Use only one policy file");
        if(Files.exists(yaml))return one.ancraft.bridge.core.ConfigLoader.load(Wire.json(YamlConfig.read(yaml)));
        if(Files.notExists(policy))return null;
        if(Files.size(policy)>1024*1024)throw new IllegalArgumentException("policies.json too large");
        return one.ancraft.bridge.core.ConfigLoader.load(Files.readString(policy));
    }
    Configuration reloadPolicies(Path policy)throws IOException{Configuration next=readPolicies(policy);validateCustom(next);return configuration(next);}
    private void validateCustom(Configuration custom){
        if(custom==null)return;
        if(custom.rules().size()>128||custom.panels().size()>16)throw new IllegalArgumentException("Too many policies");
        Set<String> keys=new HashSet<>(endpoints());keys.add(MC);
        Set<String> kinds=Set.of("chat.received","actor.death","actor.achievement","actor.joined","actor.left","actor.diamond");
        Set<String> ids=new HashSet<>();
        for(Rule r:custom.rules()){
            if(!r.id().matches("[A-Za-z0-9_-]{1,64}")||!ids.add(r.id())||!keys.contains(r.source())||!keys.contains(r.destination())||!kinds.containsAll(r.kinds())||r.maxEntries()>100||r.ttl()>86400000L||r.debounce()>60000L||!Set.of(Format.PLAIN,Format.CODEBLOCK).contains(r.format()))throw new IllegalArgumentException("Invalid custom route");
            if(r.source().equals(MC)){if(r.destination().equals(MC))throw new IllegalArgumentException("Invalid route");}
            else if(chat.isBlank()||!r.source().equals(ep(chat))||!r.destination().equals(MC)||!toMc||!r.kinds().equals(Set.of("chat.received"))||r.mode()!=Mode.CREATE||r.ttl()!=0)throw new IllegalArgumentException("Unsupported inbound route");
        }
        for(Panel p:custom.panels())if(!rank||!p.id().matches("[A-Za-z0-9_-]{1,64}")||!p.command().matches("[a-z0-9_-]{1,32}")||p.command().equals("link")||!(Set.of("economy","online").contains(p.provider())||p.provider().matches("custom\\.[a-z0-9_.-]{1,48}"))||!endpoints().contains(p.destination())||p.interval()<10000||p.limit()>100||!Set.of(Format.PLAIN,Format.CODEBLOCK).contains(p.format()))throw new IllegalArgumentException("Invalid custom panel");
    }
    Configuration configuration(){return configuration(custom);}
    private Configuration configuration(Configuration custom){
        if(custom!=null)return custom;
        var rules=new ArrayList<Rule>();var panels=new ArrayList<Panel>();
        if(toDc&&!chat.isBlank()){
            Rule r=Rule.of("mc-chat",MC,ep(chat),Set.of("chat.received"),sameAuthor?Mode.APPEND_ADAPTIVE:Mode.CREATE);
            rules.add(new Rule(r.id(),r.source(),r.destination(),r.kinds(),r.mode(),Format.PLAIN,true,"chat",0,maxEntries,0,0,Overflow.ROLLOVER,Missing.STOP,false,zone,
                name?r.namePriority():List.of("origin.label"),avatar?r.avatarPriority():List.of("origin.avatar")));
        }
        if(toMc&&!chat.isBlank())rules.add(Rule.of("dc-chat",ep(chat),MC,Set.of("chat.received"),Mode.CREATE));
        Set<String> kinds=Set.of("actor.death","actor.achievement");
        if(adaptive&&!chat.isBlank())rules.add(Rule.of("presence",MC,ep(chat),Set.of("actor.joined","actor.left","actor.diamond"),Mode.APPEND_FIXED).options(Format.RICH,0,maxEntries,0,0,Overflow.ROLLING_WINDOW,Missing.RECREATE,false,zone));
        if(adaptive&&!chat.isBlank())rules.add(Rule.of("activity",MC,ep(chat),kinds,Mode.APPEND_ADAPTIVE).options(activityCodeblock?Format.CODEBLOCK:Format.PLAIN,0,maxEntries,0,0,Overflow.ROLLOVER,Missing.STOP,false,zone));
        if(history&&!events.isBlank())rules.add(Rule.of("history",MC,ep(events),Set.of("actor.death","actor.achievement"),Mode.APPEND_FIXED).options(Format.CODEBLOCK,0,maxEntries,0,0,Overflow.ROLLING_WINDOW,Missing.RECREATE,daily,zone));
        if(temporary&&!alerts.isBlank())rules.add(Rule.of("death-alert",MC,ep(alerts),Set.of("actor.death"),Mode.CREATE).options(Format.PLAIN,ttl,maxEntries,0,0,Overflow.ROLLOVER,Missing.STOP,false,zone));
        if(rank&&!ranks.isBlank())panels.add(new Panel("wealth","topmoney","economy",ep(ranks),interval,limit,Format.CODEBLOCK,Missing.STOP));
        return new Configuration(rules,panels);
    }
}
