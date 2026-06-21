# Tech Stack Recorder

A Burp Suite extension that looks up a target's technology
stack via the [Wappalyzer v2 lookup API](https://www.wappalyzer.com/api/)
and saves the result to a local JSON file, browsable and searchable from
the extension's own Burp tab.

## Workflow

Right-click a target on the **Target** tab's site map, or a request on
**Proxy** (HTTP history), **Repeater**, or **Intruder** →
**Extensions → Tech Stack Recorder → Save Tech Stack**.

The lookup runs in the background. Once it completes, the result appears
in the **Tech Stack Recorder** tab and is written to the local storage
file.

## Setup

1. **Build the jar** (see below).
2. In Burp, go to **Extensions → Installed → Add**, select **Java**, and
   point it at the jar.
3. Open the **Tech Stack Recorder** tab.
4. Paste your Wappalyzer API key into the **Wappalyzer API key** field and
   click **Save Key**.
5. (Optional) Change the **Storage file** path — use **Browse...** to pick
   a file (this applies immediately), or type a path directly and click
   **Apply** to switch to it.
   - Default location: `~/.burp-tech-stack-recorder/tech-stack-records.json`.


## Building from source

### Prerequisites

- **JDK 21 or later.** Check with `java -version`. If you don't have it:
  - Ubuntu/Debian: `sudo apt-get install openjdk-21-jdk`
  - macOS (Homebrew): `brew install openjdk@21`
  - Windows: install [Eclipse Temurin 21](https://adoptium.net/) or any
    JDK 21+ distribution.
- **No Gradle wrapper is included in this project.** You have two options,
  both covered below: build with your own Gradle install (Option A), or
  skip Gradle entirely and compile/package by hand (Option B) — viable
  here because the project has zero third-party runtime dependencies.

### Option A — Build with Gradle

1. Install Gradle 8.x or later if you don't already have it:
   - macOS (Homebrew): `brew install gradle`
   - Linux: via [sdkman](https://sdkman.io/), then (`sdk install gradle`) 
   - Windows: see the [Gradle installation
     docs](https://gradle.org/install/).
   - Verify with `gradle -v` — you want 8.0 or newer.
2. (Optional, but recommended) Generate a wrapper pinned to your installed
   version, from the project root:
   ```bash
   gradle wrapper --gradle-version 8.10
   ```
   This creates `gradlew`, `gradlew.bat`, and `gradle/wrapper/`. From then
   on, use `./gradlew` (or `gradlew.bat` on Windows) instead of `gradle`,
   so the build always uses the same Gradle version regardless of what's
   installed system-wide.
3. Build:
   ```bash
   gradle build
   ```
   or, if you generated the wrapper in step 2:
   ```bash
   ./gradlew build
   ```
4. This resolves the Montoya API jar and the Shadow plugin from Maven
   Central (`mavenCentral()` in `build.gradle.kts`), compiles, and
   packages everything.
5. On success, the ready-to-load jar is at:
   ```
   build/libs/tech-stack-recorder.jar
   ```

Rebuilding after changes: `gradle clean build` (or `./gradlew clean
build`) — `clean` removes the `build/` directory first, which is the most
reliable way to pick up source changes from scratch.

### Option B — Build without Gradle (plain `javac` + `jar`)

Since there are no third-party runtime dependencies, you only need the
Montoya API jar at compile time, and nothing at all bundled into the
output. This is genuinely simple to do by hand:

1. Download the Montoya API jar (matches the version pinned in
   `build.gradle.kts`):
   ```bash
   curl -L -o montoya-api.jar \
     "https://repo1.maven.org/maven2/net/portswigger/burp/extensions/montoya-api/2026.4/montoya-api-2026.4.jar"
   ```
   (If `curl` isn't available, download that URL in a browser instead.)
2. Compile all sources against it:
   ```bash
   find src/main/java -name "*.java" > sources.txt
   mkdir -p out
   javac -cp montoya-api.jar -d out @sources.txt
   ```
3. Package the compiled classes into a jar — no need to include
   `montoya-api.jar`'s contents, since Burp provides the real
   implementation at runtime:
   ```bash
   cd out
   jar --create --file ../tech-stack-recorder.jar -C . .
   cd ..
   ```
4. The ready-to-load jar is now at `tech-stack-recorder.jar` in the
   project root.

### Loading the jar in Burp (either option)

**Extensions → Installed → Add**, set type to **Java**, and point it at
the jar you built (`build/libs/tech-stack-recorder.jar` for Option A, or
`tech-stack-recorder.jar` for Option B).

### Verifying the build worked

```bash
jar tf tech-stack-recorder.jar | grep TechStackRecorderExtension
```
should print `burp/techstackrecorder/TechStackRecorderExtension.class`
(adjust the jar path for whichever option you used).

## File layout

```
tech-stack-recorder/
  build.gradle.kts                 - build config (Java 21, Shadow plugin, Montoya API dependency)
  settings.gradle.kts              - Gradle project name
  src/main/java/burp/techstackrecorder/
    TechStackRecorderExtension.java   - entry point (BurpExtension)
    action/SaveTechStackAction.java   - background lookup+save task
    client/WappalyzerClient.java      - Wappalyzer v2 API client
    json/Json.java                    - dependency-free JSON read/write
    model/Technology.java             - one detected technology
    model/TargetRecord.java           - one target + its technologies
    settings/Settings.java            - persisted API key / storage path
    store/TechStackStore.java         - thread-safe local JSON file store
    ui/TechStackContextMenuProvider.java - right-click menu integration
    ui/TechStackRecorderPanel.java    - the extension's Burp tab
    ui/TargetTableModel.java          - "by target" table model
    ui/TechnologyTableModel.java      - "by technology" table model
```

