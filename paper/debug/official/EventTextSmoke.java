package one.ancraft.bridge.paper;

import net.kyori.adventure.text.Component;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.translatable;

public final class EventTextSmoke {
    private static void check(String expected, Component input) {
        String actual = EventText.render(input);
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) {
        var player = text("Alex");
        var stray = translatable("entity.minecraft.stray");
        var bow = translatable("chat.square_brackets", translatable("item.minecraft.bow"));
        check("Alex 被 流髑 用 [弓] 射殺",
                translatable("death.attack.arrow.item", player, stray, bow));
        check("Alex 被 Stray 用 [Bow %2$s $1\\] 射殺!",
                translatable("death.attack.arrow.item", player, text("Stray"),
                        translatable("chat.square_brackets", text("Bow %2$s $1\\"))).append(text("!")));
        check("★ Alex 已完成進度 [石器時代]", text("★ ").append(translatable(
                "chat.type.advancement.task", player, translatable("chat.square_brackets",
                        translatable("advancements.story.mine_stone.title")))));
        check("流髑 → Alex 100% 流髑", translatable("mod.event", "%2$s → %1$s 100%% %2$s", player, stray));
        check("new event: Alex、[弓]", translatable("mod.new_event", player, bow));
        check("Alex was shot by Stray using [Bow]", text("Alex was shot by Stray using [Bow]"));
        System.out.println("EventTextSmoke PASS");
    }
}
