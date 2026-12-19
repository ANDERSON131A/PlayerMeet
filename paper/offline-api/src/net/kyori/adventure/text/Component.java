package net.kyori.adventure.text;
import net.kyori.adventure.text.event.*;import net.kyori.adventure.text.format.TextColor;import java.util.*;
public interface Component extends ComponentLike {
    record Segment(String text,TextColor color,ClickEvent click,HoverEventSource<?> hover){}
    static TextComponent text(String s){return new FixtureText(List.of(new Segment(s,null,null,null)));}
    static TextComponent text(String s,TextColor c){return new FixtureText(List.of(new Segment(s,c,null,null)));}
    Component append(Component c); Component color(TextColor c); Component clickEvent(ClickEvent e); Component hoverEvent(HoverEventSource<?> e);
    List<Segment> fixtureSegments();
    default List<Component> children(){return List.of();}
    default Component children(List<? extends ComponentLike> children){
        if(children.isEmpty()) return this;
        throw new UnsupportedOperationException();
    }
}
final class FixtureText implements TextComponent {
    private final List<Component.Segment> parts;
    FixtureText(List<Component.Segment> p){parts=List.copyOf(p);}
    public List<Component.Segment> fixtureSegments(){return parts;}
    public Component append(Component c){var l=new ArrayList<>(parts);l.addAll(c.fixtureSegments());return new FixtureText(l);}
    public Component color(TextColor c){return new FixtureText(parts.stream().map(p->new Component.Segment(p.text(),c,p.click(),p.hover())).toList());}
    public Component clickEvent(ClickEvent e){return new FixtureText(parts.stream().map(p->new Component.Segment(p.text(),p.color(),e,p.hover())).toList());}
    public Component hoverEvent(HoverEventSource<?> e){return new FixtureText(parts.stream().map(p->new Component.Segment(p.text(),p.color(),p.click(),e)).toList());}
}
