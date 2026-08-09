package org.lostcitymapeditor.Renderer;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.embed.swing.JFXPanel;
import javafx.embed.swing.SwingNode;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import org.joml.*;
import org.lostcitymapeditor.DataObjects.*;
import org.lostcitymapeditor.OriginalCode.*;
import org.lostcitymapeditor.Loaders.FileLoader;
import org.lostcitymapeditor.Loaders.MapDataLoader;
import org.lostcitymapeditor.Loaders.TextureLoader;
import org.lostcitymapeditor.Transformers.MapDataTransformer;
import org.lostcitymapeditor.Util.ModelViewerSelector;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.*;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Properties;
import java.lang.Math;
import java.util.*;

import static org.lostcitymapeditor.DataObjects.newTriangle.getTriangles;
import static org.lwjgl.glfw.Callbacks.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;

import org.lwjgl.system.MemoryStack;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;

import javax.swing.*;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.NULL;

public class OpenGLRenderer {
    private static final int LEVELS = 4;
    private static final int REGION_SIZE = 64;

    // --- Window dimensions (mutable for resize support) ---
    private int glWindowW = 1100;
    private int glWindowH = 880;
    private static final int JFXPANEL_W = 640;
    private static final int JFXPANEL_H = 960;

    private long window;
    private int shaderProgram;
    private int vao;
    private int vbo;
    private Camera camera;
    private float deltaTime = 0.0f;
    private float lastFrame = 0.0f;
    private float lastX = 400, lastY = 300;
    private boolean firstMouse = true;
    private List<newTriangle> triangleList;
    private TileData selectedTile = null;
    private JFXPanel fxPanel;
    private ListView<Integer> shapeListView;
    private CheckBox locCheckbox;
    private CheckBox npcCheckbox;
    private CheckBox objCheckbox;
    private VBox tileInspector;
    private VBox locInspector;
    private VBox npcInspector;
    private VBox objInspector;
    private Label inspectorTitle;
    private Label locPositionLabel;
    private Label npcPositionLabel;
    private Label objPositionLabel;
    private TextField newHeightTextField;
    private TextField objAmountTextField;
    public static String currentMapFileName = "m50_50.jm2";
    public static Map<String, Integer> underlayMap;
    public static Map<String, Object> overlayMap;
    public static Map<String, Object> npcMap;
    public static Map<String, Object> objMap;
    public static Map<Integer, Image> shapeImages;
    public static int currentLevel = 0;
    private static MapData currentMapData;
    public static World world;
    public static World3D world3D;
    public static OpenGLRenderer renderer;
    private final BlockingQueue<Runnable> glQueue = new LinkedBlockingQueue<>();
    public static int[] distance;
    public static Integer selectedOverlayID = 0;
    public static Integer selectedUnderlayID = 0;
    public static Integer selectedShape = -1;
    public static Integer selectedFlag = -1;
    public static Label currentMapLabel;
    private Label tilePositionLabel;
    private Label tileOverlayLabel;
    private Label tileUnderlayLabel;
    private Label tileHeightLabel;
    private Label tileFlagLabel;
    private Label tileShapeLabel;
    private Label tileRotationLabel;
    private Label tileTextureLabel;
    private Label locDetailsLabel;
    private Label objDetailsLabel;
    private Label npcDetailsLabel;
    private Set<Integer> hoveredTileTriangleIndices = new HashSet<>();
    private final TextureManager textureManager = new TextureManager();
    private VertexDataHandler vertexDataHandler = new VertexDataHandler();
    private final ModelViewer modelViewer = new ModelViewer(280, 300);
    private ModelViewerSelector modelViewerSelector;
    private int selectedRotation = -1;
    private int selectedLocRotation;
    private int selectedLocShape = 10;
    private int selectedNpcId = -1;
    private int selectedObjId = -1;
    private static String serverDirectoryPath;
    private CopiedTileData copiedTileData = null;
    private final Deque<MapData> historyStack = new ArrayDeque<>();
    private static final int MAX_HISTORY_SIZE = 50;
    private int isHoveredVBO = -1;

    // =========================================================
    //  TILE INFO OVERLAY (rendered in the 3D GLFW window)
    // =========================================================
    private int overlayShaderProgram = 0;
    private int overlayVao = 0;
    private int overlayVbo = 0;
    private int overlayTexId = 0;
    private volatile boolean overlayDirty = true;
    private volatile boolean overlayEnabled = true;
    private int overlayTexW = 0, overlayTexH = 0;

    private static final String OVERLAY_VERT =
        "#version 330 core\n" +
        "layout(location=0) in vec2 aPos;\n" +
        "layout(location=1) in vec2 aUV;\n" +
        "out vec2 uv;\n" +
        "void main() { gl_Position = vec4(aPos, 0.0, 1.0); uv = aUV; }";

    private static final String OVERLAY_FRAG =
        "#version 330 core\n" +
        "in vec2 uv;\n" +
        "out vec4 FragColor;\n" +
        "uniform sampler2D tex;\n" +
        "void main() { FragColor = texture(tex, uv); }";

    // =========================================================
    //  EDITOR TOOL SYSTEM
    // =========================================================
    private enum EditorTool { SELECT, PAINT, FILL, ERASE }
    private EditorTool currentTool = EditorTool.SELECT;

    // Multi-tile selection (tile key = "x,z")
    private final Set<String> selectedTileCoords = new HashSet<>();

    // Drag paint / drag-select tracking
    private boolean isLeftMouseHeld = false;
    private String lastPaintedTileKey = null;
    private boolean hasSavedStateForCurrentDrag = false;

    // Rectangle drag-select (SELECT mode)
    private int dragSelectStartX = -1;
    private int dragSelectStartZ = -1;
    private boolean isDragSelecting = false;
    // Tiles that were already selected before the current drag started (for Shift+drag additive)
    private final Set<String> preExistingSelection = new HashSet<>();

    // Rectangle drag-paint (Shift+PAINT mode) — orange preview, applied on release
    private int dragPaintStartX = -1;
    private int dragPaintStartZ = -1;
    private boolean isDragPainting = false;          // true ONLY for Shift+drag rect-fill
    private final Set<String> paintPreviewTiles = new HashSet<>();

    // Status bar JavaFX labels
    private Label statusPosLabel;
    private Label statusToolLabel;
    private Label statusSelLabel;

    // =========================================================
    //  BRUSH SYSTEM
    // =========================================================
    private enum BrushShape { SINGLE, PLUS, CIRCLE }
    private BrushShape currentBrush = BrushShape.SINGLE;
    private int brushRadius = 3;    // tiles, for CIRCLE brush
    private Label brushSizeLabel;   // JavaFX label showing current radius

    // =========================================================
    //  MULTI-TILE COPY / PASTE REGION
    // =========================================================
    // key = "relX,relZ" (relative to bounding-box top-left of the copied selection)
    private Map<String, CopiedTileData> copiedRegion = null;

    // =========================================================
    //  DRAG ENTITY PLACEMENT  (L/N/O + drag)
    // =========================================================
    private String lastLocDragKey = null;
    private String lastNpcDragKey = null;
    private String lastObjDragKey = null;

    // =========================================================
    //  PERSISTENT PREFERENCES  (~/.lostcityeditor.properties)
    // =========================================================
    private static final File PREFS_FILE =
            new File(System.getProperty("user.home"), ".lostcityeditor.properties");
    private static Properties editorPrefs;

    private static Properties getPrefs() {
        if (editorPrefs == null) {
            editorPrefs = new Properties();
            if (PREFS_FILE.exists()) {
                try (FileInputStream fis = new FileInputStream(PREFS_FILE)) {
                    editorPrefs.load(fis);
                } catch (IOException ignored) {}
            }
        }
        return editorPrefs;
    }

    private static void savePrefs() {
        try (FileOutputStream fos = new FileOutputStream(PREFS_FILE)) {
            editorPrefs.store(fos, "LostCity Map Editor Preferences");
        } catch (IOException ignored) {}
    }

    // =========================================================

    private String buildTileKey(int x, int z) {
        return x + "," + z;
    }

    /** Rebuild paintPreviewTiles to be the rectangle [dragPaintStartX..curX] × [dragPaintStartZ..curZ]. */
    private void updateRectPaintPreview(int curX, int curZ) {
        int x0 = Math.min(dragPaintStartX, curX);
        int x1 = Math.max(dragPaintStartX, curX);
        int z0 = Math.min(dragPaintStartZ, curZ);
        int z1 = Math.max(dragPaintStartZ, curZ);

        paintPreviewTiles.clear();
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                paintPreviewTiles.add(buildTileKey(x, z));
    }

    /** Returns the set of tile keys covered by the current brush centred at (cx, cz). */
    private Set<String> getBrushTiles(int cx, int cz) {
        Set<String> tiles = new HashSet<>();
        switch (currentBrush) {
            case SINGLE -> tiles.add(buildTileKey(cx, cz));
            case PLUS -> {
                for (int[] d : new int[][]{{0,0},{1,0},{-1,0},{0,1},{0,-1}}) {
                    int x = cx + d[0], z = cz + d[1];
                    if (x >= 0 && x < REGION_SIZE && z >= 0 && z < REGION_SIZE)
                        tiles.add(buildTileKey(x, z));
                }
            }
            case CIRCLE -> {
                for (int dx = -brushRadius; dx <= brushRadius; dx++)
                    for (int dz = -brushRadius; dz <= brushRadius; dz++)
                        if (dx * dx + dz * dz <= brushRadius * brushRadius) {
                            int x = cx + dx, z = cz + dz;
                            if (x >= 0 && x < REGION_SIZE && z >= 0 && z < REGION_SIZE)
                                tiles.add(buildTileKey(x, z));
                        }
            }
        }
        return tiles;
    }

