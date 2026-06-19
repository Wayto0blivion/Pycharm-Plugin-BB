# Pomodoro Brick Breaker — PyCharm/IntelliJ plugin

A Pomodoro focus timer for JetBrains IDEs with a built-in **brick-breaker** game that
appears automatically during your breaks.

## Features

- Configurable **Focus / Short break / Long break** durations (minutes).
- Automatic **long break after every 4 focus sessions**.
- When a focus session ends, a Breakout-style game opens for your break; when the break
  ends it goes away and the next focus session starts.
- **Play game now** button to start a game any time.
- Paddle control with the **mouse** or **◀ ▶ / A D** keys; **Space** (or click) launches the
  ball and restarts after a win/loss.

Open it from **View | Tool Windows | Pomodoro** (right-hand sidebar).

## Project layout

```
build.gradle.kts                      Gradle build (IntelliJ Platform Gradle Plugin 2.16.0)
settings.gradle.kts
gradle.properties
src/main/resources/META-INF/plugin.xml
src/main/resources/icons/pomodoro.svg
src/main/kotlin/com/qrow/pomodorobreaker/
    PomodoroToolWindowFactory.kt      Registers the tool window
    PomodoroPanel.kt                  Timer UI + phase logic, hosts the game
    BrickBreakerPanel.kt              The Swing brick-breaker game
```

## Building

Requires a JDK 21 (the JBR bundled with your JetBrains IDE works). The build targets the
PyCharm installed at `C:/Program Files/JetBrains/PyCharm 2025.3` via `local(...)` in
`build.gradle.kts` — change that path if your install differs, or replace it with
`pycharmCommunity("2025.3")` to have Gradle download the IDE.

```powershell
$env:JAVA_HOME = "C:\Program Files\JetBrains\PyCharm 2025.3\jbr"
.\gradlew.bat buildPlugin
```

The installable zip is written to `build/distributions/pomodoro-brick-breaker-1.0.0.zip`.

## Running / debugging

Launch a sandbox IDE with the plugin loaded:

```powershell
$env:JAVA_HOME = "C:\Program Files\JetBrains\PyCharm 2025.3\jbr"
.\gradlew.bat runIde
```

## Installing into your PyCharm

**Settings | Plugins | ⚙ | Install Plugin from Disk…** and pick the zip from
`build/distributions/`. Restart when prompted.
