# Decisions

- **Location:** module `dynamicbosses` in the EmberForge repo, next to the other Paper plugins.
- **BetterModel 3.8.0:** newest stable release; its listing covers 1.21.4 – 26.3, so one version serves the whole range. It needs Java 25.
- **Compiler:** JDK 25 with `--release 21`. BetterModel's API is Java 25 bytecode, which JDK 21 can't read; our own jar stays Java 21.
- **Models:** the site needs a sign-in, so the owner supplied the files. They are bundled unmodified in the jar.
