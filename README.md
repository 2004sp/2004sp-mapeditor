# 2004scape Map Editor

A visual map editor for the [2004scape](https://github.com/2004scape) open-source RuneScape revival project, built on top of the original engine code to give an accurate in-engine preview of every tile, location, NPC, and object.

> **Original creator:** This project is a fork of [AmVoidGuy/LostCityMapEditor](https://github.com/AmVoidGuy/LostCityMapEditor). Full credit and deep thanks to **AmVoidGuy** for building the foundation — the original engine integration, rendering pipeline, and core editing workflow that everything here is built upon.

---

## Features

### Viewport
- Real-time OpenGL 3D preview using the actual 2004scape engine geometry
- 4 independent height levels (0–3)
- Toggle visibility of Locations, NPCs, and Objects independently
- Tile hover highlight and multi-tile selection highlight (blue)
- Paint brush footprint preview in orange before committing

### Editor Tools
| Tool | Key | Description |
|------|-----|-------------|
| **Select** | `1` | Click or drag a rectangle to select tiles |
| **Paint** | `2` | Click or drag to paint tiles with the current brush |
| **Fill** | `3` | Flood-fill from the clicked tile (matches underlay) |
| **Erase** | `4` | Remove overlay/shape from tiles |

### Brush Sizes
- **1×1** — single tile
- **✚ Plus** — centre tile + 4 cardinal neighbours (5 tiles)
- **⬤ Circle** — circular area; radius 1–12 tiles, controlled by a slider

### Multi-Tile Operations
- **Drag-select** — click and drag in SELECT mode to highlight a rectangle of tiles
- **Shift+click** — add/remove individual tiles from the selection
- **Shift+drag** (Paint mode) — live orange-preview rectangle, applied on mouse release
- **Apply to All Selected Tiles** button (Tile tab) — paints all highlighted tiles at once
- **Enter** — keyboard shortcut for "Apply to All Selected Tiles"
- **L/N/O + drag** — hold L, N, or O and drag to place locs/NPCs/objects along a path (great for walls and fences)

### Tile Painting
- Set underlay, overlay, height, flag, shape, and rotation per tile
- Ctrl+drag — quick brush-paint in any mode without switching tools
- Flood fill respects underlay type (only fills matching tiles)
- Height: enter `0` for Perlin noise generation, any other value for a fixed floor height

### Locations / NPCs / Objects
- Searchable lists for all entity types
- 3D model preview with auto-rotation for locations
- Shape and rotation selection before placement
- **Clear buttons operate on the full selection** — select multiple tiles, then clear all locs/NPCs/objects across them in one step
- **Place on selection** — L/N/O + click with tiles selected places the entity on every selected tile simultaneously

### Copy & Paste
- **Single tile** — `Ctrl+C` copies tile data + all entities; `Ctrl+V` pastes to the selected tile (or all selected tiles)
- **Multi-tile region** — select multiple tiles, `Ctrl+C` copies the whole region with relative offsets preserved; `Ctrl+V` pastes anchored at the top-left of the current selection
- All loc rotations, tile rotations, entity counts, heights, flags, shapes, and overlays are preserved exactly

### Quality of Life
- **Undo** (`Ctrl+Z`) — 50-level undo history; each drag stroke counts as a single step
- **Reopen Last Map** — button in the sidebar reloads your last edited map instantly
- **Last server directory** — the file picker remembers where you last opened a server folder
- **Dark mode** — full dark theme throughout the control panel
- **Live status bar** — shows cursor tile position, active tool, and selection count

---

## Requirements

| Requirement | Version |
|-------------|---------|
| Java (JRE or JDK) | **22 or newer** — [Eclipse Temurin](https://adoptium.net/) recommended |
| Operating system | Windows (the release JAR bundles Windows-native LWJGL + JavaFX) |
| 2004scape server data | A local checkout of the [2004scape Server](https://github.com/2004scape/Server) repository with its `data/src/` directory |

> **Linux / macOS:** You can build from source (see below) and it should work, but the pre-built release JARs target Windows.

---

## Running a Release Build

1. Download the latest `2004sp-mapeditor-X.Y.jar` from the [Releases](../../releases) page.
2. Open a terminal in the same folder and run:
   ```
   java -jar 2004sp-mapeditor-X.Y.jar
   ```
3. A dialog will appear asking you to select your **server data directory** — this is the folder that contains the `maps/`, `models/`, `sprites/`, `textures/`, etc. sub-folders (typically `Server/data/src/`).
4. The editor opens. Use the map browser on the left to select a map file.

---

## Controls

### Camera
| Input | Action |
|-------|--------|
| `W` `A` `S` `D` | Pan the camera |
| `Q` | Zoom in |
| `E` | Zoom out |
| Scroll wheel up | Zoom in |
| Scroll wheel down | Zoom out |
| Right-click + drag | Rotate camera |

### Selection & Editing
| Input | Action |
|-------|--------|
| Left-click | Select tile / inspect |
| Left-click + drag (Select mode) | Rectangle-select tiles |
| `Shift` + click | Add/remove tile from selection |
| `Shift` + drag (Select mode) | Additive rectangle select |
| `Ctrl` + click | Instant brush-paint (any mode) |
| `Ctrl` + drag | Brush-stroke paint (any mode) |
| `Shift` + drag (Paint/Erase mode) | Rectangle preview fill, applied on release |
| `L` + click/drag | Place / draw selected Location |
| `N` + click/drag | Place / draw selected NPC |
| `O` + click/drag | Place / draw selected Object |
| `Enter` | Paint current settings onto all selected tiles |
| `1` | Switch to Select tool |
| `2` | Switch to Paint tool |
| `3` | Switch to Fill tool |
| `4` | Switch to Erase tool |

### Clipboard & History
| Input | Action |
|-------|--------|
| `Ctrl+C` | Copy selected tile(s) |
| `Ctrl+V` | Paste to selected tile(s) / anchor |
| `Ctrl+Z` | Undo |
| `Escape` | Close viewport window |

---

## Inspector Tabs

### Tile Tab
Shows the current tile's underlay, overlay, height, shape, rotation, flag, and texture. Use the **Paint Settings** section to configure what gets applied when you use the Paint/Fill/Erase tools or Ctrl+click. Hit **Apply to All Selected Tiles** to push the settings onto every tile in your selection.

### Locs Tab
Displays all locations on the selected tile. Choose a location from the searchable model list, pick a shape and rotation, then `L+click` (or `L+drag`) to place. The 3D model preview rotates automatically so you can check the model before placing.

### NPCs Tab
Shows NPCs on the selected tile. Search for an NPC by name and `N+click` (or `N+drag`) to place.

### Objects Tab
Shows objects/items on the selected tile. Search, set a quantity, and `O+click` (or `O+drag`) to place.

---

## Building from Source

### Prerequisites
- [JDK 22+](https://adoptium.net/) — set `JAVA_HOME` to its install path
- Git

### Steps

```bash
git clone https://github.com/YOUR_ORG/LostCityMapEditor.git
cd LostCityMapEditor

# Windows
set JAVA_HOME=C:\Path\To\jdk-22
gradlew.bat jar

# Linux / macOS
export JAVA_HOME=/path/to/jdk-22
./gradlew jar
```

The output JAR is at:
```
build/libs/2004sp-mapeditor-4.1.jar
```

### Releasing (maintainers)

Push a version tag to trigger the GitHub Actions release workflow:

```bash
git tag v4.1
git push origin v4.1
```

The workflow builds the fat JAR on a Windows runner, creates a GitHub Release named **"2004scape Map Editor v4.1"**, and attaches `2004sp-mapeditor-4.1.jar` as the release asset. Release notes are auto-generated from commits since the previous tag.

---

## Map File Format

The editor reads and writes `.jm2` binary map files from the server's `maps/` directory. Files are named `m{regionX}_{regionY}.jm2`. Each file covers a 64×64 tile region across 4 height levels.

---

## Acknowledgements

- **[AmVoidGuy](https://github.com/AmVoidGuy)** — creator of the original [LostCityMapEditor](https://github.com/AmVoidGuy/LostCityMapEditor) that this project forks and extends. The core engine integration, OpenGL rendering pipeline, map file parsing, and foundational editing workflow are all their work.
- **[2004scape](https://github.com/2004scape)** — the open-source RuneScape revival project this editor is built for.
- **[LWJGL](https://www.lwjgl.org/)** — Java bindings for OpenGL and GLFW used for the 3D viewport.
- **[JavaFX](https://openjfx.io/)** — UI framework for the control panel.
- **[JOML](https://github.com/JOML-CI/JOML)** — Java OpenGL Math Library used for camera and ray-casting math.
