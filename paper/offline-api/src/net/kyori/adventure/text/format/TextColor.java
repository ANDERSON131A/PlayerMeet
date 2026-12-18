package net.kyori.adventure.text.format;
public interface TextColor {
    record RGB(int value) implements TextColor {}
    static TextColor color(int value){return new RGB(value);}
}
