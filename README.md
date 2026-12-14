# mortisDies

A singleplayer-only Minecraft **1.21.1** **NeoForge** mod inspired by Re:Zero that saves the world state into `{save_folder}/mortisdies_snapshot/` upon waking, then reverts to the last save on death (rregion files are only saved to the snapshot when changes are recorded to save space). Multiplayer is currently not supported, but maybe I'll change that soon.

## Requirements
- **Minecraft**: `1.21.1`
- **NeoForge**: `21.1.x` (developed with `21.1.268`)
- **Java**: `Java 21` *(`JDK` for building)*

## Building from Source

1. If you are using a portable JDK 21 instead of a system-wide Java install, point `$env:JAVA_HOME` to it for your current PowerShell session (change path to your location):
   ```powershell
   $env:JAVA_HOME = (Get-ChildItem "$env:APPDATA\PrismLauncher\java\jdk-21*" | Select-Object -First 1).FullName
   ```

2. Build the mod JAR:
   ```powershell
   .\gradlew.bat build
   ```
   The compiled mod JAR will be output to `build\libs\mortisdies-1.0.0.jar`.

3. *(Optional)* Run development tasks directly from Gradle:
   ```powershell
   .\gradlew.bat runClient
   .\gradlew.bat runData
   ```

