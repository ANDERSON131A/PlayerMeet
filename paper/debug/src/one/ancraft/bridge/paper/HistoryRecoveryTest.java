package one.ancraft.bridge.paper;
import java.nio.file.*;
import java.util.*;
import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;

public final class HistoryRecoveryTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("playermeet-history-test");
        try(var discord=new MockDiscord()){
            var http=new DiscordRest("fixture-token",discord.base());
            var file=dir.resolve("history.cursor");
            var history=new HistoryRecovery(http,GUILD,CHAT,file);
            check(history.load()==null);discord.human("initial",false);var base=history.fetch(null);check(base.messages().isEmpty());history.save(base.cursor());check(history.load().equals(base.cursor()));
            for(int i=0;i<205;i++)discord.human("message "+i,false);
            var recovered=history.fetch(base.cursor());check(recovered.messages().size()==205&&str(recovered.messages().getFirst(),"content").equals("message 0")&&str(recovered.messages().getLast(),"content").equals("message 204"));
            history.save(recovered.cursor());check(history.fetch(history.load()).messages().isEmpty());System.out.println("PASS H01 205 messages across pages oldest-first; cursor roundtrip, no duplicate range");
            discord.externalDelete(CHAT,recovered.cursor());discord.human("after cursor deleted",false);check(history.fetch(recovered.cursor()).messages().size()==1);System.out.println("PASS H02 deleted cursor message still recovers subsequent messages");
            for(int i=0;i<500;i++)discord.human("overflow "+i,false);
            try{history.fetch(recovered.cursor());throw new AssertionError("gap silently truncated");}catch(HistoryRecovery.Failure e){check(e.getMessage().contains("exceeds"));}
            check(history.load().equals(recovered.cursor()));System.out.println("PASS H03 gap > 500 rejected without cursor advance");
            try{new HistoryRecovery(http,OTHER,CHAT,file).load();throw new AssertionError("wrong scope accepted");}catch(java.io.IOException expected){}
            try{new HistoryRecovery(http,OTHER,CHAT,dir.resolve("x")).fetch(null);throw new AssertionError("wrong guild accepted");}catch(HistoryRecovery.Failure expected){}
            Files.writeString(file,"corrupt");try{history.load();throw new AssertionError("corruption accepted");}catch(java.io.IOException expected){}
            System.out.println("PASS H04 wrong scope, wrong guild, malformed cursor rejected");
            var directory=new MentionDirectory();directory.observe(USER,"小明","first");directory.observe(OTHER,"小明","second");
            check(directory.resolve("小明").id().isEmpty()&&directory.resolve("second").id().equals(OTHER)&&!directory.complete("小").contains("小明"));
            check(directory.resolve(USER).id().equals(USER));System.out.println("PASS H05 ambiguous name fails closed, exact username/ID resolves");
        }finally{try(var paths=Files.walk(dir)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("RESULT: 5 history and mention groups passed");
    }
}
