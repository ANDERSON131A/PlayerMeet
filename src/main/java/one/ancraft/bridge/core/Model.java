package one.ancraft.bridge.core;

import java.net.URI;
import java.time.ZoneId;
import java.util.*;

public final class Model {
    private Model() {}
    public enum Mode { CREATE, APPEND_FIXED, APPEND_ADAPTIVE, REPLACE_FIXED }
    public enum Status { CONFIRMED, NOT_FOUND, FORBIDDEN, RATE_LIMITED, TRANSIENT, UNKNOWN, UNSUPPORTED }
    public enum Kind { TEXT, MENTION, LINK, ATTACHMENT, REPLY, ACTION, BREAK }
    public enum Format { PLAIN, CODEBLOCK, TABLE, RICH }
    public enum Overflow { ROLLOVER, ROLLING_WINDOW }
    public enum Missing { STOP, RECREATE }
    public enum PanelStyle { RANK, METRICS }
    public record Part(Kind kind, String label, String target) {
        public Part {
            Objects.requireNonNull(kind); Objects.requireNonNull(label); Objects.requireNonNull(target);
            if ((kind == Kind.LINK || kind == Kind.ATTACHMENT) && !target.isEmpty()) {
                URI u = URI.create(target);
                if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost()==null || u.getUserInfo()!=null)
                    throw new IllegalArgumentException("Only HTTPS attachment/link targets");
            }
        }
        public static Part text(String value) { return new Part(Kind.TEXT,value,""); }
    }
    public record Profile(String actor, String label, String avatar, String realmLabel, String realmAvatar) {
        public Profile { Objects.requireNonNull(actor); Objects.requireNonNull(label); Objects.requireNonNull(avatar); Objects.requireNonNull(realmLabel); Objects.requireNonNull(realmAvatar); }
    }
    public record Event(String id,String source,String kind,String actor,String scope,List<Part> parts,Set<String> trace,boolean own) {
        public Event {
            Objects.requireNonNull(id); Objects.requireNonNull(source); Objects.requireNonNull(kind); Objects.requireNonNull(actor); Objects.requireNonNull(scope);
            parts=List.copyOf(parts); trace=Set.copyOf(trace);
            if(id.isBlank() || source.isBlank() || kind.isBlank()) throw new IllegalArgumentException("Missing event key");
        }
        public static Event text(String id,String source,String kind,String actor,String text) {
            return new Event(id,source,kind,actor,"public",List.of(Part.text(text)),Set.of(),false);
        }
    }
    public record Content(String label,String avatar,String actor,List<Part> parts,Format format,List<String> entries,boolean stale) {
        public Content { parts=List.copyOf(parts); entries=List.copyOf(entries); Objects.requireNonNull(format); }
        public String visible() {
            String text=String.join("",parts.stream().map(Part::label).toList());
            return format==Format.CODEBLOCK ? "```\n"+text.replace("```","ˋˋˋ")+"\n```" : text;
        }
    }
    public record Capabilities(boolean edit,boolean delete,boolean inspect,boolean interactive,boolean authorOverride,int maxChars) {
        public Capabilities { if(maxChars<1) throw new IllegalArgumentException("max chars"); }
        public static Capabilities full() { return new Capabilities(true,true,true,true,true,2000); }
    }
    public record Ref(String endpoint,String id) { public Ref { Objects.requireNonNull(endpoint); Objects.requireNonNull(id); } }
    public record Message(Ref ref,Content content,String owner,long version) {}
    public record Result(Status status,Ref ref,long retryAt) {
        public static Result ok(Ref ref) { return new Result(Status.CONFIRMED,ref,0); }
        public static Result fail(Status status) { return new Result(status,null,0); }
    }
    public record Rule(String id,String source,String destination,Set<String> kinds,Mode mode,Format format,boolean enabled,String group,long ttl,int maxEntries,long maxAge,long debounce,Overflow overflow,Missing missing,boolean daily,ZoneId timezone,List<String> namePriority,List<String> avatarPriority,String template) {
        public Rule {
            kinds=Set.copyOf(kinds); namePriority=List.copyOf(namePriority); avatarPriority=List.copyOf(avatarPriority);
            Template.validate(template);
            Objects.requireNonNull(mode); Objects.requireNonNull(format); Objects.requireNonNull(overflow); Objects.requireNonNull(missing); Objects.requireNonNull(timezone);
            if(id.isBlank()||source.isBlank()||destination.isBlank()||source.equals(destination)||kinds.isEmpty()||ttl<0||maxEntries<1||maxAge<0||debounce<0||(ttl>0&&mode!=Mode.CREATE)||mode==Mode.REPLACE_FIXED) throw new IllegalArgumentException("Invalid rule");
        }
        public Rule(String id,String source,String destination,Set<String> kinds,Mode mode,Format format,boolean enabled,String group,long ttl,int maxEntries,long maxAge,long debounce,Overflow overflow,Missing missing,boolean daily,ZoneId timezone,List<String> namePriority,List<String> avatarPriority){
            this(id,source,destination,kinds,mode,format,enabled,group,ttl,maxEntries,maxAge,debounce,overflow,missing,daily,timezone,namePriority,avatarPriority,"{message}");
        }
        public Rule withTemplate(String value){return new Rule(id,source,destination,kinds,mode,format,enabled,group,ttl,maxEntries,maxAge,debounce,overflow,missing,daily,timezone,namePriority,avatarPriority,value);}
        public static Rule of(String id,String source,String dest,Set<String> kinds,Mode mode) {
            return new Rule(id,source,dest,kinds,mode,Format.PLAIN,true,id,0,15,0,0,Overflow.ROLLOVER,Missing.STOP,false,ZoneId.of("UTC"),List.of("linked.realmLabel","linked.label","origin.label"),List.of("linked.realmAvatar","linked.avatar","origin.avatar"));
        }
        public Rule options(Format f,long ttl,int max,long age,long debounce,Overflow overflow,Missing missing,boolean daily,ZoneId tz) {
            return new Rule(id,source,destination,kinds,mode,f,enabled,group,ttl,max,age,debounce,overflow,missing,daily,tz,namePriority,avatarPriority,template);
        }
        public Rule enabled(boolean value) { return new Rule(id,source,destination,kinds,mode,format,value,group,ttl,maxEntries,maxAge,debounce,overflow,missing,daily,timezone,namePriority,avatarPriority,template); }
    }
    public record Panel(String id,String command,String provider,String destination,long interval,int limit,Format format,Missing missing,PanelStyle style,String title) {
        public Panel { if(id.isBlank()||command.isBlank()||provider.isBlank()||destination.isBlank()||interval<1||limit<1) throw new IllegalArgumentException("Invalid panel"); Objects.requireNonNull(format); Objects.requireNonNull(missing);Objects.requireNonNull(style);Objects.requireNonNull(title);if(title.length()>256)throw new IllegalArgumentException("panel title too long"); }
        public Panel(String id,String command,String provider,String destination,long interval,int limit,Format format,Missing missing){this(id,command,provider,destination,interval,limit,format,missing,PanelStyle.RANK,"");}
    }
    public record Rank(String actor,double value) {}
    public record Snapshot(List<Rank> records,boolean complete) { public Snapshot { records=List.copyOf(records); } }
    public record Configuration(List<Rule> rules,List<Panel> panels) {
        public Configuration { rules=List.copyOf(rules); panels=List.copyOf(panels); }
    }
}
