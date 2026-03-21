<div align="center">

# D2GSIA

**Dota 2 Game State Integration Assistant**

*AI-powered companion that sees what Valve's API doesn't*

[![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://bell-sw.com/pages/downloads/#jdk-21-lts)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.2-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![JavaFX](https://img.shields.io/badge/JavaFX-21-0078D4?style=flat-square)](https://openjfx.io)
![Ollama](https://img.shields.io/badge/Ollama-cloud_API-black?style=flat-square)
[![Windows](https://img.shields.io/badge/Windows-10%2F11-0078D4?style=flat-square&logo=windows&logoColor=white)](https://www.microsoft.com/windows)

![Main Window](src/main/resources/docs/screenshot_main.png)

</div>

---

## Problem

Valve's GSI interface for Dota 2 exposes only **your own** hero, items and match stats. Full team rosters, nicknames and
Steam IDs of all 10 players are simply not available through the API — Valve never provided that endpoint.

## Solution

D2GSIA bridges this gap by combining GSI events with AI vision analysis. When the match starts, it captures the
scoreboard, sends it to vision Ollama model and forwards structured team data to your server — automatically, in the
background.

```
Dota 2 client  →  GSI event  →  D2GSIA  →  screenshot  →  Ollama VLM  →  AI analysis  →  JSON payload  →  your server
```

---

## Screenshots

### 📖 Instructions

<details>

![Instructions Window](src/main/resources/docs/screenshot_instructions.png)
</details>

### ℹ️ About

<details>

![About Window](src/main/resources/docs/screenshot_about.png)
</details>

### 🖥️ System tray

<details>

![Tray Window](src/main/resources/docs/screenshot_tray.png)
</details>

---

## How It Works

### 🟢 PreGame — on match start

When all players leave base after the draft, D2GSIA:

0. Expands Dota 2 game if it is minimized.
1. Captures a screenshot of the scoreboard
2. Compresses and sends it to [Ollama](https://ollama.com) Vision Language model
3. Validates the AI response and builds a structured JSON payload
4. Posts it to your configured External Server URL

```json
{
  "matchId": 8703516944,
  "teams": [
    {
      "teamSide": "Radiant",
      "players": [
        {
          "nickname": "Player 0",
          "character": "Axe"
        },
        {
          "nickname": "Player 1",
          "character": "Abaddon"
        },
        {
          "nickname": "Player 2",
          "character": "Alchemist"
        }
      ]
    },
    {
      "teamSide": "Dire",
      "players": [
        {
          "nickname": "Player 5",
          "character": "Arc Warden"
        },
        {
          "nickname": "Player 6",
          "character": "Bane"
        },
        {
          "nickname": "Player 7",
          "character": "Batrider"
        }
      ]
    }
  ],
  "predictionComment": "...",
  "memeComment": "..."
}
```

### 🔴 PostGame — on match end

When the ancient falls and before the player returns to the main menu:

```json
{
  "matchId": 8703516944,
  "teamWon": "Radiant"
}
```

---

## Features

|     | Feature                                                                                              |
|-----|------------------------------------------------------------------------------------------------------|
| 🖥️ | **System tray** — runs silently in the background, zero taskbar footprint                            |
| 🔔  | **Toast notifications** — startup status, server state changes, errors                               |
| 🔐  | **API key encryption** — Ollama key stored with AES-256-GCM                                          |
| ⚙️  | **GSI config auto-generation** — creates and manages the `.cfg` file in the correct Dota 2 directory |
| 🚀  | **Steam launch option** — automatically injects `-gamestateintegration` into Dota 2 launch options   |
| 🔌  | **Port validation** — checks availability at save and startup, detects Dota 2 port conflicts         |
| 📋  | **Rolling logs** — daily rotation, 14-day retention in `logs/` next to the executable                |
| 🌐  | **Bilingual UI** — English and Ukrainian, switchable at runtime                                      |

---

## Requirements

| Component                                                                        | Details                                   |
|----------------------------------------------------------------------------------|-------------------------------------------|
| [BellSoft Liberica Full JDK 21](https://bell-sw.com/pages/downloads/#jdk-21-lts) | **Full** build required — includes JavaFX |
| [Ollama](https://ollama.com/settings/keys) key                                   | Key for accessing models via API          |
| Vision Language model                                                            | Recommended: `qwen3-vl:235b-instruct`     |
| Dota 2                                                                           | Any current version                       |
| Windows                                                                          | 10 or 11                                  |

---

## Configuration

Open D2GSIA from the system tray → **Settings**:

| Field                   | Description                                               |
|-------------------------|-----------------------------------------------------------|
| **Ollama API Key**      | Authentication key for your Ollama instance               |
| **Model**               | Vision-capable model name (e.g. `qwen3-vl:235b-instruct`) |
| **GSI Port**            | Local listener port — default `44444`                     |
| **External Server URL** | Your endpoint that receives the JSON payloads             |
| **Path to Dota 2**      | Path to `dota 2 beta` folder                              |
| **Auto-start**          | Enable the listener automatically on app launch           |

The GSI config file is created automatically at:

```
Steam\steamapps\common\dota 2 beta\game\dota\cfg\gamestate_integration\
    gamestate_integration_d2gsia.cfg
```

---

## Build

> **Requires:** BellSoft Liberica Full JDK 21 · Maven 3.8+

```bash
# Development run
mvn spring-boot:run

# Fat JAR
mvn clean package
java -jar target/d2gsia-1.0.0.jar

# Portable Windows folder (target/dist/D2GSIA/) — no WiX needed
mvn clean package verify -P windows-portable

# Windows installer .exe — requires WiX 3.x → target/D2GSIA.exe
mvn clean package -P windows-package

# Lightweight .exe without JRE (requires Java 21) → target/D2GSIA.exe
mvn clean package -P windows-exe
```

The **portable build** bundles a JRE inside `dist/D2GSIA/`. No Java installation required on the target machine — just
copy the folder and run `D2GSIA.exe`.

---

## Project Structure

<details>
<summary>Expand</summary>

```
src/main/java/com/d2gsia/app/
├── D2GSIAApplication.java               # JavaFX + Spring Boot entry point
├── D2GSIALauncher.java                  # Non-FX launcher (fixes fat JAR classloading)
│
├── analyzer/                            # GSI analysis pipeline
│   ├── config/
│   │   ├── GSIServerManager.java        # Dota 2 GSI server lifecycle
│   │   └── OllamaRestClientBuilder.java # Ollama HTTP client configuration
│   ├── feign/                           # External HTTP clients
│   │   ├── config/FeignConfig.java
│   │   ├── mapper/FeignMapper.java
│   │   ├── request/
│   │   │   ├── MatchStartRequest.java
│   │   │   └── MatchEndRequest.java
│   │   └── TelegramBotFeign.java
│   ├── listener/
│   │   └── PlayingGameStateListener.java  # GSI event handler (PreGame / PostGame)
│   ├── model/
│   │   ├── ollama/
│   │   │   ├── request/                 # ChatCompletionRequest, ChatMessage, etc.
│   │   │   └── response/                # ChatCompletionResponse, Choice, etc.
│   │   ├── DotaAnalyst.java
│   │   ├── Player.java
│   │   └── Team.java
│   └── service/
│       ├── AnalyticsService.java        # Orchestrates screenshot → AI → forward flow
│       ├── DebugImageService.java
│       ├── Dota2ValidationService.java  # Validates AI response against hero list
│       ├── ImageProcessingService.java  # Screenshot compression and preparation
│       ├── OllamaPromtService.java      # Prompt construction for VLM
│       └── ScreenshotService.java       # WinAPI screen capture
│
└── desktop/                             # Desktop UI and app management
    ├── model/
    │   ├── AppSettings.java
    │   ├── GsiSetupResult.java
    │   ├── ImageProcessingSettings.java
    │   ├── OllamaFetchResult.java
    │   ├── PopupItem.java
    │   └── SteamLaunchResult.java
    ├── service/
    │   ├── ApiKeyEncryption.java        # AES-256-GCM key storage
    │   ├── AppService.java              # GSI server lifecycle (enable / disable)
    │   ├── GsiConfigService.java        # Config file creation and port management
    │   ├── IconService.java             # ICO parser + tray icon rendering
    │   ├── LanguageService.java         # i18n — loads from .properties files
    │   ├── OllamaModelRetrievalService.java
    │   ├── PortCheckService.java        # Port availability checks
    │   ├── SettingsService.java         # JSON settings persistence
    │   └── SteamLaunchService.java      # Steam VDF parser, launch option injection
    ├── ui/
    │   ├── MainWindow.java              # Settings window
    │   ├── InstructionWindow.java       # Built-in user guide
    │   ├── AboutWindow.java
    │   ├── TrayManager.java             # AWT SystemTray integration
    │   ├── TrayPopup.java               # Custom transparent popup menu
    │   └── ToastNotification.java       # Animated toast popup
    └── util/
        ├── ReadFileUtil.java
        ├── UrlValidator.java
        └── VdfDocument.java             # Valve Data Format parser

src/main/resources/
├── docs/                                # README screenshots
├── examples/                            # GSI config template and JSON payload examples
├── icons/                               # App and tray icons
├── images/                              # Scoreboard example for Instructions window
├── styles/main.css                      # JavaFX dark theme
├── messages_en.properties               # English translations
├── messages_uk.properties               # Ukrainian translations
├── prompt.md                            # Ollama VLM prompt template
├── dota2_character_list.txt             # Hero list for AI response validation
├── application.yml
├── banner.txt
└── logback-spring.xml                   # Rolling file log config
```

</details>

---

## Related

| Project                                                                           | Description                                                                                                                                          |
|-----------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------|
| [dota2-porcelain-shutter](https://github.com/al-potemkin/dota2-porcelain-shutter) | Telegram bot that receives PreGame and PostGame payloads from D2GSIA and delivers match analytics, team predictions and meme commentary to your chat |

---

<div align="center">

Made with ☕ and too much Dota 2

</div>
