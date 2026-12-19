package net.kyori.adventure.text;

public interface TextComponent extends Component {
    // FixtureText stores appended literal segments in one flat list.
    default String content() {
        return String.join("", fixtureSegments().stream().map(Component.Segment::text).toList());
    }
}
