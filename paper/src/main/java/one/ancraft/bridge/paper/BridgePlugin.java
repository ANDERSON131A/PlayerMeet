package one.ancraft.bridge.paper;

import java.util.*;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;
import io.papermc.paper.event.player.ChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import static one.ancraft.bridge.core.Model.*;

public final class BridgePlugin extends JavaPlugin implements Listener, PlayerMeetApi {
    private volatile BridgeService service;
    private volatile boolean active;
    private volatile String setup="Bridge not configured";
    private java.util.concurrent.CompletableFuture<?> discovery;
    private final java.util.function.Function<Settings,DiscordRest> restFactory;
    private Properties messages=new Properties();private String invite="";
    @FunctionalInterface interface RuntimeFactory { BridgeService create(Settings config,java.nio.file.Path root,Consumer<Content> mc,Consumer<String> logger)throws java.io.IOException; }
    private final RuntimeFactory runtimeFactory;
    public BridgePlugin(){this(BridgeService::new);}
    BridgePlugin(RuntimeFactory runtimeFactory){this(runtimeFactory,c->new DiscordRest(c.token()));}
    BridgePlugin(RuntimeFactory runtimeFactory,java.util.function.Function<Settings,DiscordRest> restFactory){this.runtimeFactory=Objects.requireNonNull(runtimeFactory);this.restFactory=restFactory;}
    private boolean discovering;
    private ChatStyle style=new ChatStyle(new Properties());
    private HookPlan hooks;
    private record BatchKey(UUID player,HookPlan.Hook hook,String material){}
    private static final class Batch {long amount;}
    private final Map<BatchKey,Batch> batches=new LinkedHashMap<>();
    private record Fileset(Settings config,Properties messages,boolean legacy,ChatStyle style){}
    private Fileset readFiles()throws java.io.IOException{
        var folder=getDataFolder().toPath();
        boolean old=java.nio.file.Files.notExists(folder.resolve("config.yml"))&&java.nio.file.Files.exists(folder.resolve("bridge.properties"));
        String name=old?"bridge.properties":"config.yml";
        Settings config=Settings.load(folder.resolve(name),Objects.requireNonNull(getResource(name)));
        for(var hook:config.hooks().hooks()){
            for(String block:hook.blocks())org.bukkit.Material.valueOf(block);
            for(String target:hook.targets()){
                if(hook.event().equals("entity-kill"))org.bukkit.entity.EntityType.valueOf(target);
                else org.bukkit.Material.valueOf(target);
            }
        }
        var file=folder.resolve("messages.yml");
        if(java.nio.file.Files.notExists(file))try(var defaults=Objects.requireNonNull(getResource("messages.yml"))){java.nio.file.Files.copy(defaults,file);}
        Properties loaded=YamlConfig.properties(YamlConfig.read(file));
        return new Fileset(config,loaded,old,new ChatStyle(loaded));
    }
    private void applyMessages(Fileset files){
        messages=files.messages();style=files.style();invite=files.config().invite();hooks=files.config().hooks();
        batches.keySet().removeIf(k->!hooks.hooks().contains(k.hook())||!hookEnabled(k.hook()));
    }
    @Override public void onEnable(){active=true;loadSettings(getLogger()::info);}
    private void loadSettings(Consumer<String> reply){
        if(discovering){reply.accept("正在確認 Discord 頻道，請稍後使用 /playermeet status");return;}
        try{
            Fileset files=readFiles();
            Settings config=files.config();
            BridgeService current=service;
            if(current!=null){
                current.reload(config,files.messages(),files.legacy(),(ok,text)->Bukkit.getScheduler().runTask(this,()->{
                    if(active&&service==current){if(ok)applyMessages(files);reply.accept(text);}
                }));
                return;
            }
            applyMessages(files);
            if(config.token().isBlank()||files.legacy()&&!config.ready()){
                setup="Bridge not configured · 請設定 "+(files.legacy()?"bridge.properties 的 Token、guild、chat":"config.yml 的 discord.token")+"，再執行 /playermeet reload";
                reply.accept(setup);return;
            }
            if(files.legacy()){activate(config);reply.accept(service==null?setup:"已載入設定，正在連線");return;}
            setup="正在確認 Discord 聊天頻道…";discovering=true;reply.accept(setup);
            discovery=java.util.concurrent.CompletableFuture.supplyAsync(()->{
                try{return BotSetup.resolve(config,restFactory.apply(config));}
                catch(Exception ex){throw new java.util.concurrent.CompletionException(ex);}
            }).whenComplete((resolved,error)->{
                if(!active)return;
                Bukkit.getScheduler().runTask(this,()->{
                    if(!active)return;
                    discovering=false;
                    if(error!=null){setup="Discord 初始化失敗，請檢查 Token、discord.chat、頻道權限後執行 /playermeet reload";reply.accept(setup);return;}
                    activate(resolved);reply.accept(service==null?setup:"已載入設定，正在連線，請用 /playermeet status 確認");
                });
            });
        }catch(Exception e){
            String error="設定載入失敗，請檢查 config.yml、messages.yml、hooks.yml 或 policies 檔";
            if(service==null)setup=error;
            reply.accept(error+(service==null?"，修正後可重新 reload":"，保留原設定"));
        }
    }
    private void activate(Settings config){
        try{
            BridgeService runtime=runtimeFactory.create(config,getDataFolder().toPath(),this::display,getLogger()::warning);
            runtime.configureChat(messages);service=runtime;
            Bukkit.getPluginManager().registerEvents(this,this);
            if(config.rank()){
                VaultSnapshot vault=new VaultSnapshot(config.scan(),runtime::economy,runtime.clock());
                Bukkit.getScheduler().runTaskTimer(this,vault::tick,20L,1L);
            }
            runtime.players(roster(null,false),Bukkit.getMaxPlayers());
            Bukkit.getScheduler().runTaskTimer(this,()->runtime.players(roster(null,false),Bukkit.getMaxPlayers()),1L,20L);
            runtime.start();getLogger().info("PlayerMeet core initialized; Discord connects asynchronously.");
        }catch(Exception e){setup="啟動失敗，請檢查資料檔、頻道範圍和寫入權限";BridgeService failed=service;service=null;if(failed!=null)failed.close();Bukkit.getScheduler().cancelTasks(this);getLogger().severe("Bridge configuration/startup error: "+e.getClass().getSimpleName()+". Verify configuration and runtime-state.bin checksum/scope/permissions; do not delete existing state. Token not logged.");}
    }
    @Override public void onDisable(){active=false;batches.clear();if(discovery!=null)discovery.cancel(true);BridgeService s=service;service=null;if(s!=null)s.close();Bukkit.getScheduler().cancelTasks(this);}
    @Override public boolean publishSnapshot(String provider,Snapshot snapshot){BridgeService s=service;return s!=null&&s.publishCustom(provider,snapshot);}
    @Override public boolean withdrawSnapshot(String provider){BridgeService s=service;return s!=null&&s.withdrawCustom(provider);}
    private static String text(Component c){return c==null?"":PlainTextComponentSerializer.plainText().serialize(c);}
    private static boolean publiclyListed(Player player){
        // EssentialsX retains a false marker after unvanishing. Any active marker takes precedence.
        return player.hasPermission("ancraftbridge.chat")&&player.isVisibleByDefault()
            &&player.getMetadata("vanished").stream().noneMatch(value->value.asBoolean());
    }
    // Read Paper's already-loaded profile on the server thread. Never fetch a skin here.
    private static String avatarKey(Player player){
        try{
            var skin=player.getPlayerProfile().getTextures().getSkin();
            if(skin!=null&&"textures.minecraft.net".equalsIgnoreCase(skin.getHost())
                &&skin.getPath().matches("/texture/[0-9a-fA-F]{32,64}")){
                return skin.getPath().substring("/texture/".length()).toLowerCase(Locale.ROOT);
            }
        }catch(IllegalArgumentException | IllegalStateException ignored){
            // A malformed profile from a skin provider must not interrupt chat.
        }
        UUID uuid=player.getUniqueId();
        String name=player.getName();
        return uuid.version()==3&&name.matches("[A-Za-z0-9_]{1,16}")?name:uuid.toString();
    }
    private static String displayName(Player player){
        String name=text(player.displayName()).replaceAll("§[0-9A-FK-ORXa-fk-orx]","").strip();
        return name.isEmpty()?player.getName():name;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void chat(ChatEvent e){
        BridgeService s=service;if(s==null)return;
        Player p=e.getPlayer();
        // Sync listeners can still restrict viewers after AsyncChatEvent. Check every online player here.
        if(!p.hasPermission("ancraftbridge.chat")||!e.viewers().containsAll(Bukkit.getOnlinePlayers()))return;
        s.chat(p.getUniqueId().toString(),displayName(p),avatarKey(p),text(e.message()),null,null);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void join(PlayerJoinEvent e){presence(e.getPlayer(),e.joinMessage(),true);}
    private void presence(Player player,Component announcement,boolean joined){
        BridgeService s=service;
        if(s==null||text(announcement).isBlank()||!publiclyListed(player))return;
        s.players(roster(player,joined),Bukkit.getMaxPlayers());
        s.event(joined?"actor.joined":"actor.left",text(announcement),player.getUniqueId());
    }
    private static List<BridgeService.Listed> roster(Player changed,boolean joined){
        // Key by account, not nickname: two players can share a display name.
        var names=new TreeMap<String,BridgeService.Listed>();
        for(Player p:Bukkit.getOnlinePlayers())if(publiclyListed(p))names.put(p.getName(),new BridgeService.Listed(p.getUniqueId(),displayName(p)));
        if(changed!=null){
            if(joined)names.put(changed.getName(),new BridgeService.Listed(changed.getUniqueId(),displayName(changed)));
            else names.remove(changed.getName());
        }
        return List.copyOf(names.values());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void drops(org.bukkit.event.block.BlockDropItemEvent e){
        if(service==null||e.getItems().isEmpty())return;
        String block=e.getBlockState().getType().name();
        if(hooks.hooks().stream().noneMatch(h->h.event().equals("block-drop")&&(h.blocks().isEmpty()||h.blocks().contains(block))))return;
        var totals=new LinkedHashMap<String,Integer>();
        for(var item:e.getItems()){
            var stack=item.getItemStack();
            totals.merge(stack.getType().name(),stack.getAmount(),Integer::sum);
        }
        totals.forEach((target,amount)->trigger(e.getPlayer(),"block-drop",target,block,amount));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void kill(org.bukkit.event.entity.EntityDeathEvent e){
        var victim=e.getEntity();
        if(victim instanceof Player p&&!publiclyListed(p))return;
        var killer=victim.getKiller();
        if(killer!=null)trigger(killer,"entity-kill",victim.getType().name(),"",1);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void fish(PlayerFishEvent e){
        if(e.getState()!=PlayerFishEvent.State.CAUGHT_FISH||!(e.getCaught() instanceof org.bukkit.entity.Item item))return;
        var stack=item.getItemStack();
        trigger(e.getPlayer(),"fishing",stack.getType().name(),"",stack.getAmount());
    }
    @Override public boolean publishEvent(String event,UUID player,String value,int amount){
        if(!Bukkit.isPrimaryThread()||event==null||!event.startsWith("custom.")||player==null
            ||value==null||value.isBlank()||value.length()>256||value.matches("(?s).*\\R.*"))return false;
        return trigger(Bukkit.getPlayer(player),event,value,"",amount);
    }
    private boolean trigger(Player player,String event,String target,String block,int amount){
        BridgeService s=service;
        if(s==null||player==null||amount<=0||!publiclyListed(player))return false;
        boolean queued=false;
        for(var hook:hooks.hooks()){
            if(!hook.matches(event,target,block))continue;
            if(!hookEnabled(hook))continue;
            if(hook.batchTicks()==0)queued|=s.hook(hook,hooks.render(hook,displayName(player),target,amount));
            else{
                var key=new BatchKey(player.getUniqueId(),hook,target);
                Batch batch=batches.get(key);
                if(batch==null){
                    if(batches.size()>=512)continue;
                    Batch fresh=new Batch();
                    batches.put(key,fresh);
                    Bukkit.getScheduler().runTaskLater(this,()->finish(key,fresh,Bukkit.getPlayer(key.player())),hook.batchTicks());
                    batch=fresh;
                }
                batch.amount+=amount;
                queued=true;
            }
        }
        return queued;
    }
    private boolean hookEnabled(HookPlan.Hook hook){
        return !hook.id().equals("diamond")||Boolean.parseBoolean(messages.getProperty("window.diamond","true"));
    }
    private void finish(BatchKey key,Batch batch,Player player){
        if(!batches.remove(key,batch)||service==null||player==null||!publiclyListed(player))return;
        service.hook(key.hook(),hooks.render(key.hook(),displayName(player),key.material(),batch.amount));
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void quit(PlayerQuitEvent e){
        Player p=e.getPlayer();
        for(var key:List.copyOf(batches.keySet()))if(key.player().equals(p.getUniqueId()))finish(key,batches.get(key),p);
        presence(p,e.quitMessage(),false);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void death(PlayerDeathEvent e){BridgeService s=service;String msg=EventText.render(e.deathMessage());if(s!=null&&!msg.isBlank())s.event("actor.death",msg);}
    @EventHandler(priority=EventPriority.MONITOR)
    public void advancement(PlayerAdvancementDoneEvent e){BridgeService s=service;String msg=EventText.render(e.message());if(s!=null&&!msg.isBlank())s.event("actor.achievement",msg);}
    private void display(Content c){
        Bukkit.getScheduler().runTask(this,()->{
            if(service==null)return;
            Component component=style.render(c,msg("chat.tag-hover","點擊暱稱標註對方"),msg("chat.attachment-hover","開啟 {name}"));
            for(Player p:Bukkit.getOnlinePlayers())if(p.hasPermission("ancraftbridge.chat"))p.sendMessage(component);
        });
    }
    private String msg(String key,String fallback){return messages.getProperty(key,fallback);}
    private static final TextColor BRAND=TextColor.color(0x6283a0), WHITE=TextColor.color(0xffffff),
        ACTION=TextColor.color(0x0071bc), POSITIVE=TextColor.color(0x00a163), WARNING=TextColor.color(0xed1e79);
    private static Component heading(String title){
        return Component.text("丨 ",WHITE).append(Component.text(title,BRAND)).append(Component.text(" 丨↣ ",WHITE));
    }
    private static Component helpRow(String command,String description,TextColor color,String draft){
        return Component.text("\n囗 ",color)
            .append(Component.text(command,color).clickEvent(ClickEvent.suggestCommand(draft))
                .hoverEvent(HoverEvent.showText(Component.text("點擊填入指令，按 Enter 確認",WHITE))))
            .append(Component.text(" 丨↣ ",WHITE)).append(Component.text(description,WHITE));
    }
    private void showLink(UUID id,String code,long seconds){
        Bukkit.getScheduler().runTask(this,()->{
            Player player=Bukkit.getPlayer(id);
            if(player==null||!player.hasPermission("ancraftbridge.link"))return;
            String command="/link "+code;
            String ttl=seconds%60==0?(seconds/60)+" 分鐘":seconds+" 秒";
            Component copy=Component.text(command,POSITIVE)
                .clickEvent(ClickEvent.copyToClipboard(command))
                .hoverEvent(HoverEvent.showText(Component.text(msg("command.link-hover","點擊複製整行指令，貼到 Discord"))));
            player.sendMessage(heading("Discord 綁定").append(copy)
                .append(Component.text(" 丨 "+msg("command.link-hint","點擊複製 丨 {ttl}內有效").replace("{ttl}",ttl),WHITE)));
        });
    }
    private Consumer<String> feedback(UUID id){return message->Bukkit.getScheduler().runTask(this,()->{Player player=Bukkit.getPlayer(id);if(player!=null)player.sendMessage(heading("PlayerMeet").append(Component.text(message,WHITE)));});}
    private static final Map<String,String> HELP=Map.ofEntries(
        Map.entry("help","顯示指令與用法"),Map.entry("link","取得 Discord 綁定碼"),
        Map.entry("unlink","解除帳號綁定"),Map.entry("tag","<暱稱> <訊息>　按 Tab 選人"),
        Map.entry("say","<Discord ID> <訊息>"),Map.entry("status","查看連線與 Webhook"),
        Map.entry("panel","list / refresh / stop　管理面板"),Map.entry("queue","檢查待送佇列"),
        Map.entry("retry","重新核對未確認操作"),Map.entry("abandon","<操作 ID> confirm　放棄操作"),
        Map.entry("reload","重載設定、文案與事件規則"),Map.entry("diagnose","診斷路由與資料來源"),
        Map.entry("metrics","顯示執行統計"),Map.entry("recover-history","補回遺漏的聊天訊息"));
    private List<String> commands(CommandSender sender){
        var names=new ArrayList<String>();names.add("help");
        if(sender instanceof Player&&sender.hasPermission("ancraftbridge.link"))names.addAll(List.of("link","unlink"));
        if(sender instanceof Player&&sender.hasPermission("ancraftbridge.chat"))names.addAll(List.of("tag","say"));
        if(sender.hasPermission("ancraftbridge.admin"))names.addAll(List.of("status","panel","diagnose","metrics","reload","recover-history","queue","retry","abandon"));
        return names;
    }
    private void help(CommandSender sender,String label,boolean admin){
        if(admin&&!sender.hasPermission("ancraftbridge.admin")){denied(sender);return;}
        Component menu=heading("PlayerMeet").append(Component.text(admin?"管理工具":"跨服聊天",WHITE));
        for(String name:commands(sender)){
            if(name.equals("help")||admin==Set.of("link","unlink","say","tag").contains(name))continue;
            String line="/"+label+" "+name;
            TextColor color=name.equals("unlink")||name.equals("abandon")?WARNING:ACTION;
            menu=menu.append(helpRow(line,HELP.get(name),color,line+" "));
        }
        if(!admin&&invite.startsWith("https://discord.gg/"))menu=menu.append(Component.text("\n囗 "+msg("command.invite","加入 Discord：{invite}").replace("{invite}",invite),POSITIVE).clickEvent(ClickEvent.openUrl(invite)));
        if(sender instanceof Player&&sender.hasPermission("ancraftbridge.admin")){
            String switchPage="/"+label+" help"+(admin?"":" admin");
            menu=menu.append(helpRow(switchPage,admin?"玩家指令":"管理工具",POSITIVE,switchPage));
        }
        if(sender instanceof Player player)player.sendMessage(menu);else sender.sendMessage(text(menu));
    }
    private void denied(CommandSender sender){sender.sendMessage(msg("command.permission-denied","權限不足"));}
    private static List<String> matches(List<String> options,String input){
        return options.stream().filter(x->x.toLowerCase(Locale.ROOT).startsWith(input.toLowerCase(Locale.ROOT))).toList();
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){
        var names=commands(sender);if(args.length<=1)return matches(names,args.length==0?"":args[0]);
        String action=args[0].toLowerCase(Locale.ROOT);if(!names.contains(action))return List.of();
        if(action.equals("help")&&args.length==2&&sender.hasPermission("ancraftbridge.admin"))return matches(List.of("admin"),args[1]);
        if(action.equals("panel")&&args.length==2)return matches(List.of("list","refresh","stop"),args[1]);
        var s=service;if(s==null)return List.of();
        if(action.equals("panel")&&args.length==3&&Set.of("refresh","stop").contains(args[1].toLowerCase(Locale.ROOT)))return matches(s.panelIds(),args[2]);
        if(args.length==2&&(action.equals("tag")||action.equals("say"))){
            var results=s.completeMention(args[1]);return action.equals("say")?results.stream().filter(Wire::id).toList():results;
        }
        return List.of();
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(args.length==0||args[0].equals("?")||args[0].equalsIgnoreCase("help")){
            if(args.length>2||args.length==2&&!args[1].equalsIgnoreCase("admin")){
                sender.sendMessage("用法 /"+label+" help"+(sender.hasPermission("ancraftbridge.admin")?" [admin]":""));return true;
            }
            help(sender,label,args.length>1?args[1].equalsIgnoreCase("admin"):!(sender instanceof Player)&&sender.hasPermission("ancraftbridge.admin"));return true;
        }
        BridgeService s=service;
        if(args[0].equalsIgnoreCase("status")){if(sender.hasPermission("ancraftbridge.admin"))sender.sendMessage(args.length!=1?"用法 /"+label+" status":s==null?setup:s.status());else denied(sender);return true;}
        if(args[0].equalsIgnoreCase("reload")){
            if(!sender.hasPermission("ancraftbridge.admin"))denied(sender);
            else if(args.length!=1)sender.sendMessage("用法 /"+label+" reload");
            else loadSettings(sender::sendMessage);
            return true;
        }
        if(!HELP.containsKey(args[0].toLowerCase(Locale.ROOT))){sender.sendMessage("未知指令。輸入 /"+label+" help 查看可用指令");return true;}
        String sub=args[0].toLowerCase(Locale.ROOT);
        if(!commands(sender).contains(sub)){denied(sender);return true;}
        if(args.length>1&&!Set.of("tag","say","abandon","panel").contains(sub)){
            sender.sendMessage("用法 /"+label+" "+sub);return true;
        }
        if(s==null){sender.sendMessage(sender.hasPermission("ancraftbridge.admin")?setup:"跨服聊天尚未就緒，請稍後再試");return true;}
        if(Set.of("queue","retry","abandon","metrics","diagnose","recover-history","panel").contains(args[0].toLowerCase(Locale.ROOT))){
            if(!sender.hasPermission("ancraftbridge.admin")){denied(sender);return true;}
            String action=args[0].toLowerCase(Locale.ROOT);
            if(action.equals("abandon")&&(args.length!=3||!args[1].matches("op-[0-9]+")||!args[2].equals("confirm"))){sender.sendMessage("/bridge abandon <op-id> confirm (inspect Discord first; never resends)");return true;}
            String operation=args.length>1?args[1]:"";
            if(action.equals("panel")){
                if(args.length==2&&args[1].equalsIgnoreCase("list"))action="panel-list";
                else if(args.length==3&&Set.of("refresh","stop").contains(args[1].toLowerCase(Locale.ROOT))){action="panel-"+args[1].toLowerCase(Locale.ROOT);operation=args[2];}
                else{sender.sendMessage("/"+label+" panel list | refresh <id> | stop <id>");return true;}
            }
            s.recovery(action,operation,message->Bukkit.getScheduler().runTask(this,()->sender.sendMessage(message)));return true;
        }
        if(!(sender instanceof Player player)){sender.sendMessage("In-game player required");return true;}
        String id=player.getUniqueId().toString();
        switch(args[0].toLowerCase(Locale.ROOT)){
            case "link"->{if(player.hasPermission("ancraftbridge.link"))s.linkCode(id,(code,ttl)->showLink(UUID.fromString(id),code,ttl),feedback(player.getUniqueId()));else denied(sender);}
            case "unlink"->{if(player.hasPermission("ancraftbridge.link"))s.unlink(id,feedback(player.getUniqueId()));else denied(sender);}
            case "say","tag"->{
                if(!player.hasPermission("ancraftbridge.chat")){denied(sender);break;}
                if(args.length<3||(args[0].equalsIgnoreCase("say")&&!Wire.id(args[1]))){sender.sendMessage("用法 /"+label+(sub.equals("say")?" say <Discord ID>":" tag <暱稱或 ID>")+" <訊息>　按 Tab 選人");break;}
                String message=String.join(" ",Arrays.copyOfRange(args,2,args.length));
                if(message.length()>500){sender.sendMessage("訊息最多 500 字元");break;}
                if(!s.chat(id,displayName(player),avatarKey(player),message,args[1],feedback(player.getUniqueId())))sender.sendMessage("Bridge busy");
            }
            default->sender.sendMessage("未知指令。輸入 /"+label+" help 查看可用指令");
        }
        return true;
    }
}
