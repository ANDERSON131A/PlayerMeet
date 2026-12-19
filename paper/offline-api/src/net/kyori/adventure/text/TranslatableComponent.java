package net.kyori.adventure.text;

import java.util.List;

public interface TranslatableComponent extends Component {
    String key();
    String fallback();
    List<TranslationArgument> arguments();
}
