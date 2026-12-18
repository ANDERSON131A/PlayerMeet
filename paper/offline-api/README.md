# Offline compile signatures

Locally authored minimal API signatures and functional fixture behavior used only because the official Paper artifacts are inaccessible. The debug harness exercises plugin lifecycle/event dispatch, components, scheduler and Vault integration with these fixtures. These are not actual Bukkit/Paper/Adventure implementation classes and must never be put inside a deployed plugin. The offline build deliberately names its JAR OFFLINE-CANDIDATE. Compile against the official dependency using the Maven build for real release.
