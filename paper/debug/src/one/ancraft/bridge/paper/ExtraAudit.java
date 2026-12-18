package one.ancraft.bridge.paper;
import static one.ancraft.bridge.paper.Wire.*;
import static one.ancraft.bridge.paper.MockDiscord.*;
public class ExtraAudit {
 public static void main(String[] args)throws Exception{
  try(var w=new DebugWorld()){
   w.yaml("discord:\n  token: fixture-token\n  chat: '"+CHAT+"'\n  events: '"+EVENTS+"'\n  alerts: '"+ALERTS+"'\n");
   w.enable();
   w.command("alice","/playermeet link");assert w.interaction("link",USER,w.linkCode("alice")).equals("Account linked.");
   w.chat("alice","first",false);var sent=w.messages("chat").getLast();
   assert WEBHOOK.equals(sent.get("webhook_id"))&&str(obj(sent.get("author")),"username").equals("小明")&&str(obj(sent.get("author")),"avatar_url").contains("guildAvatar");
   System.out.println("PASS A1 YAML + auto-created webhook + link + guild nickname and avatar");
   w.event("death","D1");var tail=w.messages("chat").getLast().get("id");
   w.advance(59999);assert w.messages("alerts").size()==1;
   w.advance(1);assert w.messages("alerts").isEmpty()&&w.messages("events").size()==1;
   System.out.println("PASS A2 death alert count at 59999ms=1, at 60000ms=0, history retained");
   w.advance(3600000);w.event("achievement","A1");
   assert tail.equals(w.messages("chat").getLast().get("id"));
   w.incoming("human",false);w.event("death","D2");
   assert !tail.equals(w.messages("chat").getLast().get("id"));
   System.out.println("PASS A3 same message after 61 virtual minutes, new message after human");
   w.command("alice","/playermeet say invalid hello");
   System.out.println("OBSERVE bad say syntax -> "+w.paper.alice.last());
   w.command("bob","/playermeet help invalid");
   System.out.println("OBSERVE bad help argument -> "+w.paper.bob.last().split("\n")[0]);
  }
 }
}