    /** Rebuild selectedTileCoords to be the rectangle [startX..curX] × [startZ..curZ],
     *  optionally unioned with preExistingSelection (for Shift+drag). */
    private void updateRectSelection(int curX, int curZ, boolean additive) {
        int x0 = Math.min(dragSelectStartX, curX);
        int x1 = Math.max(dragSelectStartX, curX);
        int z0 = Math.min(dragSelectStartZ, curZ);
        int z1 = Math.max(dragSelectStartZ, curZ);

        selectedTileCoords.clear();
        if (additive) selectedTileCoords.addAll(preExistingSelection);

        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                selectedTileCoords.add(buildTileKey(x, z));
            }
        }
    }

    private void updateHoveredTriangle(double mouseX, double mouseY) {
        hoveredTileTriangleIndices.clear();

        // Only update brush-hover preview when NOT in an active rect-drag-paint
        if (!isDragPainting) paintPreviewTiles.clear();

        newTriangle foundTriangle = pickTriangle((int) mouseX, (int) mouseY);
        if (foundTriangle != null) {
            int tileX = foundTriangle.tileData.tileX;
            int tileZ = foundTriangle.tileData.tileZ;
            for (int i = 0; i < triangleList.size(); i++) {
                newTriangle triangle = triangleList.get(i);
                if (triangle.tileData.tileX == tileX && triangle.tileData.tileZ == tileZ) {
                    hoveredTileTriangleIndices.add(i);
                }
            }
            // Show brush footprint as orange preview in PAINT / ERASE mode (and Ctrl-drag hint)
            if (!isDragPainting
                    && (currentTool == EditorTool.PAINT || currentTool == EditorTool.ERASE)) {
                paintPreviewTiles.addAll(getBrushTiles(tileX, tileZ));
            }
        }

        updateHoveredVBO();
    }

    /**
     * Encodes per-tile visual state into the isHovered VBO.
     *   0 = normal
     *   1 = hovered
     *   2 = selected (blue)
     *   3 = hovered + selected
     *   4 = paint-preview (orange)
     *   5 = hovered + paint-preview
     * Priority: paint-preview > selected > hover
     */
    private void updateHoveredVBO() {
        if (vao == 0 || triangleList == null) return;

        float[] stateData = new float[triangleList.size() * 3];
        for (int i = 0; i < triangleList.size(); i++) {
            newTriangle tri = triangleList.get(i);
            String key = buildTileKey(tri.tileData.tileX, tri.tileData.tileZ);
            boolean isHov  = hoveredTileTriangleIndices.contains(i);
            boolean isSel  = selectedTileCoords.contains(key);
            boolean isPrev = paintPreviewTiles.contains(key);

            float val;
            if (isPrev)     val = isHov ? 5.0f : 4.0f;
            else if (isSel) val = isHov ? 3.0f : 2.0f;
            else            val = isHov ? 1.0f : 0.0f;

            stateData[i * 3]     = val;
            stateData[i * 3 + 1] = val;
            stateData[i * 3 + 2] = val;
        }

        glBindVertexArray(vao);

        if (isHoveredVBO == -1) {
            isHoveredVBO = glGenBuffers();
        }

        glBindBuffer(GL_ARRAY_BUFFER, isHoveredVBO);

        FloatBuffer buf = BufferUtils.createFloatBuffer(stateData.length);
        buf.put(stateData).flip();
        glBufferData(GL_ARRAY_BUFFER, buf, GL_DYNAMIC_DRAW);

        glVertexAttribPointer(5, 1, GL_FLOAT, false, Float.BYTES, 0);
        glEnableVertexAttribArray(5);

        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    private void updateCurrentMapLabel(String mapFileName) {
        Platform.runLater(() -> {
            if (currentMapLabel != null) {
                currentMapLabel.setText(mapFileName);
            }
        });
    }

    // =========================================================
    //  PAINT / FILL / ERASE OPERATIONS
    // =========================================================

    /** Apply current paint settings to a single tile coordinate. */
    private void applyPaintToTileCoord(int tileX, int tileZ) {
        if (currentMapData == null) return;
        if (tileX < 0 || tileX >= REGION_SIZE || tileZ < 0 || tileZ >= REGION_SIZE) return;

        TileData existing = currentMapData.mapTiles[currentLevel][tileX][tileZ];
        TileData newTile = new TileData(currentLevel, tileX, tileZ);

        if (currentTool == EditorTool.ERASE) {
            // Erase removes overlay; keeps underlay and height
            newTile.underlay = (existing != null) ? existing.underlay : null;
            newTile.overlay = null;
            newTile.height = (existing != null) ? existing.height : 0;
            newTile.perlin = existing != null && existing.perlin;
            newTile.flag = (existing != null) ? existing.flag : null;
        } else {
            // PAINT mode
            if (selectedOverlayID == null || selectedOverlayID == -1) {
                newTile.overlay = null;
            } else if (selectedOverlayID == 0) {
                newTile.overlay = (existing != null) ? existing.overlay : null;
            } else {
                newTile.overlay = new OverlayData(selectedOverlayID);
            }

            if (selectedUnderlayID == null || selectedUnderlayID == -1) {
                newTile.underlay = null;
            } else if (selectedUnderlayID == 0) {
                newTile.underlay = (existing != null) ? existing.underlay : null;
            } else {
                newTile.underlay = new UnderlayData(selectedUnderlayID);
            }

            // Height: apply if field is non-empty
            boolean heightSet = false;
            if (newHeightTextField != null && newHeightTextField.getText() != null
                    && !newHeightTextField.getText().isEmpty()) {
                try {
                    double h = Double.parseDouble(newHeightTextField.getText());
                    if (h == 0 && currentLevel == 0) {
                        int bx = 0, by = 0;
                        Pattern p = Pattern.compile("m(\\d+)_(\\d+)\\.jm2");
                        Matcher m = p.matcher(currentMapFileName);
                        if (m.find()) {
                            bx = Integer.parseInt(m.group(1));
                            by = Integer.parseInt(m.group(2));
                        }
                        int wx = newTile.x + bx + 932731;
                        int wz = newTile.z + by + 556238;
                        newTile.perlin = true;
                        newTile.height = World.perlinNoise(wx, wz) * -8;
                    } else {
                        newTile.height = (int) Math.floor(h) * -8;
                    }
                    heightSet = true;
                } catch (NumberFormatException ignored) {}
            }
            if (!heightSet) {
                newTile.height = (existing != null) ? existing.height : 0;
                newTile.perlin = existing != null && existing.perlin;
            }

            if (newTile.overlay != null) {
                if (selectedRotation == -1) {
                    newTile.rotation = (existing != null) ? existing.rotation : null;
                } else if (selectedRotation == 0) {
                    newTile.rotation = null;
                } else {
                    newTile.rotation = selectedRotation / 90;
                }
                newTile.shape = (selectedShape == -1)
                        ? ((existing != null) ? existing.shape : null)
                        : selectedShape;
                newTile.flag = (selectedFlag == -1)
                        ? ((existing != null) ? existing.flag : null)
                        : selectedFlag;
            }
        }

        currentMapData.mapTiles[currentLevel][tileX][tileZ] = newTile;
    }

    /** BFS flood fill from (startX, startZ) — matches tiles by underlay ID. */
    private void floodFill(int startX, int startZ) {
        if (currentMapData == null) return;

        TileData startTile = currentMapData.mapTiles[currentLevel][startX][startZ];
        Integer sourceUnderlayId = (startTile != null && startTile.underlay != null)
                ? startTile.underlay.id : null;

        Set<String> visited = new HashSet<>();
        Queue<int[]> queue = new LinkedList<>();
        queue.add(new int[]{startX, startZ});

        while (!queue.isEmpty()) {
            int[] pos = queue.poll();
            int x = pos[0], z = pos[1];
            String key = buildTileKey(x, z);

            if (visited.contains(key)) continue;
            if (x < 0 || x >= REGION_SIZE || z < 0 || z >= REGION_SIZE) continue;

            TileData tile = currentMapData.mapTiles[currentLevel][x][z];
            Integer tileUnderlayId = (tile != null && tile.underlay != null) ? tile.underlay.id : null;

            if (!java.util.Objects.equals(tileUnderlayId, sourceUnderlayId)) continue;

            visited.add(key);
            applyPaintToTileCoord(x, z);

            queue.add(new int[]{x + 1, z});
            queue.add(new int[]{x - 1, z});
            queue.add(new int[]{x, z + 1});
            queue.add(new int[]{x, z - 1});
        }

        Platform.runLater(() -> {
            drawNewMap(currentMapData);
            updateTileInspector();
        });
        updateStatusBar();
    }

    /** Apply current paint settings to every tile in the selection set. */
    private void applyToAllSelected() {
        if (selectedTileCoords.isEmpty() || currentMapData == null) return;
        saveStateBeforeChange();
        for (String key : selectedTileCoords) {
            String[] parts = key.split(",");
            applyPaintToTileCoord(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
        }
        Platform.runLater(() -> {
            drawNewMap(currentMapData);
            updateTileInspector();
        });
        updateStatusBar();
    }

    private void updateStatusBar() {
        Platform.runLater(() -> {
            if (statusPosLabel != null) {
                if (selectedTile != null) {
                    statusPosLabel.setText(String.format("X=%d  Z=%d  Lvl=%d",
                            selectedTile.x, selectedTile.z, selectedTile.level));
                } else {
                    statusPosLabel.setText("No tile selected");
                }
            }
            if (statusToolLabel != null) {
                statusToolLabel.setText("Tool: " + currentTool.name());
            }
            if (statusSelLabel != null) {
                statusSelLabel.setText("Sel: " + selectedTileCoords.size());
            }
        });
    }

    // =========================================================
    //  MAP REDRAW
    // =========================================================

    public void drawMapLevel() {
        enqueueGLTask(() -> {
            newTriangle.clearCollectedTriangles();
            world = new World(REGION_SIZE, REGION_SIZE);
            world.loadGround(currentMapData);
            world3D = new World3D(world.levelHeightmap, REGION_SIZE, LEVELS, REGION_SIZE);
            world.loadLocations(world3D, currentMapData);
            world.loadNpcs(world3D, currentMapData);
            world.loadObjs(world3D, currentMapData);
            world.build(world3D);
            world3D.draw(currentLevel);
            List<newTriangle> tl = getTriangles();
            setTriangles(tl);
            setupVertexDataWithTriangles(tl);
        });
    }

    private newTriangle pickTriangle(int mouseX, int mouseY) {
        float x = (2.0f * mouseX) / glWindowW - 1.0f;
        float y = 1.0f - (2.0f * mouseY) / glWindowH;

        Matrix4f projection = new Matrix4f().perspective(
                (float) Math.toRadians(camera.getZoom()),
                (float) glWindowW / glWindowH, 0.1f, 15000.0f);
        Matrix4f view = camera.getViewMatrix();
        Matrix4f inverse = new Matrix4f();
        projection.mul(view, inverse);
        inverse.mul(new Matrix4f().identity());
        inverse.invert();

        Vector4f nearPt = inverse.transform(new Vector4f(x, y, -1.0f, 1.0f));
        Vector4f farPt  = inverse.transform(new Vector4f(x, y,  1.0f, 1.0f));
        nearPt.div(nearPt.w);
        farPt.div(farPt.w);

        Vector3f ro = new Vector3f(nearPt.x, nearPt.y, nearPt.z);
        Vector3f rd = new Vector3f(farPt.x - nearPt.x, farPt.y - nearPt.y, farPt.z - nearPt.z).normalize();

        for (newTriangle triangle : triangleList) {
            Vector3f v0 = new Vector3f(triangle.vertices[0], triangle.vertices[1], triangle.vertices[2]);
            Vector3f v1 = new Vector3f(triangle.vertices[3], triangle.vertices[4], triangle.vertices[5]);
            Vector3f v2 = new Vector3f(triangle.vertices[6], triangle.vertices[7], triangle.vertices[8]);
            Vector3f e1 = new Vector3f(v1).sub(v0);
            Vector3f e2 = new Vector3f(v2).sub(v0);
            Vector3f h  = new Vector3f(rd).cross(e2);
            float a = e1.dot(h);
            if (a > -0.00001f && a < 0.00001f) continue;
            float f = 1.0f / a;
            Vector3f s = new Vector3f(ro).sub(v0);
            float u = f * s.dot(h);
            if (u < 0.0f || u > 1.0f) continue;
            Vector3f q = new Vector3f(s).cross(e1);
            float v = f * rd.dot(q);
            if (v < 0.0f || u + v > 1.0f) continue;
            float t = f * e2.dot(q);
            if (t > 0.00001f) return triangle;
        }
        return null;
    }

    public void drawNewMap(MapData mapData) {
        enqueueGLTask(() -> {
            world = new World(REGION_SIZE, REGION_SIZE);
            world.loadGround(mapData);
            world3D = new World3D(world.levelHeightmap, REGION_SIZE, LEVELS, REGION_SIZE);
            if (locCheckbox == null || locCheckbox.isSelected()) world.loadLocations(world3D, mapData);
            if (npcCheckbox == null || npcCheckbox.isSelected()) world.loadNpcs(world3D, mapData);
            if (objCheckbox == null || objCheckbox.isSelected()) world.loadObjs(world3D, mapData);
            world.build(world3D);
            newTriangle.clearCollectedTriangles();
            world3D.draw(currentLevel);
            List<newTriangle> tl = getTriangles();
            setTriangles(tl);
            setupVertexDataWithTriangles(tl);
        });
    }

    public void enqueueGLTask(Runnable task) {
        glQueue.add(task);
    }

    // =========================================================
    //  JAVAFX UI SETUP
    // =========================================================

    public void setupJavaFXUI() {
        JFrame frame = new JFrame("LostCity Map Editor");
        fxPanel = new JFXPanel();
        frame.add(fxPanel);
        frame.setSize(JFXPANEL_W, JFXPANEL_H);
        frame.setVisible(true);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Platform.runLater(() -> {
            // ---- Data lists ----
            ObservableList<String> mapFiles = MapDataLoader.getJM2Files(serverDirectoryPath + "/maps/");

            ObservableList<String> underlayNames = FXCollections.observableArrayList(underlayMap.keySet());
            underlayNames.sort(String::compareTo);
            underlayNames.add(0, "Clear");
            underlayNames.add(0, "Original");

            ObservableList<String> overlayNames = FXCollections.observableArrayList(overlayMap.keySet());
            overlayNames.sort(String::compareTo);
            overlayNames.add(0, "Clear");
            overlayNames.add(0, "Original");

            // ---- Toolbar ----
            HBox toolbar = buildToolbar();

            // ---- Left Sidebar: Map Browser ----
            VBox sidebar = buildSidebar(mapFiles);

            // ---- Right: Tabbed Inspector ----
            TabPane inspector = buildInspectorPane(underlayNames, overlayNames);

            // ---- Status Bar ----
            HBox statusBar = buildStatusBar();

            // ---- Root layout ----
            BorderPane root = new BorderPane();
            root.setTop(toolbar);
            root.setLeft(sidebar);
            root.setCenter(inspector);
            root.setBottom(statusBar);

            Scene scene = new Scene(root, JFXPANEL_W, JFXPANEL_H);
            try {
                String css = OpenGLRenderer.class.getResource("/dark-theme.css").toExternalForm();
                scene.getStylesheets().add(css);
            } catch (Exception e) {
                System.err.println("Could not load dark-theme.css: " + e.getMessage());
            }
            fxPanel.setScene(scene);
            updateStatusBar();
        });
    }

    // ----- Toolbar -----
    private HBox buildToolbar() {
        // Tool buttons
        ToggleGroup toolGroup = new ToggleGroup();
        ToggleButton btnSelect = new ToggleButton("⬚ Select");
        ToggleButton btnPaint  = new ToggleButton("✏ Paint");
        ToggleButton btnFill   = new ToggleButton("⬛ Fill");
        ToggleButton btnErase  = new ToggleButton("✕ Erase");

        btnSelect.getStyleClass().add("tool-select");
        btnPaint.getStyleClass().add("tool-paint");
        btnFill.getStyleClass().add("tool-fill");
        btnErase.getStyleClass().add("tool-erase");

        for (ToggleButton b : new ToggleButton[]{btnSelect, btnPaint, btnFill, btnErase})
            b.setToggleGroup(toolGroup);
        btnSelect.setSelected(true);

        Tooltip.install(btnSelect, new Tooltip("Select tiles (click or shift+click)\nDrag to rectangle-select"));
        Tooltip.install(btnPaint,  new Tooltip("Paint: click or drag to apply settings\nCtrl+Click also works in any mode"));
        Tooltip.install(btnFill,   new Tooltip("Flood fill from clicked tile\n(matches underlay type)"));
        Tooltip.install(btnErase,  new Tooltip("Erase overlay (click or drag)"));

        btnSelect.setOnAction(e -> { currentTool = EditorTool.SELECT; updateStatusBar(); });
        btnPaint.setOnAction(e  -> { currentTool = EditorTool.PAINT;  updateStatusBar(); });
        btnFill.setOnAction(e   -> { currentTool = EditorTool.FILL;   updateStatusBar(); });
        btnErase.setOnAction(e  -> { currentTool = EditorTool.ERASE;  updateStatusBar(); });

        // Level selectors
        Label lvlLbl = new Label("Level:");
        ToggleGroup lvlGroup = new ToggleGroup();
        HBox lvlBox = new HBox(3);
        for (int i = 0; i < LEVELS; i++) {
            ToggleButton lb = new ToggleButton(String.valueOf(i));
            lb.setToggleGroup(lvlGroup);
            lb.setUserData(i);
            lb.setPrefWidth(32);
            if (i == 0) lb.setSelected(true);
            int lvl = i;
            lb.setOnAction(e -> {
                currentLevel = lvl;
                selectedTileCoords.clear();
                if (currentMapData != null) {
                    historyStack.clear();
                    drawMapLevel();
                }
                updateStatusBar();
            });
            lvlBox.getChildren().add(lb);
        }

        // Display checkboxes
        locCheckbox = new CheckBox("Locs");
        npcCheckbox = new CheckBox("NPCs");
        objCheckbox = new CheckBox("Objs");
        CheckBox hudCheckbox = new CheckBox("HUD");
        locCheckbox.setSelected(true);
        npcCheckbox.setSelected(true);
        objCheckbox.setSelected(true);
        hudCheckbox.setSelected(true);
        Tooltip.install(hudCheckbox, new Tooltip("Show/hide the tile info overlay in the 3D viewer"));

        locCheckbox.setOnAction(e -> { if (currentMapData != null) drawNewMap(currentMapData); });
        npcCheckbox.setOnAction(e -> { if (currentMapData != null) drawNewMap(currentMapData); });
        objCheckbox.setOnAction(e -> { if (currentMapData != null) drawNewMap(currentMapData); });
        hudCheckbox.setOnAction(e -> overlayEnabled = hudCheckbox.isSelected());

        // Undo / Export
        Button undoBtn = new Button("↩ Undo");
        undoBtn.setOnAction(e -> Platform.runLater(this::performUndo));

        Button exportBtn = new Button("⬆ Export");
        exportBtn.setOnAction(e -> MapDataLoader.exportMap(currentMapData, currentMapFileName, serverDirectoryPath));

        // Current map label
        currentMapLabel = new Label(currentMapFileName);
        currentMapLabel.setStyle("-fx-text-fill: #7ec8f0; -fx-font-size: 11px;");

        // Keyboard shortcuts hint
        Label hints = new Label("WASD=pan  Q/E=zoom  RMB=rotate  Shift+click=multisel  Ctrl+C/V=copy/paste  L/N/O+drag=place entities along path");
        hints.setStyle("-fx-text-fill: #555; -fx-font-size: 10px;");

        HBox row1 = new HBox(6, btnSelect, btnPaint, btnFill, btnErase,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                lvlLbl, lvlBox,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                locCheckbox, npcCheckbox, objCheckbox, hudCheckbox,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                undoBtn, exportBtn,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                currentMapLabel);
        row1.setAlignment(Pos.CENTER_LEFT);

        // ---- Brush row ----
        Label brushLbl = new Label("Brush:");
        brushLbl.setStyle("-fx-text-fill: #aaa; -fx-font-size: 11px;");

        ToggleGroup brushGroup = new ToggleGroup();
        ToggleButton btnBrush1    = new ToggleButton("1×1");
        ToggleButton btnBrushPlus = new ToggleButton("✚ Plus");
        ToggleButton btnBrushCirc = new ToggleButton("⬤ Circle");
        for (ToggleButton b : new ToggleButton[]{btnBrush1, btnBrushPlus, btnBrushCirc})
            b.setToggleGroup(brushGroup);
        btnBrush1.setSelected(true);
        Tooltip.install(btnBrush1,    new Tooltip("Single tile brush"));
        Tooltip.install(btnBrushPlus, new Tooltip("Plus shape: centre + 4 neighbours (5 tiles)"));
        Tooltip.install(btnBrushCirc, new Tooltip("Circular brush — use slider to set radius"));

        brushSizeLabel = new Label("r=" + brushRadius);
        brushSizeLabel.setStyle("-fx-text-fill: #aaa; -fx-font-size: 11px;");
        brushSizeLabel.setVisible(false);

        Slider radiusSlider = new Slider(1, 12, brushRadius);
        radiusSlider.setMajorTickUnit(1);
        radiusSlider.setSnapToTicks(true);
        radiusSlider.setShowTickMarks(false);
        radiusSlider.setPrefWidth(110);
        radiusSlider.setVisible(false);
        radiusSlider.setStyle("-fx-padding: 0;");
        radiusSlider.valueProperty().addListener((obs, ov, nv) -> {
            brushRadius = nv.intValue();
            brushSizeLabel.setText("r=" + brushRadius);
        });

        btnBrush1.setOnAction(e    -> { currentBrush = BrushShape.SINGLE; radiusSlider.setVisible(false); brushSizeLabel.setVisible(false); });
        btnBrushPlus.setOnAction(e -> { currentBrush = BrushShape.PLUS;   radiusSlider.setVisible(false); brushSizeLabel.setVisible(false); });
        btnBrushCirc.setOnAction(e -> { currentBrush = BrushShape.CIRCLE; radiusSlider.setVisible(true);  brushSizeLabel.setVisible(true);  });

        Label ctrlHint = new Label("Ctrl+drag = quick paint  |  Shift+drag (Paint) = rect fill  |  Enter = paint selection");
        ctrlHint.setStyle("-fx-text-fill: #555; -fx-font-size: 10px;");

        HBox row2 = new HBox(6, brushLbl, btnBrush1, btnBrushPlus, btnBrushCirc,
                brushSizeLabel, radiusSlider,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                ctrlHint);
        row2.setAlignment(Pos.CENTER_LEFT);

        VBox toolbar = new VBox(2, row1, row2, hints);
        toolbar.setId("toolbar");
        toolbar.setPadding(new Insets(5, 8, 5, 8));
        return new HBox(toolbar);
    }

    // ----- Left Sidebar: Map Browser -----
    private VBox buildSidebar(ObservableList<String> mapFiles) {
        Label mapsHeader = new Label("MAPS");
        mapsHeader.getStyleClass().add("section-header");

        // Filterable map list
        FilteredList<String> filteredMaps = new FilteredList<>(mapFiles, s -> true);
        TextField mapSearch = new TextField();
        mapSearch.setPromptText("Search maps...");
        mapSearch.textProperty().addListener((obs, ov, nv) -> {
            String q = (nv == null) ? "" : nv.trim().toLowerCase();
            filteredMaps.setPredicate(s -> q.isEmpty() || s.toLowerCase().contains(q));
        });

        ListView<String> mapListView = new ListView<>(filteredMaps);
        VBox.setVgrow(mapListView, Priority.ALWAYS);
        mapListView.setMaxHeight(Double.MAX_VALUE);

        mapListView.getSelectionModel().selectedItemProperty().addListener((obs, ov, nv) -> {
            if (nv != null) {
                currentMapFileName = nv;
                updateCurrentMapLabel(currentMapFileName);
                // Save last used map to prefs
                getPrefs().setProperty("lastMapFile", nv);
                savePrefs();
                currentMapData = MapDataTransformer.parseJM2File(
                        serverDirectoryPath + "/maps/" + currentMapFileName);
                historyStack.clear();
                selectedTileCoords.clear();
                Platform.runLater(() -> {
                    drawNewMap(currentMapData);
                    selectedTile = null;
                    overlayDirty = true;
                    updateTileInspector();
                    updateLocInspector();
                    updateNpcInspector();
                    updateObjInspector();
                    updateStatusBar();
                });
            }
        });

        // "Reopen Last Map" button — only shown when a last map is stored
        String lastMap = getPrefs().getProperty("lastMapFile");
        Button reopenBtn = new Button("↩ Reopen: " + (lastMap != null ? lastMap : "none"));
        reopenBtn.setMaxWidth(Double.MAX_VALUE);
        reopenBtn.setDisable(lastMap == null);
        reopenBtn.setTooltip(new Tooltip(lastMap != null
                ? "Click to load " + lastMap
                : "No previously opened map found"));
        reopenBtn.setOnAction(e -> {
            String lm = getPrefs().getProperty("lastMapFile");
            if (lm == null) return;
            // Select it in the list (which triggers the listener above and loads it)
            ObservableList<String> items = mapListView.getItems();
            int idx = items.indexOf(lm);
            if (idx >= 0) {
                mapListView.getSelectionModel().select(idx);
                mapListView.scrollTo(idx);
            } else {
                JOptionPane.showMessageDialog(null,
                        "Map '" + lm + "' not found in current server directory.",
                        "Map not found", JOptionPane.WARNING_MESSAGE);
            }
        });

        VBox sidebar = new VBox(6, mapsHeader, reopenBtn, mapSearch, mapListView);
        sidebar.setId("sidebar");
        sidebar.setPadding(new Insets(8));
        sidebar.setPrefWidth(220);
        VBox.setVgrow(mapListView, Priority.ALWAYS);
        return sidebar;
    }

    // ----- Right Tabbed Inspector -----
    private TabPane buildInspectorPane(ObservableList<String> underlayNames,
                                       ObservableList<String> overlayNames) {
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setId("inspectorPane");

        tabs.getTabs().addAll(
                buildTileTab(underlayNames, overlayNames),
                buildLocsTab(),
                buildNpcsTab(),
                buildObjsTab()
        );
        return tabs;
    }

    // ---- Tile Inspector Tab ----
    private Tab buildTileTab(ObservableList<String> underlayNames,
                             ObservableList<String> overlayNames) {
        // Current tile info labels
        tilePositionLabel = new Label("Position: —");
        tileOverlayLabel  = new Label("Overlay: —");
        tileUnderlayLabel = new Label("Underlay: —");
        tileHeightLabel   = new Label("Height: —");
        tileFlagLabel     = new Label("Flag: —");
        tileShapeLabel    = new Label("Shape: —");
        tileRotationLabel = new Label("Rotation: —");
        tileTextureLabel  = new Label("Texture: —");

        for (Label l : new Label[]{tilePositionLabel, tileOverlayLabel, tileUnderlayLabel,
                tileHeightLabel, tileFlagLabel, tileShapeLabel, tileRotationLabel, tileTextureLabel}) {
            l.getStyleClass().add("detail-value");
            l.setWrapText(true);
        }

        Label infoHeader = new Label("CURRENT TILE");
        infoHeader.getStyleClass().add("section-header");
        VBox infoBox = new VBox(3, infoHeader, tilePositionLabel, tileOverlayLabel,
                tileUnderlayLabel, tileHeightLabel, tileFlagLabel,
                tileShapeLabel, tileRotationLabel, tileTextureLabel);

        // --- Paint Settings ---
        Label paintHeader = new Label("PAINT SETTINGS");
        paintHeader.getStyleClass().add("section-header");
        Label hintLbl = new Label("Ctrl+Click  or  use Paint/Fill/Erase tool");
        hintLbl.getStyleClass().add("hint-label");

        // Underlay
        Label ulLbl = new Label("Underlay:");
        ulLbl.getStyleClass().add("section-header");
        FilteredList<String> filteredUnderlay = new FilteredList<>(underlayNames, s -> true);
        TextField ulSearch = new TextField();
        ulSearch.setPromptText("Search underlay...");
        ulSearch.textProperty().addListener((obs, ov, nv) -> {
            String q = (nv == null) ? "" : nv.trim().toLowerCase();
            filteredUnderlay.setPredicate(s -> q.isEmpty()
                    || s.equals("Original") || s.equals("Clear")
                    || s.toLowerCase().contains(q));
        });
        ListView<String> underlayListView = new ListView<>(filteredUnderlay);
        underlayListView.setPrefHeight(100);
        underlayListView.setCellFactory(param -> new ListCell<>() {
            private final Rectangle rect = new Rectangle(14, 14);
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                setText(item);
                Integer color = underlayMap.get(item);
                if (color != null) {
                    rect.setFill(Color.rgb((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF));
                    setGraphic(rect);
                } else {
                    setGraphic(null);
                }
            }
        });
        underlayListView.getSelectionModel().selectedItemProperty().addListener((obs, ov, nv) -> {
            if (nv == null || nv.equals("Original")) selectedUnderlayID = 0;
            else if (nv.equals("Clear")) selectedUnderlayID = -1;
            else selectedUnderlayID = findOverlayOrUnderlayIdByName(nv);
        });

        // Overlay
        Label olLbl = new Label("Overlay:");
        olLbl.getStyleClass().add("section-header");
        FilteredList<String> filteredOverlay = new FilteredList<>(overlayNames, s -> true);
        TextField olSearch = new TextField();
        olSearch.setPromptText("Search overlay...");
        olSearch.textProperty().addListener((obs, ov, nv) -> {
            String q = (nv == null) ? "" : nv.trim().toLowerCase();
            filteredOverlay.setPredicate(s -> q.isEmpty()
                    || s.equals("Original") || s.equals("Clear")
                    || s.toLowerCase().contains(q));
        });
        ListView<String> overlayListView = new ListView<>(filteredOverlay);
        overlayListView.setPrefHeight(100);
        overlayListView.setCellFactory(param -> new ListCell<>() {
            private final Rectangle rect = new Rectangle(14, 14);
            private final ImageView tv   = new ImageView();
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                setText(item);
                Map<String, Object> od = (Map<String, Object>) overlayMap.get(item);
                if (od != null) {
                    if (od.containsKey("rgb")) {
                        Integer c = (Integer) od.get("rgb");
                        if (c != null) {
                            rect.setFill(Color.rgb((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF));
                            setGraphic(rect);
                        } else { setGraphic(null); }
                    } else if (od.containsKey("texture")) {
                        Image img = TextureLoader.loadTextureImage(serverDirectoryPath, (String) od.get("texture"));
                        if (img != null) { tv.setImage(img); tv.setFitWidth(14); tv.setFitHeight(14); setGraphic(tv); }
                        else setGraphic(null);
                    } else { setGraphic(null); }
                } else { setGraphic(null); }
            }
        });
        overlayListView.getSelectionModel().selectedItemProperty().addListener((obs, ov, nv) -> {
            if (nv == null || nv.equals("Original")) selectedOverlayID = 0;
            else if (nv.equals("Clear")) selectedOverlayID = -1;
            else selectedOverlayID = findOverlayOrUnderlayIdByName(nv);
        });

        // Height
        Label heightLbl = new Label("Height (0=perlin):");
        heightLbl.getStyleClass().add("section-header");
        newHeightTextField = new TextField();
        newHeightTextField.setPromptText("e.g. 5 (leave blank = keep)");

        // Flag
        Label flagLbl = new Label("Flag:");
        flagLbl.getStyleClass().add("section-header");
        ObservableList<Integer> flagValues = FXCollections.observableArrayList(0, 1, 2, 4, 8, 16);
        ListView<Integer> flagListView = new ListView<>(flagValues);
        flagListView.setPrefHeight(110);
        flagListView.setCellFactory(param -> new ListCell<>() {
            @Override protected void updateItem(Integer item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                String desc = switch (item) {
                    case 0  -> "None";
                    case 1  -> "Unwalkable";
                    case 2  -> "Bridge";
                    case 4  -> "Remove roof";
                    case 8  -> "Render on level below";
                    case 16 -> "Don't draw on map";
                    default -> "";
                };
                setText(item + " — " + desc);
            }
        });
        flagListView.getSelectionModel().selectedItemProperty().addListener(
                (obs, ov, nv) -> { if (nv != null) selectedFlag = nv; });
        // Allow deselecting the current flag by clicking it again
        final int[] lastClickedFlagIdx = {-1};
        flagListView.setOnMouseClicked(event -> {
            int idx = flagListView.getSelectionModel().getSelectedIndex();
            if (idx >= 0 && idx == lastClickedFlagIdx[0]) {
                flagListView.getSelectionModel().clearSelection();
                selectedFlag = -1;
                lastClickedFlagIdx[0] = -1;
            } else {
                lastClickedFlagIdx[0] = idx;
            }
        });

        // Rotation
        Label rotLbl = new Label("Rotation:");
        rotLbl.getStyleClass().add("section-header");
        ToggleGroup rotGroup = new ToggleGroup();
        HBox rotBox = new HBox(8);
        for (Integer rot : new Integer[]{0, 90, 180, 270}) {
            RadioButton rb = new RadioButton(rot + "°");
            rb.setToggleGroup(rotGroup);
            rb.setUserData(rot);
            rotBox.getChildren().add(rb);
        }
        rotGroup.selectedToggleProperty().addListener((obs, ov, nv) -> {
            if (nv != null) selectedRotation = (Integer) nv.getUserData();
        });

        // Shape
        Label shapeLbl = new Label("Shape:");
        shapeLbl.getStyleClass().add("section-header");
        ObservableList<Integer> shapeValues = FXCollections.observableArrayList(
                IntStream.range(0, 12).boxed().collect(Collectors.toList()));
        shapeListView = new ListView<>(shapeValues);
        shapeListView.setPrefHeight(160);
        String[] shapeNames = TileOverlay.SHAPE_NAMES;
        shapeListView.setCellFactory(param -> new ListCell<>() {
            private final ImageView iv = new ImageView();
            { iv.setFitWidth(40); iv.setFitHeight(40); }
            @Override protected void updateItem(Integer item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                Image img = shapeImages.get(item);
                String name = (item >= 0 && item < shapeNames.length) ? shapeNames[item] : "Unknown";
                if (img != null) { iv.setImage(img); setGraphic(iv); } else setGraphic(null);
                setText(item + " — " + name);
            }
        });
        shapeListView.getSelectionModel().selectedItemProperty().addListener(
                (obs, ov, nv) -> { if (nv != null) selectedShape = nv; });

        // Apply to selection button — text is refreshed via updateStatusBar()
        Button applySelBtn = new Button("Apply to All Selected Tiles (0)");
        applySelBtn.getStyleClass().add("apply-btn");
        applySelBtn.setMaxWidth(Double.MAX_VALUE);
        applySelBtn.setOnAction(e -> applyToAllSelected());
        this.applySelButton = applySelBtn;

        Button clearSelBtn = new Button("Clear Selection");
        clearSelBtn.setOnAction(e -> {
            selectedTileCoords.clear();
            enqueueGLTask(this::updateHoveredVBO);
            updateStatusBar();
        });

        VBox paintBox = new VBox(5,
                paintHeader, hintLbl,
                new Separator(),
                ulLbl, ulSearch, underlayListView,
                olLbl, olSearch, overlayListView,
                heightLbl, newHeightTextField,
                flagLbl, flagListView,
                rotLbl, rotBox,
                shapeLbl, shapeListView,
                new Separator(),
                applySelBtn, clearSelBtn
        );

        VBox content = new VBox(8, infoBox, new Separator(), paintBox);
        content.setPadding(new Insets(8));

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: #2b2b2b;");

        Tab tab = new Tab("Tile", scroll);
        return tab;
    }

    // Store reference for dynamic text update
    private Button applySelButton;

    // ---- Locs Inspector Tab ----
    private Tab buildLocsTab() {
        // Current locs info
        locPositionLabel = new Label("Position: —");
        locDetailsLabel  = new Label("No tile selected.");
        locDetailsLabel.getStyleClass().add("detail-value");
        locDetailsLabel.setWrapText(true);

        Label infoHdr = new Label("LOCS ON TILE");
        infoHdr.getStyleClass().add("section-header");
        Button clearLocsBtn = new Button("Clear Locs (selected tiles)");
        clearLocsBtn.setMaxWidth(Double.MAX_VALUE);
        clearLocsBtn.setOnAction(e -> {
            Set<String> targets = !selectedTileCoords.isEmpty()
                    ? new HashSet<>(selectedTileCoords)
                    : (selectedTile != null ? Set.of(buildTileKey(selectedTile.x, selectedTile.z)) : Set.of());
            if (targets.isEmpty() || currentMapData == null) return;
            saveStateBeforeChange();
            Platform.runLater(() -> {
                for (String key : targets) {
                    String[] p = key.split(",");
                    currentMapData.removeLocData(currentLevel, Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                }
                drawNewMap(currentMapData);
                updateLocInspector();
            });
        });

        // Loc placement settings
        Label placeHdr = new Label("PLACE LOC  (L + Click)");
        placeHdr.getStyleClass().add("section-header");
        Label rotHdr = new Label("Rotation:");
        rotHdr.getStyleClass().add("section-header");
        ToggleGroup locRotGroup = new ToggleGroup();
        HBox locRotBox = new HBox(8);
        for (Integer rot : new Integer[]{0, 90, 180, 270}) {
            RadioButton rb = new RadioButton(rot + "°");
            rb.setToggleGroup(locRotGroup);
            rb.setUserData(rot);
            locRotBox.getChildren().add(rb);
        }
        locRotGroup.selectedToggleProperty().addListener((obs, ov, nv) -> {
            if (nv != null) selectedLocRotation = (Integer) nv.getUserData();
        });

        Label shapeHdr = new Label("Shape:");
        shapeHdr.getStyleClass().add("section-header");
        String[] locShapeNames = {
            "Wall Straight","Wall Diagonal Corner","Wall L","Wall Square Corner",
            "Wall Decor Straight No Offset","Wall Decor Straight Offset","Wall Decor Diagonal Offset",
            "Wall Decor Diagonal No Offset","Wall Decor Diagonal Both","Wall Diagonal",
            "Centrepiece Straight","Centrepiece Diagonal","Roof Straight",
            "Roof Diagonal With Roof Edge","Roof Diagonal","Roof L Concave","Roof L Convex",
            "Roof Flat","Roof Edge Straight","Roof Edge Diagonal Corner","Roof Edge L",
            "Roof Edge Square Corner","Ground Decor"
        };
        ObservableList<Integer> locShapeValues = FXCollections.observableArrayList();
        for (int i = 0; i <= 22; i++) locShapeValues.add(i);
        ListView<Integer> locShapeListView = new ListView<>(locShapeValues);
        locShapeListView.setPrefHeight(120);
        locShapeListView.setCellFactory(param -> new ListCell<>() {
            @Override protected void updateItem(Integer item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                String n = (item >= 0 && item < locShapeNames.length) ? locShapeNames[item] : "Unknown";
                setText(item + " — " + n);
            }
        });
        locShapeListView.getSelectionModel().selectedItemProperty().addListener((obs, ov, nv) -> {
            if (nv != null) {
                selectedLocShape = nv;
                modelViewerSelector.updateModel(selectedLocShape);
            }
        });

        // Model viewer
        Label modelHdr = new Label("MODEL PREVIEW");
        modelHdr.getStyleClass().add("section-header");
        modelViewerSelector = new ModelViewerSelector(modelViewer);
        modelViewerSelector.getModelListView().getSelectionModel().selectedItemProperty().addListener(
                (obs, ov, nv) -> {
                    if (nv != null) {
                        List<Integer> viable = FileLoader.getViableShapesForLoc(nv);
                        Platform.runLater(() -> {
                            locShapeValues.clear();
                            locShapeValues.addAll(viable);
                            if (!viable.isEmpty()) {
                                if (viable.contains(10)) {
                                    locShapeListView.getSelectionModel().select(Integer.valueOf(10));
                                    selectedLocShape = 10;
                                } else {
                                    locShapeListView.getSelectionModel().select(0);
                                    selectedLocShape = viable.get(0);
                                }
                                modelViewerSelector.updateModel(selectedLocShape);
                            }
                        });
                    }
                });
        SwingNode modelSwingNode = new SwingNode();
        Platform.runLater(() -> modelSwingNode.setContent(modelViewer));
        // SwingNode doesn't expose prefWidth/Height; size via a wrapper instead
        VBox modelSwingWrapper = new VBox(modelSwingNode);
        modelSwingWrapper.setPrefSize(280, 300);
        modelSwingWrapper.setMinSize(280, 300);

        VBox content = new VBox(6,
                infoHdr, locPositionLabel, locDetailsLabel, clearLocsBtn,
                new Separator(),
                placeHdr, rotHdr, locRotBox, shapeHdr, locShapeListView,
                new Separator(),
                modelHdr, modelViewerSelector, modelSwingWrapper
        );
        content.setPadding(new Insets(8));

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: #2b2b2b;");

        locInspector = new VBox(); // keep field reference
        return new Tab("Locs", scroll);
    }

    // ---- NPCs Inspector Tab ----
    private Tab buildNpcsTab() {
        npcPositionLabel = new Label("Position: —");
        npcDetailsLabel  = new Label("No tile selected.");
        npcDetailsLabel.getStyleClass().add("detail-value");
        npcDetailsLabel.setWrapText(true);

        Label infoHdr = new Label("NPCS ON TILE");
        infoHdr.getStyleClass().add("section-header");
        Button clearNpcsBtn = new Button("Clear NPCs (selected tiles)");
        clearNpcsBtn.setMaxWidth(Double.MAX_VALUE);
        clearNpcsBtn.setOnAction(e -> {
            Set<String> targets = !selectedTileCoords.isEmpty()
                    ? new HashSet<>(selectedTileCoords)
                    : (selectedTile != null ? Set.of(buildTileKey(selectedTile.x, selectedTile.z)) : Set.of());
            if (targets.isEmpty() || currentMapData == null) return;
            saveStateBeforeChange();
            Platform.runLater(() -> {
                for (String key : targets) {
                    String[] p = key.split(",");
                    currentMapData.removeNpcData(currentLevel, Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                }
                drawNewMap(currentMapData);
                updateNpcInspector();
            });
        });

        Label placeHdr = new Label("PLACE NPC  (N + Click)");
        placeHdr.getStyleClass().add("section-header");

        List<String> sortedNpcNames = new ArrayList<>(npcMap.keySet());
        Collections.sort(sortedNpcNames);
        ObservableList<String> npcObs = FXCollections.observableArrayList(sortedNpcNames);
        npcObs.add(0, "None");
        FilteredList<String> filteredNpcs = new FilteredList<>(npcObs, s -> true);
        TextField npcSearch = new TextField();
        npcSearch.setPromptText("Search NPCs...");
        npcSearch.textProperty().addListener((obs, ov, nv) -> {
            String q = (nv == null) ? "" : nv.trim().toLowerCase();
            filteredNpcs.setPredicate(s -> s == null ? false :
                    "None".equals(s) || q.isEmpty() || s.toLowerCase().contains(q));
        });
        ListView<String> npcListView = new ListView<>(filteredNpcs);
        npcListView.setPrefHeight(250);
        npcListView.getSelectionModel().select("None");
        npcListView.getSelectionModel().selectedItemProperty().addListener((obs, ov, nv) -> {
            if (nv == null || nv.equals("None")) {
                selectedNpcId = -1;
            } else {
                selectedNpcId = -1;
                for (Integer id : FileLoader.getNpcMap().keySet()) {
                    if (FileLoader.getNpcMap().get(id).equals(nv)) { selectedNpcId = id; break; }
                }
            }
        });

        npcInspector = new VBox(); // keep field reference
        VBox content = new VBox(6,
                infoHdr, npcPositionLabel, npcDetailsLabel, clearNpcsBtn,
                new Separator(),
                placeHdr, npcSearch, npcListView
        );
        content.setPadding(new Insets(8));

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: #2b2b2b;");
        return new Tab("NPCs", scroll);
    }

    // ---- Objects Inspector Tab ----
    private Tab buildObjsTab() {
        objPositionLabel = new Label("Position: —");
        objDetailsLabel  = new Label("No tile selected.");
        objDetailsLabel.getStyleClass().add("detail-value");
        objDetailsLabel.setWrapText(true);

        Label infoHdr = new Label("OBJECTS ON TILE");
        infoHdr.getStyleClass().add("section-header");
        Button clearObjsBtn = new Button("Clear Objects (selected tiles)");
        clearObjsBtn.setMaxWidth(Double.MAX_VALUE);
        clearObjsBtn.setOnAction(e -> {
            Set<String> targets = !selectedTileCoords.isEmpty()
                    ? new HashSet<>(selectedTileCoords)
                    : (selectedTile != null ? Set.of(buildTileKey(selectedTile.x, selectedTile.z)) : Set.of());
            if (targets.isEmpty() || currentMapData == null) return;
            saveStateBeforeChange();
            Platform.runLater(() -> {
                for (String key : targets) {
                    String[] p = key.split(",");
                    currentMapData.removeObjData(currentLevel, Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                }
                drawNewMap(currentMapData);
                updateObjInspector();
            });
        });

        Label placeHdr = new Label("PLACE OBJECT  (O + Click)");
        placeHdr.getStyleClass().add("section-header");
        Label amountLbl = new Label("Amount:");
        objAmountTextField = new TextField("1");
        objAmountTextField.setPrefWidth(80);

        List<String> sortedObjNames = new ArrayList<>(objMap.keySet());
        Collections.sort(sortedObjNames);
        ObservableList<String> objObs = FXCollections.observableArrayList(sortedObjNames);
        objObs.add(0, "None");
        FilteredList<String> filteredObjs = new FilteredList<>(objObs, s -> true);
        TextField objSearch = new TextField();
        objSearch.setPromptText("Search objects...");
        objSearch.textProperty().addListener((obs, ov, nv) -> {
            String q = (nv == null) ? "" : nv.trim().toLowerCase();
            filteredObjs.setPredicate(s -> s == null ? false :
                    "None".equals(s) || q.isEmpty() || s.toLowerCase().contains(q));
        });
        ListView<String> objListView = new ListView<>(filteredObjs);
        objListView.setPrefHeight(250);
        objListView.getSelectionModel().select("None");
        objListView.getSelectionModel().selectedItemProperty().addListener((obs, ov, nv) -> {
            if (nv == null || nv.equals("None")) {
                selectedObjId = -1;
            } else {
                selectedObjId = -1;
                for (Integer id : FileLoader.getObjMap().keySet()) {
                    if (FileLoader.getObjMap().get(id).equals(nv)) { selectedObjId = id; break; }
                }
            }
        });

        objInspector = new VBox(); // keep field reference
        VBox content = new VBox(6,
                infoHdr, objPositionLabel, objDetailsLabel, clearObjsBtn,
                new Separator(),
                placeHdr, amountLbl, objAmountTextField, objSearch, objListView
        );
        content.setPadding(new Insets(8));

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: #2b2b2b;");
        return new Tab("Objects", scroll);
    }

    // ---- Status Bar ----
    private HBox buildStatusBar() {
        statusPosLabel  = new Label("No tile selected");
        statusToolLabel = new Label("Tool: SELECT");
        statusSelLabel  = new Label("Sel: 0");

        for (Label l : new Label[]{statusPosLabel, statusToolLabel, statusSelLabel}) {
            l.setStyle("-fx-text-fill: #888; -fx-font-size: 11px;");
        }

        Label undoCountLbl = new Label();
        undoCountLbl.setStyle("-fx-text-fill: #666; -fx-font-size: 11px;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label copyHint = new Label("Ctrl+C=copy  Ctrl+V=paste  Ctrl+Z=undo");
        copyHint.setStyle("-fx-text-fill: #444; -fx-font-size: 10px;");

        HBox bar = new HBox(16, statusPosLabel, statusToolLabel, statusSelLabel, spacer, copyHint);
        bar.setId("statusbar");
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    // =========================================================
    //  INSPECTOR UPDATERS
    // =========================================================

    private void updateTileInspector() {
        Platform.runLater(() -> {
            if (selectedTile != null) {
                tilePositionLabel.setText(String.format("X=%d  Z=%d  Level=%d",
                        selectedTile.x, selectedTile.z, selectedTile.level));

                String olText = "Overlay: ";
                if (selectedTile.overlay == null) {
                    olText += "None";
                } else {
                    String name = FileLoader.getFloMap().get(selectedTile.overlay.id);
                    olText += selectedTile.overlay.id + (name != null ? " — " + name : "");
                }
                tileOverlayLabel.setText(olText);

                String ulText = "Underlay: ";
                if (selectedTile.underlay == null) {
                    ulText += "None";
                } else {
                    String name = FileLoader.getFloMap().get(selectedTile.underlay.id);
                    ulText += selectedTile.underlay.id + (name != null ? " — " + name : "");
                }
                tileUnderlayLabel.setText(ulText);

                if (selectedTile.perlin && selectedTile.level == 0) {
                    tileHeightLabel.setText("Height: Perlin");
                } else {
                    tileHeightLabel.setText("Height: " + (selectedTile.height / -8));
                }
                tileFlagLabel.setText("Flag: " + (selectedTile.flag != null ? selectedTile.flag : "None"));
                tileShapeLabel.setText("Shape: " + (selectedTile.shape != null ? selectedTile.shape : 0));
                tileRotationLabel.setText("Rotation: " + (selectedTile.rotation != null ? selectedTile.rotation * 90 : 0) + "°");
                tileTextureLabel.setText("Texture: " + (selectedTile.overlay != null && selectedTile.overlay.texture != null
                        ? selectedTile.overlay.texture : "None"));
            } else {
                tilePositionLabel.setText("Position: —");
                tileOverlayLabel.setText("Overlay: —");
                tileUnderlayLabel.setText("Underlay: —");
                tileHeightLabel.setText("Height: —");
                tileFlagLabel.setText("Flag: —");
                tileShapeLabel.setText("Shape: —");
                tileRotationLabel.setText("Rotation: —");
                tileTextureLabel.setText("Texture: —");
            }
            if (applySelButton != null) {
                applySelButton.setText("Apply to All Selected Tiles (" + selectedTileCoords.size() + ")");
            }
        });
    }

    public void updateLocInspector() {
        Platform.runLater(() -> {
            if (selectedTile != null) {
                locPositionLabel.setText(String.format("X=%d  Z=%d  Level=%d",
                        selectedTile.x, selectedTile.z, selectedTile.level));
                List<LocData> locs = currentMapData.getLocData(selectedTile.level, selectedTile.x, selectedTile.z);
                StringBuilder sb = new StringBuilder();
                if (!locs.isEmpty()) {
                    for (int i = 0; i < locs.size(); i++) {
                        LocData l = locs.get(i);
                        sb.append(String.format("Name: %s%nID: %d  Shape: %d  Rot: %d°%n",
                                FileLoader.getLocMap().get(l.id), l.id, l.shape, l.rotation * 90));
                        if (i < locs.size() - 1) sb.append("—————%n".formatted());
                    }
                } else {
                    sb.append("No locs on this tile.");
                }
                locDetailsLabel.setText(sb.toString());
            }
        });
    }

    public void updateNpcInspector() {
        Platform.runLater(() -> {
            if (selectedTile != null) {
                npcPositionLabel.setText(String.format("X=%d  Z=%d  Level=%d",
                        selectedTile.x, selectedTile.z, selectedTile.level));
                List<NpcData> npcs = currentMapData.getNpcData(selectedTile.level, selectedTile.x, selectedTile.z);
                StringBuilder sb = new StringBuilder();
                if (!npcs.isEmpty()) {
                    for (NpcData n : npcs)
                        sb.append(String.format("Name: %s  ID: %d%n", FileLoader.getNpcMap().get(n.id), n.id));
                } else {
                    sb.append("No NPCs on this tile.");
                }
                npcDetailsLabel.setText(sb.toString());
            }
        });
    }

    public void updateObjInspector() {
        Platform.runLater(() -> {
            if (selectedTile != null) {
                objPositionLabel.setText(String.format("X=%d  Z=%d  Level=%d",
                        selectedTile.x, selectedTile.z, selectedTile.level));
                List<ObjData> objs = currentMapData.getObjData(selectedTile.level, selectedTile.x, selectedTile.z);
                StringBuilder sb = new StringBuilder();
                if (!objs.isEmpty()) {
                    for (ObjData o : objs)
                        sb.append(String.format("Name: %s  ID: %d  Count: %d%n",
                                FileLoader.getObjMap().get(o.id), o.id, o.count));
                } else {
                    sb.append("No objects on this tile.");
                }
                objDetailsLabel.setText(sb.toString());
            }
        });
    }

    // =========================================================
    //  RUN / INIT / LOOP
    // =========================================================

    public void run() {
        setupJavaFXUI();
        init();
        Platform.runLater(() -> {
            JFrame frame = (JFrame) SwingUtilities.getWindowAncestor(fxPanel);
            if (frame != null) {
                Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
                int frameX = 0;
                int frameY = Math.max(0, (screen.height - frame.getHeight()) / 2);
                frame.setLocation(frameX, frameY);
                int windowY = Math.max(0, (screen.height - glWindowH) / 2);
                glfwSetWindowPos(window, frameX + frame.getWidth(), windowY);
            }
        });
        enableTextureRendering();
        setupVertexDataWithTriangles(triangleList);
        loop();

        glfwFreeCallbacks(window);
        glfwDestroyWindow(window);
        glfwTerminate();
        glfwSetErrorCallback(null).free();
    }

    private void init() {
        GLFWErrorCallback.createPrint(System.err).set();

        if (!glfwInit())
            throw new IllegalStateException("Unable to initialize GLFW");

        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_DEPTH_BITS, 24);
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);

        window = glfwCreateWindow(glWindowW, glWindowH, "LostCity Map Renderer", NULL, NULL);
        if (window == NULL)
            throw new RuntimeException("Failed to create the GLFW window");

        // Resize callback — keep window size in sync
        glfwSetFramebufferSizeCallback(window, (win, w, h) -> {
            glViewport(0, 0, w, h);
            glWindowW = w;
            glWindowH = h;
            overlayDirty = true;
        });

        // Scroll wheel zoom
        glfwSetScrollCallback(window, (win, xoff, yoff) -> {
            if (camera != null) camera.processMouseScroll((float) yoff);
        });

        // Keyboard shortcuts
        glfwSetKeyCallback(window, (win, key, scancode, action, mods) -> {
            if (key == GLFW_KEY_ESCAPE && action == GLFW_RELEASE)
                glfwSetWindowShouldClose(win, true);

            if ((mods & GLFW_MOD_CONTROL) != 0 && key == GLFW_KEY_Z && action == GLFW_RELEASE)
                Platform.runLater(this::performUndo);

            if ((mods & GLFW_MOD_CONTROL) != 0) {
                if (key == GLFW_KEY_C && action == GLFW_RELEASE) copyTileDataToMemory();
                if (key == GLFW_KEY_V && action == GLFW_RELEASE) {
                    saveStateBeforeChange();
                    Platform.runLater(() -> {
                        pasteTileDataFromMemory();
                        updateTileInspector();
                        updateLocInspector();
                        updateNpcInspector();
                        updateObjInspector();
                    });
                }
            }

            // Quick tool switch keys (1-4)
            // Enter = paint all currently selected tiles
            if (action == GLFW_PRESS) {
                switch (key) {
                    case GLFW_KEY_1     -> { currentTool = EditorTool.SELECT; updateStatusBar(); }
                    case GLFW_KEY_2     -> { currentTool = EditorTool.PAINT;  updateStatusBar(); }
                    case GLFW_KEY_3     -> { currentTool = EditorTool.FILL;   updateStatusBar(); }
                    case GLFW_KEY_4     -> { currentTool = EditorTool.ERASE;  updateStatusBar(); }
                    case GLFW_KEY_ENTER -> applyToAllSelected();
                }
            }
        });

        // Mouse look (right drag)
        glfwSetCursorPosCallback(window, (win, xpos, ypos) -> {
            if (glfwGetMouseButton(win, GLFW_MOUSE_BUTTON_RIGHT) == GLFW_PRESS) {
                if (firstMouse) { lastX = (float) xpos; lastY = (float) ypos; firstMouse = false; }
                float dx = (float) xpos - lastX;
                float dy = lastY - (float) ypos;
                lastX = (float) xpos;
                lastY = (float) ypos;
                camera.processMouseMovement(dx, dy, true);
            } else {
                firstMouse = true;
            }

            boolean ctrlHeld  = glfwGetKey(win, GLFW_KEY_LEFT_CONTROL)  == GLFW_PRESS
                             || glfwGetKey(win, GLFW_KEY_RIGHT_CONTROL) == GLFW_PRESS;
            boolean shiftHeld = glfwGetKey(win, GLFW_KEY_LEFT_SHIFT)   == GLFW_PRESS
                             || glfwGetKey(win, GLFW_KEY_RIGHT_SHIFT)  == GLFW_PRESS;

            // Resolve tile under cursor (shared for multiple drag paths)
            int curX = -1, curZ = -1;
            if (isLeftMouseHeld) {
                newTriangle tri = pickTriangle((int) xpos, (int) ypos);
                if (tri != null) {
                    curX = tri.tileData.tileX;
                    curZ = tri.tileData.tileZ;
                } else {
                    Vector2i tc = pickTile((int) xpos, (int) ypos);
                    if (tc != null) { curX = tc.x; curZ = tc.y; }
                }
            }

            // ── Drag-select rectangle (SELECT mode) ──────────────────────
            if (isLeftMouseHeld && isDragSelecting && currentTool == EditorTool.SELECT
                    && curX >= 0 && curZ >= 0) {
                updateRectSelection(curX, curZ, shiftHeld);
                updateStatusBar();
                updateHoveredVBO();
            }

            // ── Brush stroke: PAINT/ERASE drag without Shift ─────────────
            // Also fires for Ctrl+drag in any mode (quick-paint shortcut)
            boolean isBrushStroke = isLeftMouseHeld && currentMapData != null && curX >= 0
                    && ((currentTool == EditorTool.PAINT && !shiftHeld && !isDragPainting)
                     || (currentTool == EditorTool.ERASE && !shiftHeld && !isDragPainting)
                     || ctrlHeld);
            if (isBrushStroke) {
                String centerKey = buildTileKey(curX, curZ);
                if (!centerKey.equals(lastPaintedTileKey)) {
                    lastPaintedTileKey = centerKey;
                    if (!hasSavedStateForCurrentDrag) {
                        saveStateBeforeChange();
                        hasSavedStateForCurrentDrag = true;
                    }
                    for (String bk : getBrushTiles(curX, curZ)) {
                        String[] bp = bk.split(",");
                        applyPaintToTileCoord(Integer.parseInt(bp[0]), Integer.parseInt(bp[1]));
                    }
                    enqueueGLTask(() -> drawNewMap(currentMapData));
                    updateStatusBar();
                }
            }

            // ── Shift+drag rect-fill preview (PAINT/ERASE) ───────────────
            if (isLeftMouseHeld && isDragPainting && currentMapData != null && curX >= 0) {
                updateRectPaintPreview(curX, curZ);
                updateStatusBar();
                updateHoveredVBO();
            }

            // ── L / N / O + drag: place entities along cursor path ────────
            if (isLeftMouseHeld && currentMapData != null && curX >= 0) {
                boolean LHeld = glfwGetKey(win, GLFW_KEY_L) == GLFW_PRESS;
                boolean NHeld = glfwGetKey(win, GLFW_KEY_N) == GLFW_PRESS;
                boolean OHeld = glfwGetKey(win, GLFW_KEY_O) == GLFW_PRESS;
                String curTileKey = buildTileKey(curX, curZ);
                boolean redraw = false;

                if (LHeld && !curTileKey.equals(lastLocDragKey)) {
                    lastLocDragKey = curTileKey;
                    placeLocAt(curX, curZ);
                    redraw = true;
                }
                if (NHeld && !curTileKey.equals(lastNpcDragKey)) {
                    lastNpcDragKey = curTileKey;
                    placeNpcAt(curX, curZ);
                    redraw = true;
                }
                if (OHeld && !curTileKey.equals(lastObjDragKey)) {
                    lastObjDragKey = curTileKey;
                    placeObjAt(curX, curZ);
                    redraw = true;
                }
                if (redraw) enqueueGLTask(() -> drawNewMap(currentMapData));
            }
        });

        // Mouse cursor mode
        glfwSetInputMode(window, GLFW_CURSOR, GLFW_CURSOR_NORMAL);

        // Mouse button handler
        glfwSetMouseButtonCallback(window, (win, button, action, mods) -> {
            if (button == GLFW_MOUSE_BUTTON_RIGHT) {
                if (action == GLFW_PRESS) {
                    glfwSetInputMode(win, GLFW_CURSOR, GLFW_CURSOR_DISABLED);
                    firstMouse = true;
                } else if (action == GLFW_RELEASE) {
                    glfwSetInputMode(win, GLFW_CURSOR, GLFW_CURSOR_NORMAL);
                }
                return;
            }

            if (button == GLFW_MOUSE_BUTTON_LEFT) {
                if (action == GLFW_PRESS) {
                    isLeftMouseHeld = true;
                    hasSavedStateForCurrentDrag = false;

                    double[] xpos = new double[1], ypos = new double[1];
                    glfwGetCursorPos(win, xpos, ypos);

                    // Resolve the tile under the cursor once for both drag modes
                    int tx = -1, tz = -1;
                    newTriangle tri = pickTriangle((int) xpos[0], (int) ypos[0]);
                    if (tri != null) {
                        tx = tri.tileData.tileX;
                        tz = tri.tileData.tileZ;
                    } else {
                        Vector2i tc = pickTile((int) xpos[0], (int) ypos[0]);
                        if (tc != null) { tx = tc.x; tz = tc.y; }
                    }

                    // Begin drag-select (SELECT mode)
                    if (currentTool == EditorTool.SELECT && currentMapData != null && tx >= 0) {
                        dragSelectStartX = tx;
                        dragSelectStartZ = tz;
                        isDragSelecting = true;
                        boolean shiftHeld = (mods & GLFW_MOD_SHIFT) != 0;
                        preExistingSelection.clear();
                        if (shiftHeld) preExistingSelection.addAll(selectedTileCoords);
                        else selectedTileCoords.clear();
                    } else {
                        isDragSelecting = false;
                    }

                    // Begin Shift+drag rect-fill (PAINT or ERASE mode, Shift held)
                    boolean shiftAtPress = (mods & GLFW_MOD_SHIFT) != 0;
                    if ((currentTool == EditorTool.PAINT || currentTool == EditorTool.ERASE)
                            && currentMapData != null && tx >= 0 && shiftAtPress) {
                        dragPaintStartX = tx;
                        dragPaintStartZ = tz;
                        isDragPainting = true;
                        paintPreviewTiles.clear();
                        paintPreviewTiles.add(buildTileKey(tx, tz));
                        updateHoveredVBO();
                    } else {
                        isDragPainting = false;
                    }

                    handleLeftClick((int) xpos[0], (int) ypos[0], mods);

                } else if (action == GLFW_RELEASE) {
                    // Apply rect-paint / rect-erase on release
                    if (isDragPainting && !paintPreviewTiles.isEmpty() && currentMapData != null) {
                        saveStateBeforeChange();
                        for (String key : paintPreviewTiles) {
                            String[] parts = key.split(",");
                            applyPaintToTileCoord(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                        }
                        paintPreviewTiles.clear();
                        enqueueGLTask(() -> {
                            drawNewMap(currentMapData);
                            updateHoveredVBO();
                        });
                        Platform.runLater(() -> {
                            updateTileInspector();
                            updateLocInspector();
                            updateNpcInspector();
                            updateObjInspector();
                        });
                        updateStatusBar();
                    }

                    isLeftMouseHeld = false;
                    lastPaintedTileKey = null;
                    lastLocDragKey = null;
                    lastNpcDragKey = null;
                    lastObjDragKey = null;
                    hasSavedStateForCurrentDrag = false;
                    isDragSelecting = false;
                    isDragPainting = false;
                }
            }
        });

        try (MemoryStack stack = stackPush()) {
            IntBuffer pw = stack.mallocInt(1), ph = stack.mallocInt(1);
            glfwGetWindowSize(window, pw, ph);
            GLFWVidMode vid = glfwGetVideoMode(glfwGetPrimaryMonitor());
            glfwSetWindowPos(window, (vid.width() - pw.get(0)) / 2, (vid.height() - ph.get(0)) / 2);
        }

        glfwMakeContextCurrent(window);
        glfwSwapInterval(1);
        glfwShowWindow(window);
        GL.createCapabilities();
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glClearColor(0.1f, 0.1f, 0.12f, 1.0f);
        camera = new Camera(new Vector3f(4400.0f, -7000.0f, 4000.0f));
        setupShaders();
        setupOverlayResources();
    }

    /**
     * Central handler for left-click on the 3D viewport.
     * Resolves clicked tile, then applies the current tool action.
     */
    private void handleLeftClick(int mouseX, int mouseY, int mods) {
        if (currentMapData == null) return;

        boolean ctrlPressed  = (mods & GLFW_MOD_CONTROL) != 0;
        boolean shiftPressed = (mods & GLFW_MOD_SHIFT) != 0;
        boolean LPressed = glfwGetKey(window, GLFW_KEY_L) == GLFW_PRESS;
        boolean NPressed = glfwGetKey(window, GLFW_KEY_N) == GLFW_PRESS;
        boolean OPressed = glfwGetKey(window, GLFW_KEY_O) == GLFW_PRESS;

        // Resolve which tile was clicked
        newTriangle clickedTri = pickTriangle(mouseX, mouseY);
        int tileX = -1, tileZ = -1;

        if (clickedTri != null) {
            tileX = clickedTri.tileData.tileX;
            tileZ = clickedTri.tileData.tileZ;
        } else {
            Vector2i tc = pickTile(mouseX, mouseY);
            if (tc != null) { tileX = tc.x; tileZ = tc.y; }
        }

        if (tileX < 0 || tileZ < 0) {
            if (!shiftPressed) { selectedTile = null; selectedTileCoords.clear(); overlayDirty = true; }
            Platform.runLater(() -> {
                updateTileInspector(); updateLocInspector(); updateNpcInspector(); updateObjInspector();
            });
            updateStatusBar();
            enqueueGLTask(this::updateHoveredVBO);
            return;
        }

        final int finalTileX = tileX, finalTileZ = tileZ;

        // Resolve TileData
        TileData tile = currentMapData.mapTiles[currentLevel][tileX][tileZ];
        if (tile == null) tile = new TileData(currentLevel, tileX, tileZ);
        selectedTile = tile;
        overlayDirty = true;

        // Multi-selection (Shift+Click or start of drag)
        if (shiftPressed) {
            // Toggle individual tile when shift-clicking without drag
            if (!isDragSelecting) {
                String key = buildTileKey(tileX, tileZ);
                if (selectedTileCoords.contains(key)) selectedTileCoords.remove(key);
                else selectedTileCoords.add(key);
            }
            // If drag is in progress the cursor callback handles rect expansion
        } else if (currentTool == EditorTool.SELECT) {
            if (!isDragSelecting) {
                // Plain single click — select just this tile
                selectedTileCoords.clear();
                selectedTileCoords.add(buildTileKey(tileX, tileZ));
            }
            // If drag just started, cursor callback takes over rect expansion
        }

        Platform.runLater(() -> {
            updateTileInspector(); updateLocInspector(); updateNpcInspector(); updateObjInspector();
        });
        updateStatusBar();
        enqueueGLTask(this::updateHoveredVBO);

        // Entity placement shortcuts (work in all modes)
        if (LPressed) placeLoc(tile);
        if (NPressed) placeNpc(tile);
        if (OPressed) placeObj(tile);

        // Tool-based actions
        if (currentTool == EditorTool.FILL) {
            saveStateBeforeChange();
            floodFill(tileX, tileZ);
        } else if (ctrlPressed) {
            // Ctrl+Click: immediate brush-paint (works in any mode)
            saveStateBeforeChange();
            hasSavedStateForCurrentDrag = true;
            lastPaintedTileKey = buildTileKey(tileX, tileZ);
            for (String bk : getBrushTiles(tileX, tileZ)) {
                String[] bp = bk.split(",");
                applyPaintToTileCoord(Integer.parseInt(bp[0]), Integer.parseInt(bp[1]));
            }
            Platform.runLater(() -> {
                drawNewMap(currentMapData);
                TileData updated = currentMapData.mapTiles[currentLevel][finalTileX][finalTileZ];
                selectedTile = (updated != null) ? updated : new TileData(currentLevel, finalTileX, finalTileZ);
                updateTileInspector(); updateLocInspector(); updateNpcInspector(); updateObjInspector();
            });
        } else if ((currentTool == EditorTool.PAINT || currentTool == EditorTool.ERASE)
                   && !isDragPainting) {
            // Single click in PAINT/ERASE (no Shift+drag rect): apply brush immediately
            saveStateBeforeChange();
            hasSavedStateForCurrentDrag = true;
            lastPaintedTileKey = buildTileKey(tileX, tileZ);
            for (String bk : getBrushTiles(tileX, tileZ)) {
                String[] bp = bk.split(",");
                applyPaintToTileCoord(Integer.parseInt(bp[0]), Integer.parseInt(bp[1]));
            }
            Platform.runLater(() -> {
                drawNewMap(currentMapData);
                TileData updated = currentMapData.mapTiles[currentLevel][finalTileX][finalTileZ];
                selectedTile = (updated != null) ? updated : new TileData(currentLevel, finalTileX, finalTileZ);
                updateTileInspector(); updateLocInspector(); updateNpcInspector(); updateObjInspector();
            });
        }
        // Shift+drag rect-fill (isDragPainting) is applied on mouse-release.
    }

    /**
     * Place a loc/npc/obj directly on a specific tile during a drag gesture.
     * Unlike the click-based methods these always target exactly one tile and
     * reuse hasSavedStateForCurrentDrag so the whole stroke is one undo step.
     */
    private void placeLocAt(int tx, int tz) {
        if (currentMapData == null || modelViewerSelector == null) return;
        String locName = modelViewerSelector.getSelectedModel();
        if (locName == null) return;
        int locId = -1;
        for (Integer id : FileLoader.getLocMap().keySet())
            if (FileLoader.getLocMap().get(id).equals(locName)) { locId = id; break; }
        if (locId == -1) return;
        if (currentMapData.getLocData(currentLevel, tx, tz).stream()
                .anyMatch(l -> l.shape == selectedLocShape)) return;
        if (!hasSavedStateForCurrentDrag) { saveStateBeforeChange(); hasSavedStateForCurrentDrag = true; }
        LocData nl = new LocData(currentLevel, tx, tz, locId, selectedLocShape);
        nl.rotation = selectedLocRotation / 90;
        currentMapData.locations.add(nl);
    }

    private void placeNpcAt(int tx, int tz) {
        if (currentMapData == null || selectedNpcId == -1) return;
        if (!hasSavedStateForCurrentDrag) { saveStateBeforeChange(); hasSavedStateForCurrentDrag = true; }
        currentMapData.npcs.add(new NpcData(currentLevel, tx, tz, selectedNpcId));
    }

    private void placeObjAt(int tx, int tz) {
        if (currentMapData == null || selectedObjId == -1) return;
        int amount = 1;
        if (objAmountTextField != null && !objAmountTextField.getText().isEmpty()) {
            try { amount = Math.max(1, Integer.parseInt(objAmountTextField.getText())); }
            catch (NumberFormatException ignored) {}
        }
        if (!hasSavedStateForCurrentDrag) { saveStateBeforeChange(); hasSavedStateForCurrentDrag = true; }
        currentMapData.objects.add(new ObjData(currentLevel, tx, tz, selectedObjId, amount));
    }

    /** Returns all tiles to operate on: full selection if >0 tiles selected, otherwise just the single clicked tile. */
    private Set<String> getOperationTargets(TileData clickedTile) {
        if (!selectedTileCoords.isEmpty()) return new HashSet<>(selectedTileCoords);
        if (clickedTile != null) return Set.of(buildTileKey(clickedTile.x, clickedTile.z));
        return Set.of();
    }

    private void placeLoc(TileData clickedTile) {
        if (currentMapData == null) return;
        String locName = modelViewerSelector.getSelectedModel();
        if (locName == null) { System.err.println("No model selected."); return; }
        int locId = -1;
        for (Integer id : FileLoader.getLocMap().keySet()) {
            if (FileLoader.getLocMap().get(id).equals(locName)) { locId = id; break; }
        }
        if (locId == -1) { System.out.println("Couldn't find Loc ID for: " + locName); return; }

        Set<String> targets = getOperationTargets(clickedTile);
        if (targets.isEmpty()) return;
        saveStateBeforeChange();
        final int fLocId = locId;
        for (String key : targets) {
            String[] p = key.split(",");
            int tx = Integer.parseInt(p[0]), tz = Integer.parseInt(p[1]);
            boolean alreadyHas = currentMapData.getLocData(currentLevel, tx, tz)
                    .stream().anyMatch(l -> l.shape == selectedLocShape);
            if (alreadyHas) continue;
            LocData nl = new LocData(currentLevel, tx, tz, fLocId, selectedLocShape);
            nl.rotation = selectedLocRotation / 90;
            currentMapData.locations.add(nl);
        }
        Platform.runLater(() -> { drawNewMap(currentMapData); updateLocInspector(); });
    }

    private void placeNpc(TileData clickedTile) {
        if (currentMapData == null || selectedNpcId == -1) { System.err.println("No NPC selected."); return; }
        Set<String> targets = getOperationTargets(clickedTile);
        if (targets.isEmpty()) return;
        saveStateBeforeChange();
        for (String key : targets) {
            String[] p = key.split(",");
            currentMapData.npcs.add(new NpcData(currentLevel, Integer.parseInt(p[0]), Integer.parseInt(p[1]), selectedNpcId));
        }
        Platform.runLater(() -> { drawNewMap(currentMapData); updateNpcInspector(); });
    }

    private void placeObj(TileData clickedTile) {
        if (currentMapData == null || selectedObjId == -1) { System.err.println("No Object selected."); return; }
        int amount = 1;
        if (objAmountTextField != null && !objAmountTextField.getText().isEmpty()) {
            try { amount = Math.max(1, Integer.parseInt(objAmountTextField.getText())); }
            catch (NumberFormatException ignored) {}
        }
        final int fAmount = amount;
        Set<String> targets = getOperationTargets(clickedTile);
        if (targets.isEmpty()) return;
        saveStateBeforeChange();
        for (String key : targets) {
            String[] p = key.split(",");
            currentMapData.objects.add(new ObjData(currentLevel, Integer.parseInt(p[0]), Integer.parseInt(p[1]), selectedObjId, fAmount));
        }
        Platform.runLater(() -> { drawNewMap(currentMapData); updateObjInspector(); });
    }

    private void loop() {
        while (!glfwWindowShouldClose(window)) {
            glfwPollEvents();

            float currentFrame = (float) glfwGetTime();
            deltaTime = currentFrame - lastFrame;
            lastFrame = currentFrame;

            processInput();

            double[] xpos = new double[1], ypos = new double[1];
            glfwGetCursorPos(window, xpos, ypos);
            if (glfwGetMouseButton(window, GLFW_MOUSE_BUTTON_RIGHT) != GLFW_PRESS) {
                updateHoveredTriangle(xpos[0], ypos[0]);
            }

            Runnable task;
            while ((task = glQueue.poll()) != null) task.run();

            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            glUseProgram(shaderProgram);

            Matrix4f view = camera.getViewMatrix();
            Matrix4f projection = new Matrix4f().perspective(
                    (float) Math.toRadians(camera.getZoom()),
                    (float) glWindowW / glWindowH, 10f, 15000.0f);
            Matrix4f model = new Matrix4f().identity();

            try (MemoryStack stack = stackPush()) {
                glUniformMatrix4fv(glGetUniformLocation(shaderProgram, "model"),
                        false, model.get(stack.mallocFloat(16)));
                glUniformMatrix4fv(glGetUniformLocation(shaderProgram, "view"),
                        false, view.get(stack.mallocFloat(16)));
                glUniformMatrix4fv(glGetUniformLocation(shaderProgram, "projection"),
                        false, projection.get(stack.mallocFloat(16)));
            }

            Map<Integer, List<Integer>> textureGroups = groupTrianglesByTexture();
            glBindVertexArray(vao);
            int expTexLoc = glGetUniformLocation(shaderProgram, "expectedTextureID");

            for (Map.Entry<Integer, List<Integer>> entry : textureGroups.entrySet()) {
                int texId = entry.getKey();
                List<Integer> indices = entry.getValue();

                if (texId < 0) {
                    if (expTexLoc != -1) glUniform1i(expTexLoc, -1);
                    for (int idx : indices) glDrawArrays(GL_TRIANGLES, idx * 3, 3);
                    continue;
                }

                Integer glTexId = TextureLoader.textureIdMap.get(texId);
                if (glTexId == null) continue;
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, glTexId);
                if (expTexLoc != -1) glUniform1i(expTexLoc, texId);
                for (int idx : indices) glDrawArrays(GL_TRIANGLES, idx * 3, 3);
            }

            glBindVertexArray(0);
            glBindTexture(GL_TEXTURE_2D, 0);
            renderOverlay();
            glfwSwapBuffers(window);
        }

        glDeleteVertexArrays(vao);
        glDeleteBuffers(vbo);
        glDeleteProgram(shaderProgram);
    }

    // =========================================================
    //  STATIC STARTUP
    // =========================================================

    public static void startRender() throws IOException {
        serverDirectoryPath = chooseServerDirectory();
        if (serverDirectoryPath == null) {
            System.err.println("No server directory selected. Exiting.");
            return;
        }
        FileLoader.loadFiles(serverDirectoryPath);
        underlayMap = FileLoader.getUnderlayMap();
        overlayMap  = FileLoader.getOverlayMap();
        shapeImages = FileLoader.getShapeImages();
        npcMap = FileLoader.getAllNpcMap();
        objMap = FileLoader.getAllObjMap();

        currentMapData = MapDataTransformer.parseJM2File(
                serverDirectoryPath + "/maps/" + currentMapFileName);

        Pix3D.loadTextures(serverDirectoryPath);
        Pix3D.setBrightness(0.8);
        Pix3D.initPool(20);
        Pix3D.init3D(1100, 880);

        world = new World(REGION_SIZE, REGION_SIZE);
        world.loadGround(currentMapData);
        world3D = new World3D(world.levelHeightmap, REGION_SIZE, LEVELS, REGION_SIZE);
        world.loadLocations(world3D, currentMapData);
        world.loadNpcs(world3D, currentMapData);
        world.loadObjs(world3D, currentMapData);
        world.build(world3D);

        distance = new int[9];
        for (int x = 0; x < 9; x++) {
            int angle = x * 32 + 128 + 15;
            int offset = angle * 3 + 600;
            int sin = Pix3D.sinTable[angle];
            distance[x] = offset * sin >> 16;
        }

        newTriangle.clearCollectedTriangles();
        world3D.draw(currentLevel);
        List<newTriangle> triangleList = getTriangles();

        renderer = new OpenGLRenderer();
        renderer.setTriangles(triangleList);
        renderer.run();
    }

    // =========================================================
    //  SHADER / VERTEX DATA HELPERS
    // =========================================================

    private void setupShaders() {
        ShaderManager sm = new ShaderManager();
        shaderProgram = sm.createProgram();
        textureManager.initializeTextures(serverDirectoryPath);
        glUseProgram(shaderProgram);
        int texLoc = glGetUniformLocation(shaderProgram, "currentTexture");
        if (texLoc != -1) glUniform1i(texLoc, 0);
        glUseProgram(0);
    }

    private void setupVertexDataWithTriangles(List<newTriangle> triangles) {
        int[] vaoAndVbo = {vao, vbo};
        vertexDataHandler.setupVertexDataWithTriangles(triangles, vaoAndVbo);
        vao = vaoAndVbo[0];
        vbo = vaoAndVbo[1];
    }

    private void processInput() {
        camera.processKeyboardInput(window, deltaTime);
    }

    public void setTriangles(List<newTriangle> triangles) {
        this.triangleList = triangles;
    }

    private Map<Integer, List<Integer>> groupTrianglesByTexture() {
        Map<Integer, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < triangleList.size(); i++) {
            int tid = triangleList.get(i).textureId;
            groups.computeIfAbsent(tid, k -> new ArrayList<>()).add(i);
        }
        return groups;
    }

    private void enableTextureRendering() {
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        // Suppress Z-fighting / tile tearing between coplanar surfaces
        glEnable(GL_POLYGON_OFFSET_FILL);
        glPolygonOffset(-1.0f, -1.0f);
    }

    private Integer findOverlayOrUnderlayIdByName(String name) {
        for (Map.Entry<Integer, String> entry : FileLoader.getFloMap().entrySet()) {
            if (entry.getValue().equals(name)) return entry.getKey();
        }
        System.err.println("No ID found for name: " + name);
        return null;
    }

    private Vector2i pickTile(int mouseX, int mouseY) {
        float x = (2.0f * mouseX) / glWindowW - 1.0f;
        float y = 1.0f - (2.0f * mouseY) / glWindowH;

        Matrix4f projection = new Matrix4f().perspective(
                (float) Math.toRadians(camera.getZoom()),
                (float) glWindowW / glWindowH, 0.1f, 15000.0f);
        Matrix4f view  = camera.getViewMatrix();
        Matrix4f model = new Matrix4f().identity();
        Matrix4f inv   = new Matrix4f();
        projection.mul(view, inv);
        inv.mul(model);
        inv.invert();

        Vector4f near = inv.transform(new Vector4f(x, y, -1.0f, 1.0f));
        Vector4f far  = inv.transform(new Vector4f(x, y,  1.0f, 1.0f));
        near.div(near.w);
        far.div(far.w);

        Vector3f ro = new Vector3f(near.x, near.y, near.z);
        Vector3f rd = new Vector3f(far.x - near.x, far.y - near.y, far.z - near.z).normalize();

        float t = -ro.y / rd.y;
        if (t < 0) return null;

        float ix = ro.x + t * rd.x;
        float iz = ro.z + t * rd.z;
        int tx = (int) Math.floor(ix / (REGION_SIZE * 2));
        int tz = (int) Math.floor(iz / (REGION_SIZE * 2));

        if (tx < 0 || tx >= REGION_SIZE || tz < 0 || tz >= REGION_SIZE) return null;
        return new Vector2i(tx, tz);
    }

    public static String chooseServerDirectory() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Select Server Data Source Directory");
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);

        // Default to last used directory if available
        String lastDir = getPrefs().getProperty("lastServerDir");
        if (lastDir != null) {
            File f = new File(lastDir);
            if (f.exists()) fc.setCurrentDirectory(f);
        }

        JOptionPane.showMessageDialog(null,
                "Select the server root directory containing 'models', 'sprites', 'maps', etc. folders.",
                "Select Server Directory", JOptionPane.INFORMATION_MESSAGE);

        if (fc.showDialog(null, "Select") == JFileChooser.APPROVE_OPTION) {
            String selected = fc.getSelectedFile().getAbsolutePath();
            getPrefs().setProperty("lastServerDir", selected);
            savePrefs();
            return selected;
        }
        return null;
    }

    // =========================================================
    //  COPY / PASTE / UNDO
    // =========================================================

    private void copyTileDataToMemory() {
        if (currentMapData == null) return;

        if (selectedTileCoords.size() > 1) {
            // ---- Multi-tile region copy ----
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            for (String k : selectedTileCoords) {
                String[] p = k.split(",");
                minX = Math.min(minX, Integer.parseInt(p[0]));
                minZ = Math.min(minZ, Integer.parseInt(p[1]));
            }
            copiedRegion  = new HashMap<>();
            copiedTileData = null;
            for (String k : selectedTileCoords) {
                String[] p = k.split(",");
                int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
                TileData tile = currentMapData.mapTiles[currentLevel][x][z];
                if (tile == null) tile = new TileData(currentLevel, x, z);
                String relKey = (x - minX) + "," + (z - minZ);
                copiedRegion.put(relKey, new CopiedTileData(tile,
                        currentMapData.getLocData(currentLevel, x, z),
                        currentMapData.getNpcData(currentLevel, x, z),
                        currentMapData.getObjData(currentLevel, x, z)));
            }
            System.out.println("Copied " + copiedRegion.size() + " tiles.");
        } else if (selectedTile != null) {
            // ---- Single tile copy ----
            copiedRegion = null;
            copiedTileData = new CopiedTileData(selectedTile,
                    currentMapData.getLocData(selectedTile.level, selectedTile.x, selectedTile.z),
                    currentMapData.getNpcData(selectedTile.level, selectedTile.x, selectedTile.z),
                    currentMapData.getObjData(selectedTile.level, selectedTile.x, selectedTile.z));
        }
        updateStatusBar();
    }

    private void pasteTileDataFromMemory() {
        if (currentMapData == null) return;

        // Determine paste anchor — min (x,z) of current selection or just selectedTile
        int anchorX, anchorZ;
        if (!selectedTileCoords.isEmpty()) {
            anchorX = selectedTileCoords.stream().mapToInt(k -> Integer.parseInt(k.split(",")[0])).min().orElse(0);
            anchorZ = selectedTileCoords.stream().mapToInt(k -> Integer.parseInt(k.split(",")[1])).min().orElse(0);
        } else if (selectedTile != null) {
            anchorX = selectedTile.x;
            anchorZ = selectedTile.z;
        } else {
            return;
        }

        saveStateBeforeChange();

        if (copiedRegion != null) {
            // ---- Paste region ----
            for (Map.Entry<String, CopiedTileData> entry : copiedRegion.entrySet()) {
                String[] rp = entry.getKey().split(",");
                int tx = anchorX + Integer.parseInt(rp[0]);
                int tz = anchorZ + Integer.parseInt(rp[1]);
                if (tx < 0 || tx >= REGION_SIZE || tz < 0 || tz >= REGION_SIZE) continue;
                pasteSingleTile(entry.getValue(), tx, tz);
            }
        } else if (copiedTileData != null) {
            // ---- Paste single tile to all targets ----
            Set<String> targets = !selectedTileCoords.isEmpty()
                    ? new HashSet<>(selectedTileCoords)
                    : Set.of(buildTileKey(anchorX, anchorZ));
            for (String k : targets) {
                String[] p = k.split(",");
                int tx = Integer.parseInt(p[0]), tz = Integer.parseInt(p[1]);
                if (tx < 0 || tx >= REGION_SIZE || tz < 0 || tz >= REGION_SIZE) continue;
                pasteSingleTile(copiedTileData, tx, tz);
            }
        } else {
            return;
        }

        drawNewMap(currentMapData);
        selectedTile = currentMapData.mapTiles[currentLevel][anchorX][anchorZ];
        updateStatusBar();
    }

    /** Writes one CopiedTileData snapshot into the map at (tx, tz) on the current level. */
    private void pasteSingleTile(CopiedTileData src, int tx, int tz) {
        TileData newTile = new TileData(currentLevel, tx, tz);
        newTile.height  = src.height;
        newTile.perlin  = src.perlin;
        newTile.overlay  = src.overlayId  != null ? new OverlayData(src.overlayId)  : null;
        newTile.underlay = src.underlayId != null ? new UnderlayData(src.underlayId) : null;
        newTile.shape    = src.shape;
        newTile.rotation = src.rotation;
        newTile.flag     = src.flag;
        currentMapData.mapTiles[currentLevel][tx][tz] = newTile;

        currentMapData.locations.removeIf(l -> l.level == currentLevel && l.x == tx && l.z == tz);
        for (LocData cl : src.locs) {
            LocData nl = new LocData(currentLevel, tx, tz, cl.id, cl.shape);
            nl.rotation = cl.rotation != null ? cl.rotation : 0;
            currentMapData.locations.add(nl);
        }
        currentMapData.npcs.removeIf(n -> n.level == currentLevel && n.x == tx && n.z == tz);
        for (NpcData cn : src.npcs)
            currentMapData.npcs.add(new NpcData(currentLevel, tx, tz, cn.id));
        currentMapData.objects.removeIf(o -> o.level == currentLevel && o.x == tx && o.z == tz);
        for (ObjData co : src.objs)
            currentMapData.objects.add(new ObjData(currentLevel, tx, tz, co.id, co.count));
    }

    private void saveStateBeforeChange() {
        if (currentMapData == null) return;
        historyStack.push(currentMapData.deepCopy());
        if (historyStack.size() > MAX_HISTORY_SIZE) historyStack.removeLast();
    }

    // =========================================================
    //  OVERLAY HUD RENDERING
    // =========================================================

    private void setupOverlayResources() {
        int vs = glCreateShader(GL_VERTEX_SHADER);
        glShaderSource(vs, OVERLAY_VERT);
        glCompileShader(vs);
        int fs = glCreateShader(GL_FRAGMENT_SHADER);
        glShaderSource(fs, OVERLAY_FRAG);
        glCompileShader(fs);
        overlayShaderProgram = glCreateProgram();
        glAttachShader(overlayShaderProgram, vs);
        glAttachShader(overlayShaderProgram, fs);
        glLinkProgram(overlayShaderProgram);
        glDeleteShader(vs);
        glDeleteShader(fs);

        overlayVao = glGenVertexArrays();
        overlayVbo = glGenBuffers();
        glBindVertexArray(overlayVao);
        glBindBuffer(GL_ARRAY_BUFFER, overlayVbo);
        // 6 vertices × (2 pos + 2 uv) floats — allocate max expected size
        glBufferData(GL_ARRAY_BUFFER, 6 * 4 * Float.BYTES, GL_DYNAMIC_DRAW);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 4 * Float.BYTES, 0);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 4 * Float.BYTES, 2 * Float.BYTES);
        glEnableVertexAttribArray(1);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);

        overlayTexId = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, overlayTexId);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    private void uploadOverlayTexture() {
        String line1, line2, line3;
        if (selectedTile == null) {
            line1 = "No tile selected";
            line2 = "";
            line3 = "";
        } else {
            line1 = String.format("X=%d  Z=%d", selectedTile.x, selectedTile.z);
            String heightStr = (selectedTile.perlin && selectedTile.level == 0)
                    ? "Perlin" : String.valueOf(selectedTile.height / -8);
            line2 = "Height: " + heightStr;
            line3 = "Flag: " + (selectedTile.flag != null
                    ? overlayFlagDesc(selectedTile.flag) : "None");
        }

        int fontSize = Math.max(10, glWindowH / 55);
        Font font = new Font(Font.MONOSPACED, Font.BOLD, fontSize);

        BufferedImage dummy = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = dummy.createGraphics();
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        g2.dispose();

        int pad = fontSize / 2;
        int lineH = fm.getHeight();
        int lines = (line2.isEmpty() && line3.isEmpty()) ? 1 : (line3.isEmpty() ? 2 : 3);
        int texH = lineH * lines + pad * 2;
        int textW = fm.stringWidth(line1);
        if (!line2.isEmpty()) textW = Math.max(textW, fm.stringWidth(line2));
        if (!line3.isEmpty()) textW = Math.max(textW, fm.stringWidth(line3));
        int texW = textW + pad * 2;

        overlayTexW = texW;
        overlayTexH = texH;

        BufferedImage img = new BufferedImage(texW, texH, BufferedImage.TYPE_INT_ARGB);
        g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(new java.awt.Color(0, 0, 0, 160));
        g2.fillRoundRect(0, 0, texW, texH, 8, 8);
        g2.setFont(font);
        g2.setColor(new java.awt.Color(0, 220, 60));
        int y = fm.getAscent() + pad;
        g2.drawString(line1, pad, y);
        if (!line2.isEmpty()) { y += lineH; g2.drawString(line2, pad, y); }
        if (!line3.isEmpty()) { y += lineH; g2.drawString(line3, pad, y); }
        g2.dispose();

        int[] pixels = img.getRGB(0, 0, texW, texH, null, 0, texW);
        IntBuffer buf = BufferUtils.createIntBuffer(texW * texH);
        for (int px : pixels) {
            int a = (px >> 24) & 0xFF;
            int r = (px >> 16) & 0xFF;
            int g = (px >>  8) & 0xFF;
            int b =  px        & 0xFF;
            buf.put(r | (g << 8) | (b << 16) | (a << 24));
        }
        buf.flip();

        glBindTexture(GL_TEXTURE_2D, overlayTexId);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, texW, texH, 0, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    private void renderOverlay() {
        if (!overlayEnabled || overlayShaderProgram == 0 || overlayTexId == 0) return;
        if (overlayDirty) {
            uploadOverlayTexture();
            overlayDirty = false;
        }
        if (overlayTexW <= 0 || overlayTexH <= 0) return;

        float mx = 12.0f / glWindowW * 2.0f;
        float my = 12.0f / glWindowH * 2.0f;
        float pw = overlayTexW * 2.0f / glWindowW;
        float ph = overlayTexH * 2.0f / glWindowH;
        float x1 = -1.0f + mx,  y1 = 1.0f - my;
        float x2 = x1 + pw,     y2 = y1 - ph;

        float[] verts = {
            x1, y1, 0f, 0f,
            x2, y1, 1f, 0f,
            x2, y2, 1f, 1f,
            x1, y1, 0f, 0f,
            x2, y2, 1f, 1f,
            x1, y2, 0f, 1f
        };

        glDisable(GL_DEPTH_TEST);
        glUseProgram(overlayShaderProgram);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, overlayTexId);
        glUniform1i(glGetUniformLocation(overlayShaderProgram, "tex"), 0);

        glBindVertexArray(overlayVao);
        glBindBuffer(GL_ARRAY_BUFFER, overlayVbo);
        FloatBuffer fb = BufferUtils.createFloatBuffer(verts.length);
        fb.put(verts).flip();
        glBufferSubData(GL_ARRAY_BUFFER, 0, fb);
        glDrawArrays(GL_TRIANGLES, 0, 6);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        glBindTexture(GL_TEXTURE_2D, 0);
        glEnable(GL_DEPTH_TEST);
    }

    private String overlayFlagDesc(int flag) {
        return flag + " — " + switch (flag) {
            case 0  -> "None";
            case 1  -> "Unwalkable";
            case 2  -> "Bridge";
            case 4  -> "Remove roof";
            case 8  -> "Render on level below";
            case 16 -> "Don't draw on map";
            default -> "Unknown";
        };
    }

    private void performUndo() {
        if (historyStack.isEmpty()) { System.out.println("Nothing to undo."); return; }
        currentMapData = historyStack.pop();
        drawNewMap(currentMapData);
        selectedTile = null;
        overlayDirty = true;
        selectedTileCoords.clear();
        updateTileInspector();
        updateLocInspector();
        updateNpcInspector();
        updateObjInspector();
        updateStatusBar();
        enqueueGLTask(this::updateHoveredVBO);
    }
}
