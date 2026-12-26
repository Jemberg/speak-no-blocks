# Speak No Blocks

This is a Fabric mod I cooked up in a span of a few days

I originally saw this concept on a few YouTube videos, but none of them had any way to install them, so I made this!

It uses a local offline AI model to process your voice, so no data leaves your computer. It’s fast, private, and works even if your internet dies (unless you were connected to a server).

Enjoy! =)

## Installation

Grab the latest `.jar` from [Releases](https://github.com/yorunoken/speak-no-blocks/releases/tag/v1.0) or [Modrinth](https://modrinth.com/mod/speak-no-blocks).

### Requirements

- Minecraft 1.21.2–1.21.11 with Fabric Loader 0.18.4 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api) on both the client and the server
- [Mod Menu](https://modrinth.com/mod/modmenu) on the client, which you need for downloading the local AI model

### Setup Guide
This mod must be installed on **both the Client and the Server**.

1. **Install the Mod**: 
   - Drop the `.jar` into the `mods` folder on both Client and Server.
   
2. **Install the AI Model (Client Only)**:
   > **Critical Step:** The mod will not work without the voice recognition model (approx. 1.8 GB).
   
   - Launch Minecraft and go to the main menu.
   - Click the **Mods** button.
   - Find **Speak No Blocks** in the list.
   - Click the **Config** (or Settings) button.
   - Click **"Download Model"** and wait for the 1.8GB download to finish. You only need to do this once: the model is kept in the `vosk-model` folder inside your game folder.
   - If the download gets interrupted, click **"Resume Download"** to continue where it stopped.
   
3. **Join Server**: Once the download is complete, join the server and start speaking!

## Configuration

The config file is located at `config/speak-no-blocks.jsonc`. Restart the game or server after changing it.

```jsonc
{
  "cooldownSeconds": 1.0,
  "voiceCommands": [
    {
      "triggers": ["sand", "send"],
      "blocks": ["minecraft:sand", "minecraft:red_sand"]
    }
  ]
}

```

- `cooldownSeconds` is how long each player has to wait before they can break blocks again. The server's config decides this, and `0` turns it off.
- `voiceCommands` is used to determine what blocks will break when players say what word. This is read from each player's own config. Entries without `triggers` or `blocks` are skipped, with a warning in the log.

## Usage

1. Ensure your microphone is set as the default input device in your OS.
2. Join the server.
3. Speak the name of a block ("wood" destroys all types of wood for example).
4. The chat shows everyone which word was detected and the sentence it was in.
5. After 5 seconds, matching blocks are destroyed in the 3×3 chunks (48×48 blocks, at every height) around where each player was when the word was detected. That's your time to get out!

## Developer Info

### Building from Source

```bash
# Linux / Mac
./gradlew build

# Windows
gradlew build

```

## License

MIT
