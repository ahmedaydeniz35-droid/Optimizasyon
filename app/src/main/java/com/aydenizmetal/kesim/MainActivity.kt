package com.aydenizmetal.kesim

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

enum class DragTool { DIKEY_KAYIT, YATAY_KAYIT }
enum class KayitSplitMode(val label: String, val parts: Int) { HALF("1/2 Ortadan", 2), THIRD("1/3 Üç Eşit", 3) }
enum class ArrowDir { LEFT, RIGHT }
enum class CellContent { EMPTY, DOOR, SASH }

data class SashOrDoor(
    val type: CellContent,
    val arrowDir: ArrowDir = ArrowDir.LEFT, // Ok sola -> sağa açılır (kol sağda), Ok sağa -> sola açılır (kol solda)
    val hasThreshold: Boolean = true
)

data class CellNode(
    val id: String,
    val widthMm: Int,
    val heightMm: Int,
    val splitAxis: String = "NONE", // "NONE", "V", "H"
    val children: List<CellNode> = emptyList(),
    val content: SashOrDoor? = null
)

data class PozItem(
    val id: String,
    val title: String,
    val widthMm: Int,
    val heightMm: Int,
    val profileSeries: String,
    val root: CellNode
)

data class SavedProject(
    val id: String,
    val customerName: String,
    val updatedAt: Long,
    val pozlar: List<PozItem>
)

data class CutPiece(val label: String, val lengthMm: Int)
data class StockBarPlan(val barIndex: Int, val stockMm: Int, val pieces: List<CutPiece>, val wasteMm: Int)

data class ProjectReport(
    val kasaMeters: Double,
    val kayitMeters: Double,
    val kanatMeters: Double,
    val esikDusulenMeters: Double,
    val esikSilinenAdet: Int,
    val stockBarLengthMm: Int,
    val kasaBars: List<StockBarPlan>,
    val kayitBars: List<StockBarPlan>,
    val kanatBars: List<StockBarPlan>
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1F4E78),
                    secondary = Color(0xFF2E7D32),
                    surface = Color(0xFFF3F6F9)
                )
            ) {
                AydenizApp()
            }
        }
    }
}

@Composable
fun AydenizApp() {
    val context = LocalContext.current
    var savedProjects by remember { mutableStateOf(loadProjects(context)) }
    var activeProject by remember { mutableStateOf<SavedProject?>(null) }
    var customerInput by remember { mutableStateOf("") }

    if (activeProject == null) {
        StartScreen(
            customerInput = customerInput,
            onCustomerInputChange = { customerInput = it },
            savedProjects = savedProjects,
            onStartNew = { name ->
                val cleanName = name.trim().ifEmpty { "Müşteri" }
                val firstPoz = PozItem(
                    id = "poz_1",
                    title = "Poz 1",
                    widthMm = 3200,
                    heightMm = 2700,
                    profileSeries = "Aldoks",
                    root = CellNode("root", 3200, 2700)
                )
                activeProject = SavedProject(
                    id = "proj_${System.currentTimeMillis()}",
                    customerName = cleanName,
                    updatedAt = System.currentTimeMillis(),
                    pozlar = listOf(firstPoz)
                )
            },
            onOpenProject = { proj -> activeProject = proj },
            onDeleteProject = { projId ->
                savedProjects = savedProjects.filterNot { it.id == projId }
                saveProjects(context, savedProjects)
            }
        )
    } else {
        WorkspaceScreen(
            project = activeProject!!,
            onBackToHome = { activeProject = null },
            onSaveProject = { updated ->
                val stamped = updated.copy(updatedAt = System.currentTimeMillis())
                activeProject = stamped
                val existingIdx = savedProjects.indexOfFirst { it.id == stamped.id }
                savedProjects = if (existingIdx >= 0) {
                    savedProjects.toMutableList().apply { set(existingIdx, stamped) }
                } else {
                    listOf(stamped) + savedProjects
                }
                saveProjects(context, savedProjects)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartScreen(
    customerInput: String,
    onCustomerInputChange: (String) -> Unit,
    savedProjects: List<SavedProject>,
    onStartNew: (String) -> Unit,
    onOpenProject: (SavedProject) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Aydeniz Metal • Projeler", color = Color.White, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1F4E78))
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFFF3F6F9)),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Yeni Müşteri Projesi", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        OutlinedTextField(
                            value = customerInput,
                            onValueChange = onCustomerInputChange,
                            label = { Text("Müşteri İsmi") },
                            placeholder = { Text("Örn: Ahmet Bey / Karşıyaka Villa") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onStartNew(customerInput) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Hazır Çerçeve ile Başla")
                        }
                    }
                }
            }

            item {
                Text("Kayıtlı Projeler (${savedProjects.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }

            if (savedProjects.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Text(
                            "Henüz kayıtlı proje yok. Yukarıdan müşteri ismi girip başlayabilirsin.",
                            modifier = Modifier.padding(14.dp),
                            color = Color(0xFF546E7A)
                        )
                    }
                }
            } else {
                items(savedProjects, key = { it.id }) { proj ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenProject(proj) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proj.customerName, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text("${proj.pozlar.size} Poz • Devam etmek için dokun", fontSize = 12.sp, color = Color(0xFF546E7A))
                            }
                            IconButton(onClick = { onDeleteProject(proj.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Sil", tint = Color(0xFFC62828))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceScreen(
    project: SavedProject,
    onBackToHome: () -> Unit,
    onSaveProject: (SavedProject) -> Unit
) {
    var pozlar by remember(project.id) { mutableStateOf(project.pozlar) }
    var activePozIndex by remember(project.id) { mutableStateOf(0) }
    val currentPoz = pozlar.getOrElse(activePozIndex) { pozlar.first() }

    // Undo / Redo yığınları (aktif poz için)
    var undoStack by remember(currentPoz.id) { mutableStateOf(listOf<CellNode>()) }
    var redoStack by remember(currentPoz.id) { mutableStateOf(listOf<CellNode>()) }

    var selectedId by remember(currentPoz.id) { mutableStateOf<String?>(null) }
    var kayitMode by remember { mutableStateOf(KayitSplitMode.HALF) }
    var activeTab by remember { mutableStateOf(0) } // 0: Çizim, 1: Malzeme & Optimizasyon
    var saveMessage by remember { mutableStateOf<String?>(null) }

    // Sürükle-bırak durumu
    var activeDragTool by remember { mutableStateOf<DragTool?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var canvasBounds by remember { mutableStateOf(Rect.Zero) }
    var dropTargetId by remember { mutableStateOf<String?>(null) }

    // Ölçü düzenleme
    var editingNode by remember { mutableStateOf<CellNode?>(null) }
    var editWText by remember { mutableStateOf("") }
    var editHText by remember { mutableStateOf("") }

    fun updateCurrentPoz(transform: (PozItem) -> PozItem, pushUndo: Boolean = true) {
        val oldRoot = currentPoz.root
        val updatedPoz = transform(currentPoz)
        if (pushUndo && updatedPoz.root != oldRoot) {
            undoStack = (undoStack + oldRoot).takeLast(30)
            redoStack = emptyList()
        }
        pozlar = pozlar.mapIndexed { idx, item -> if (idx == activePozIndex) updatedPoz else item }
        saveMessage = null
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.last()
        undoStack = undoStack.dropLast(1)
        redoStack = redoStack + currentPoz.root
        pozlar = pozlar.mapIndexed { idx, item -> if (idx == activePozIndex) item.copy(root = prev) else item }
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.last()
        redoStack = redoStack.dropLast(1)
        undoStack = undoStack + currentPoz.root
        pozlar = pozlar.mapIndexed { idx, item -> if (idx == activePozIndex) item.copy(root = next) else item }
    }

    fun applyKayitDrop(targetId: String, tool: DragTool) {
        val axis = if (tool == DragTool.YATAY_KAYIT) "H" else "V"
        updateCurrentPoz({ poz ->
            poz.copy(root = splitNode(poz.root, targetId, axis, kayitMode))
        })
        selectedId = targetId
    }

    fun applyDoorOrSash(type: CellContent, arrowDir: ArrowDir) {
        val targetId = selectedId ?: findFirstLeafId(currentPoz.root) ?: return
        updateCurrentPoz({ poz ->
            poz.copy(root = setContentOnLeaf(poz.root, targetId, SashOrDoor(type, arrowDir, hasThreshold = true)))
        })
        selectedId = targetId
    }

    val report = remember(pozlar) { computeProjectReport(pozlar, stockBarLengthMm = 6000) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackToHome) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Projeler", tint = Color.White)
                    }
                },
                title = {
                    Column {
                        Text(project.customerName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("${currentPoz.title} • ${currentPoz.widthMm}×${currentPoz.heightMm} mm", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                },
                actions = {
                    IconButton(onClick = { undo() }, enabled = undoStack.isNotEmpty()) {
                        Icon(Icons.Default.Undo, contentDescription = "Geri Al", tint = Color.White)
                    }
                    IconButton(onClick = { redo() }, enabled = redoStack.isNotEmpty()) {
                        Icon(Icons.Default.Redo, contentDescription = "İleri Al", tint = Color.White)
                    }
                    IconButton(onClick = {
                        onSaveProject(project.copy(pozlar = pozlar))
                        saveMessage = "Kaydedildi"
                    }) {
                        Icon(Icons.Default.Save, contentDescription = "Kaydet", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1F4E78))
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFFF3F6F9))
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Poz sekmeleri + Poz Ekle
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pozlar.forEachIndexed { idx, p ->
                            FilterChip(
                                selected = idx == activePozIndex,
                                onClick = {
                                    activePozIndex = idx
                                    selectedId = null
                                },
                                label = { Text(p.title) }
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                val nextNum = pozlar.size + 1
                                val newPoz = PozItem(
                                    id = "poz_${System.currentTimeMillis()}",
                                    title = "Poz $nextNum",
                                    widthMm = currentPoz.widthMm,
                                    heightMm = currentPoz.heightMm,
                                    profileSeries = currentPoz.profileSeries,
                                    root = CellNode("root", currentPoz.widthMm, currentPoz.heightMm)
                                )
                                pozlar = pozlar + newPoz
                                activePozIndex = pozlar.lastIndex
                                selectedId = null
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Poz Ekle")
                        }
                    }
                }

                // Ekran modu: Çizim vs Malzeme & Kesim Optimizasyonu
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            label = { Text("Çizim & Düzen") }
                        )
                        FilterChip(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            label = { Text("Malzeme & Kesim Optimizasyonu") }
                        )
                        if (saveMessage != null) {
                            Text(saveMessage!!, color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterVertically))
                        }
                    }
                }

                if (activeTab == 0) {
                    // Çerçeve ölçü & seri
                    item {
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = currentPoz.widthMm.toString(),
                                        onValueChange = { txt ->
                                            txt.toIntOrNull()?.coerceIn(400, 9000)?.let { w ->
                                                updateCurrentPoz({ it.copy(widthMm = w, root = resizeTree(it.root, w, it.heightMm)) })
                                            }
                                        },
                                        label = { Text("Genişlik (mm)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = currentPoz.heightMm.toString(),
                                        onValueChange = { txt ->
                                            txt.toIntOrNull()?.coerceIn(400, 6000)?.let { h ->
                                                updateCurrentPoz({ it.copy(heightMm = h, root = resizeTree(it.root, it.widthMm, h)) })
                                            }
                                        },
                                        label = { Text("Yükseklik (mm)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Kayıt Bölme:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    KayitSplitMode.entries.forEach { m ->
                                        FilterChip(
                                            selected = kayitMode == m,
                                            onClick = { kayitMode = m },
                                            label = { Text(m.label) }
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = {
                                        val nextSeries = if (currentPoz.profileSeries == "Aldoks") "C60" else "Aldoks"
                                        updateCurrentPoz({ it.copy(profileSeries = nextSeries) }, pushUndo = false)
                                    }) {
                                        Text(currentPoz.profileSeries)
                                    }
                                }
                            }
                        }
                    }

                    // Sürükle-bırak kayıtlar
                    item {
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Sürükle-Bırak Kayıt", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DragChip(
                                        text = "Dikey Kayıt",
                                        color = Color(0xFF1F4E78),
                                        modifier = Modifier.weight(1f),
                                        onStart = { activeDragTool = DragTool.DIKEY_KAYIT; dragPos = it },
                                        onMove = { dragPos = it; dropTargetId = findLeafAtPoint(currentPoz.root, canvasBounds, it) },
                                        onEnd = {
                                            val t = dropTargetId ?: selectedId ?: "root"
                                            applyKayitDrop(t, DragTool.DIKEY_KAYIT)
                                            activeDragTool = null; dropTargetId = null
                                        }
                                    )
                                    DragChip(
                                        text = "Yatay Kayıt",
                                        color = Color(0xFF37474F),
                                        modifier = Modifier.weight(1f),
                                        onStart = { activeDragTool = DragTool.YATAY_KAYIT; dragPos = it },
                                        onMove = { dragPos = it; dropTargetId = findLeafAtPoint(currentPoz.root, canvasBounds, it) },
                                        onEnd = {
                                            val t = dropTargetId ?: selectedId ?: "root"
                                            applyKayitDrop(t, DragTool.YATAY_KAYIT)
                                            activeDragTool = null; dropTargetId = null
                                        }
                                    )
                                }

                                Text("Doğrudan Kapı / Kanat Ekle (Ok sola → sağa açılır, ok sağa → sola açılır)", fontSize = 12.sp, color = Color(0xFF455A64))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(onClick = { applyDoorOrSash(CellContent.DOOR, ArrowDir.LEFT) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("Kapı Sola", fontSize = 11.sp)
                                    }
                                    Button(onClick = { applyDoorOrSash(CellContent.DOOR, ArrowDir.RIGHT) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("Kapı Sağa", fontSize = 11.sp)
                                    }
                                    FilledTonalButton(onClick = { applyDoorOrSash(CellContent.SASH, ArrowDir.LEFT) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("Kanat Sola", fontSize = 11.sp)
                                    }
                                    FilledTonalButton(onClick = { applyDoorOrSash(CellContent.SASH, ArrowDir.RIGHT) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("Kanat Sağa", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    // 3D görünümlü çerçeve çizimi
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.shadow(6.dp, RoundedCornerShape(14.dp))
                        ) {
                            val aspect = (currentPoz.widthMm.toFloat() / currentPoz.heightMm.toFloat()).coerceIn(0.45f, 1.85f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                                    .aspectRatio(aspect)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFFD8E6F2), Color(0xFFF7FAFC), Color(0xFFC3D5E4))
                                        ),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .border(5.dp, Color(0xFF263238), RoundedCornerShape(6.dp))
                                    .onGloballyPositioned { canvasBounds = it.boundsInRoot() }
                            ) {
                                Tree3DView(
                                    node = currentPoz.root,
                                    selectedId = selectedId,
                                    dropTargetId = dropTargetId,
                                    onSelect = { selectedId = it.id },
                                    onEditSize = {
                                        editingNode = it
                                        editWText = it.widthMm.toString()
                                        editHText = it.heightMm.toString()
                                    }
                                )
                            }
                        }
                    }

                    // Seçili bölme aksiyonları (Ölçü değiştir, Eşik Sil / Geri Getir, Temizle)
                    item {
                        val selNode = selectedId?.let { findNode(currentPoz.root, it) }
                        if (selNode != null) {
                            Card(shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Seçili Bölme: ${selNode.widthMm}×${selNode.heightMm} mm", fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            editingNode = selNode
                                            editWText = selNode.widthMm.toString()
                                            editHText = selNode.heightMm.toString()
                                        }) {
                                            Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Ölçü Değiştir")
                                        }
                                        val c = selNode.content
                                        if (c != null && c.type == CellContent.DOOR) {
                                            if (c.hasThreshold) {
                                                Button(
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                                                    onClick = {
                                                        updateCurrentPoz({ poz ->
                                                            poz.copy(root = setThreshold(poz.root, selNode.id, false))
                                                        })
                                                    }
                                                ) {
                                                    Text("Eşik Sil (${selNode.widthMm} mm)")
                                                }
                                            } else {
                                                OutlinedButton(onClick = {
                                                    updateCurrentPoz({ poz ->
                                                        poz.copy(root = setThreshold(poz.root, selNode.id, true))
                                                    })
                                                }) {
                                                    Text("Eşik Geri Getir")
                                                }
                                            }
                                        }
                                        if (selNode.id != "root") {
                                            TextButton(onClick = {
                                                updateCurrentPoz({ poz -> poz.copy(root = removeNode(poz.root, selNode.id)) })
                                                selectedId = null
                                            }) {
                                                Text("Sil", color = Color(0xFFC62828))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Malzeme listesi + Kesim optimizasyonu
                    item {
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Malzeme Listesi (${project.customerName})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text("Kasa (eşik düşülmüş): ${"%.2f".format(report.kasaMeters)} m")
                                Text("Düşülen Toplam Eşik: ${"%.2f".format(report.esikDusulenMeters)} m (${report.esikSilinenAdet} kapı)")
                                Text("Kayıt: ${"%.2f".format(report.kayitMeters)} m")
                                Text("Kapı / Kanat: ${"%.2f".format(report.kanatMeters)} m")
                            }
                        }
                    }
                    item {
                        OptimizationSection(title = "Kasa Boy Optimizasyonu (6000 mm)", bars = report.kasaBars)
                    }
                    item {
                        OptimizationSection(title = "Kayıt Boy Optimizasyonu (6000 mm)", bars = report.kayitBars)
                    }
                    item {
                        OptimizationSection(title = "Kanat Boy Optimizasyonu (6000 mm)", bars = report.kanatBars)
                    }
                }
            }

            // Sürükle-bırak hayalet etiketi
            if (activeDragTool != null) {
                Surface(
                    modifier = Modifier.offset {
                        IntOffset((dragPos.x - 50f).roundToInt(), (dragPos.y - 45f).roundToInt())
                    },
                    color = Color(0xFF1F4E78),
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 8.dp
                ) {
                    Text(
                        text = if (activeDragTool == DragTool.YATAY_KAYIT) "Yatay Kayıt" else "Dikey Kayıt (${kayitMode.label})",
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    editingNode?.let { node ->
        AlertDialog(
            onDismissRequest = { editingNode = null },
            title = { Text("Ölçü Değiştir") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editWText, onValueChange = { editWText = it }, label = { Text("Genişlik (mm)") }, singleLine = true)
                    OutlinedTextField(value = editHText, onValueChange = { editHText = it }, label = { Text("Yükseklik (mm)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val w = editWText.toIntOrNull()?.coerceAtLeast(150) ?: node.widthMm
                    val h = editHText.toIntOrNull()?.coerceAtLeast(150) ?: node.heightMm
                    updateCurrentPoz({ poz -> poz.copy(root = updateNodeSize(poz.root, node.id, w, h)) })
                    editingNode = null
                }) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = { editingNode = null }) { Text("İptal") }
            }
        )
    }
}

@Composable
private fun OptimizationSection(title: String, bars: List<StockBarPlan>) {
    Card(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$title • Toplam: ${bars.size} Boy", fontWeight = FontWeight.Bold)
            if (bars.isEmpty()) {
                Text("Bu grup için kesim parçası yok.", fontSize = 12.sp, color = Color(0xFF607D8B))
            } else {
                bars.forEach { bar ->
                    val cuts = bar.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }
                    Text("Boy ${bar.barIndex}: $cuts  |  Fire: ${bar.wasteMm} mm", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun DragChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onStart: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onEnd: () -> Unit
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var localOffset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .pointerInput(text) {
                detectDragGestures(
                    onDragStart = { local -> localOffset = local; onStart(origin + local) },
                    onDrag = { change, delta -> change.consume(); localOffset += delta; onMove(origin + localOffset) },
                    onDragEnd = onEnd,
                    onDragCancel = onEnd
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun Tree3DView(
    node: CellNode,
    selectedId: String?,
    dropTargetId: String?,
    onSelect: (CellNode) -> Unit,
    onEditSize: (CellNode) -> Unit
) {
    val isSelected = node.id == selectedId
    val isDrop = node.id == dropTargetId && node.children.isEmpty()

    if (node.children.isNotEmpty()) {
        if (node.splitAxis == "H") {
            val totalH = node.children.sumOf { it.heightMm.coerceAtLeast(1) }.toFloat()
            Column(modifier = Modifier.fillMaxSize()) {
                node.children.forEachIndexed { idx, child ->
                    val w = (child.heightMm.coerceAtLeast(1) / totalH).coerceAtLeast(0.05f)
                    Box(modifier = Modifier.weight(w).fillMaxWidth()) {
                        Tree3DView(child, selectedId, dropTargetId, onSelect, onEditSize)
                    }
                    if (idx < node.children.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .background(Brush.verticalGradient(listOf(Color(0xFF4F6D8A), Color(0xFF1F4E78), Color(0xFF122C45))))
                        )
                    }
                }
            }
        } else {
            val totalW = node.children.sumOf { it.widthMm.coerceAtLeast(1) }.toFloat()
            Row(modifier = Modifier.fillMaxSize()) {
                node.children.forEachIndexed { idx, child ->
                    val w = (child.widthMm.coerceAtLeast(1) / totalW).coerceAtLeast(0.05f)
                    Box(modifier = Modifier.weight(w).fillMaxHeight()) {
                        Tree3DView(child, selectedId, dropTargetId, onSelect, onEditSize)
                    }
                    if (idx < node.children.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(8.dp)
                                .fillMaxHeight()
                                .background(Brush.horizontalGradient(listOf(Color(0xFF4F6D8A), Color(0xFF1F4E78), Color(0xFF122C45))))
                        )
                    }
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = if (isDrop || isSelected) 3.dp else 1.dp,
                    color = when {
                        isDrop -> Color(0xFFFF9800)
                        isSelected -> Color(0xFF1F4E78)
                        else -> Color(0xFF78909C)
                    }
                )
                .pointerInput(node.id) {
                    detectTapGestures(
                        onTap = { onSelect(node) },
                        onLongPress = { onEditSize(node) }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRealisticGlass(size)
                node.content?.let { drawLeaf3D(it) }
            }
            Text(
                "${node.widthMm}×${node.heightMm}",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF102027),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 3.dp)
                    .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

private fun DrawScope.drawRealisticGlass(size: Size) {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0x33FFFFFF), Color(0x11B3E5FC), Color(0x28546E7A)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawLine(
        color = Color.White.copy(alpha = 0.55f),
        start = Offset(size.width * 0.15f, 0f),
        end = Offset(size.width * 0.55f, size.height),
        strokeWidth = 6f
    )
}

private fun DrawScope.drawLeaf3D(content: SashOrDoor) {
    val pad = 7.dp.toPx()
    val w = size.width - pad * 2
    val h = size.height - pad * 2
    if (w <= 0f || h <= 0f) return

    val frameColor = if (content.type == CellContent.DOOR) Color(0xFF7B3F1D) else Color(0xFF2E7D32)
    drawRect(
        color = frameColor,
        topLeft = Offset(pad, pad),
        size = Size(w, h),
        style = Stroke(width = 4.dp.toPx())
    )

    // Ok sola -> sağa açılır (kol sağda); Ok sağa -> sola açılır (kol solda)
    val opensRight = content.arrowDir == ArrowDir.LEFT
    val hingeX = if (opensRight) pad else pad + w
    val handleX = if (opensRight) pad + w - 14.dp.toPx() else pad + 14.dp.toPx()
    val midY = pad + h * 0.55f

    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
    val triangle = Path().apply {
        moveTo(hingeX, pad)
        lineTo(if (opensRight) pad + w else pad, midY)
        lineTo(hingeX, pad + h)
    }
    drawPath(triangle, color = frameColor.copy(alpha = 0.75f), style = Stroke(width = 2.dp.toPx(), pathEffect = dash))

    val startX = if (content.arrowDir == ArrowDir.LEFT) pad + w * 0.75f else pad + w * 0.25f
    val endX = if (content.arrowDir == ArrowDir.LEFT) pad + w * 0.25f else pad + w * 0.75f
    val arrowY = pad + h * 0.5f
    drawLine(frameColor, Offset(startX, arrowY), Offset(endX, arrowY), strokeWidth = 3.5.dp.toPx())

    drawCircle(Color(0xFF111111), radius = 6.5.dp.toPx(), center = Offset(handleX, midY))

    if (content.type == CellContent.DOOR && !content.hasThreshold) {
        drawLine(
            color = Color(0xFFD32F2F),
            start = Offset(pad, size.height - 2.dp.toPx()),
            end = Offset(pad + w, size.height - 2.dp.toPx()),
            strokeWidth = 5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        )
    }
}

private fun splitNode(node: CellNode, targetId: String, axis: String, mode: KayitSplitMode): CellNode {
    if (node.id == targetId) {
        val parts = mode.parts
        val children = if (axis == "H") {
            val baseH = (node.heightMm / parts).coerceAtLeast(150)
            val rem = node.heightMm - baseH * (parts - 1)
            (0 until parts).map { i ->
                CellNode("${node.id}_h${System.nanoTime()}_$i", node.widthMm, if (i == parts - 1) rem else baseH)
            }
        } else {
            val baseW = (node.widthMm / parts).coerceAtLeast(150)
            val rem = node.widthMm - baseW * (parts - 1)
            (0 until parts).map { i ->
                CellNode("${node.id}_v${System.nanoTime()}_$i", if (i == parts - 1) rem else baseW, node.heightMm)
            }
        }
        return node.copy(splitAxis = axis, children = children, content = null)
    }
    if (node.children.isEmpty()) return node
    return node.copy(children = node.children.map { splitNode(it, targetId, axis, mode) })
}

private fun setContentOnLeaf(node: CellNode, targetId: String, content: SashOrDoor): CellNode {
    if (node.id == targetId && node.children.isEmpty()) return node.copy(content = content)
    return node.copy(children = node.children.map { setContentOnLeaf(it, targetId, content) })
}

private fun setThreshold(node: CellNode, targetId: String, hasThreshold: Boolean): CellNode {
    if (node.id == targetId && node.content != null) {
        return node.copy(content = node.content.copy(hasThreshold = hasThreshold))
    }
    return node.copy(children = node.children.map { setThreshold(it, targetId, hasThreshold) })
}

private fun updateNodeSize(node: CellNode, targetId: String, newW: Int, newH: Int): CellNode {
    if (node.id == targetId) return node.copy(widthMm = newW, heightMm = newH)
    if (node.children.isEmpty()) return node
    val updated = node.children.map { updateNodeSize(it, targetId, newW, newH) }
    val sumW = if (node.splitAxis == "V") updated.sumOf { it.widthMm } else node.widthMm
    val sumH = if (node.splitAxis == "H") updated.sumOf { it.heightMm } else node.heightMm
    return node.copy(widthMm = sumW, heightMm = sumH, children = updated)
}

private fun resizeTree(node: CellNode, newW: Int, newH: Int): CellNode {
    if (node.children.isEmpty()) return node.copy(widthMm = newW, heightMm = newH)
    val scaled = if (node.splitAxis == "H") {
        val oldSum = node.children.sumOf { it.heightMm }.coerceAtLeast(1)
        node.children.mapIndexed { i, ch ->
            val chH = if (i == node.children.lastIndex) (newH - node.children.dropLast(1).sumOf { (it.heightMm * newH) / oldSum }).coerceAtLeast(150)
            else ((ch.heightMm * newH) / oldSum).coerceAtLeast(150)
            resizeTree(ch, newW, chH)
        }
    } else {
        val oldSum = node.children.sumOf { it.widthMm }.coerceAtLeast(1)
        node.children.mapIndexed { i, ch ->
            val chW = if (i == node.children.lastIndex) (newW - node.children.dropLast(1).sumOf { (it.widthMm * newW) / oldSum }).coerceAtLeast(150)
            else ((ch.widthMm * newW) / oldSum).coerceAtLeast(150)
            resizeTree(ch, chW, newH)
        }
    }
    return node.copy(widthMm = newW, heightMm = newH, children = scaled)
}

private fun removeNode(node: CellNode, targetId: String): CellNode {
    if (node.children.isEmpty()) return node
    val filtered = node.children.filterNot { it.id == targetId }
    if (filtered.size == 1 && filtered.first().children.isEmpty()) {
        return filtered.first().copy(id = node.id, widthMm = node.widthMm, heightMm = node.heightMm)
    }
    return node.copy(children = filtered.map { removeNode(it, targetId) })
}

private fun findNode(node: CellNode, targetId: String): CellNode? {
    if (node.id == targetId) return node
    for (c in node.children) findNode(c, targetId)?.let { return it }
    return null
}

private fun findFirstLeafId(node: CellNode): String? {
    if (node.children.isEmpty()) return node.id
    return node.children.firstNotNullOfOrNull { findFirstLeafId(it) }
}

private fun findLeafAtPoint(node: CellNode, bounds: Rect, point: Offset): String? {
    if (!bounds.contains(point)) return null
    val rx = ((point.x - bounds.left) / bounds.width.coerceAtLeast(1f)).coerceIn(0f, 0.999f)
    val ry = ((point.y - bounds.top) / bounds.height.coerceAtLeast(1f)).coerceIn(0f, 0.999f)

    fun walk(cur: CellNode, x0: Float, x1: Float, y0: Float, y1: Float): String? {
        if (cur.children.isEmpty()) return cur.id
        if (cur.splitAxis == "H") {
            val totalH = cur.children.sumOf { it.heightMm }.toFloat().coerceAtLeast(1f)
            var cursor = y0
            for (ch in cur.children) {
                val next = cursor + (y1 - y0) * (ch.heightMm / totalH)
                if (ry in cursor..next) return walk(ch, x0, x1, cursor, next)
                cursor = next
            }
            return cur.children.last().id
        } else {
            val totalW = cur.children.sumOf { it.widthMm }.toFloat().coerceAtLeast(1f)
            var cursor = x0
            for (ch in cur.children) {
                val next = cursor + (x1 - x0) * (ch.widthMm / totalW)
                if (rx in cursor..next) return walk(ch, cursor, next, y0, y1)
                cursor = next
            }
            return cur.children.last().id
        }
    }
    return walk(node, 0f, 1f, 0f, 1f)
}

private fun computeProjectReport(pozlar: List<PozItem>, stockBarLengthMm: Int): ProjectReport {
    val kasaCuts = mutableListOf<CutPiece>()
    val kayitCuts = mutableListOf<CutPiece>()
    val kanatCuts = mutableListOf<CutPiece>()
    var esikDusulenMm = 0
    var esikSilinenAdet = 0

    pozlar.forEach { poz ->
        var pozEsikDusulenMm = 0
        fun walk(n: CellNode) {
            if (n.children.isNotEmpty()) {
                val count = n.children.size - 1
                repeat(count) {
                    val len = if (n.splitAxis == "H") n.widthMm else n.heightMm
                    kayitCuts += CutPiece("${poz.title}-Kayıt", len)
                }
                n.children.forEach { walk(it) }
            } else {
                val c = n.content
                if (c != null) {
                    kanatCuts += CutPiece("${poz.title}-KanatY", n.heightMm)
                    kanatCuts += CutPiece("${poz.title}-KanatY", n.heightMm)
                    kanatCuts += CutPiece("${poz.title}-KanatG", n.widthMm)
                    kanatCuts += CutPiece("${poz.title}-KanatG", n.widthMm)
                    if (c.type == CellContent.DOOR && !c.hasThreshold) {
                        pozEsikDusulenMm += n.widthMm
                        esikSilinenAdet += 1
                    }
                }
            }
        }
        walk(poz.root)

        val rawKasaMm = poz.widthMm * 2 + poz.heightMm * 2
        val netKasaMm = (rawKasaMm - pozEsikDusulenMm).coerceAtLeast(0)
        esikDusulenMm += pozEsikDusulenMm

        kasaCuts += CutPiece("${poz.title}-KasaY", poz.heightMm)
        kasaCuts += CutPiece("${poz.title}-KasaY", poz.heightMm)
        kasaCuts += CutPiece("${poz.title}-KasaG", poz.widthMm)
        if (netKasaMm > poz.heightMm * 2 + poz.widthMm) {
            val altGenislik = (netKasaMm - (poz.heightMm * 2 + poz.widthMm)).coerceAtLeast(0)
            if (altGenislik > 0) kasaCuts += CutPiece("${poz.title}-Eşik", altGenislik)
        }
    }

    return ProjectReport(
        kasaMeters = kasaCuts.sumOf { it.lengthMm } / 1000.0,
        kayitMeters = kayitCuts.sumOf { it.lengthMm } / 1000.0,
        kanatMeters = kanatCuts.sumOf { it.lengthMm } / 1000.0,
        esikDusulenMeters = esikDusulenMm / 1000.0,
        esikSilinenAdet = esikSilinenAdet,
        stockBarLengthMm = stockBarLengthMm,
        kasaBars = optimizeStockBars(kasaCuts, stockBarLengthMm),
        kayitBars = optimizeStockBars(kayitCuts, stockBarLengthMm),
        kanatBars = optimizeStockBars(kanatCuts, stockBarLengthMm)
    )
}

private fun optimizeStockBars(pieces: List<CutPiece>, stockMm: Int): List<StockBarPlan> {
    val sorted = pieces.filter { it.lengthMm > 0 }.sortedByDescending { it.lengthMm }
    val bins = mutableListOf<MutableList<CutPiece>>()
    val loads = mutableListOf<Int>()

    for (p in sorted) {
        val len = p.lengthMm.coerceAtMost(stockMm)
        var placed = false
        for (i in bins.indices) {
            if (loads[i] + len <= stockMm) {
                bins[i].add(p)
                loads[i] += len
                placed = true
                break
            }
        }
        if (!placed) {
            bins.add(mutableListOf(p))
            loads.add(len)
        }
    }
    return bins.mapIndexed { i, list ->
        StockBarPlan(i + 1, stockMm, list, (stockMm - loads[i]).coerceAtLeast(0))
    }
}

private const val PREFS_NAME = "aydeniz_projects_prefs"
private const val KEY_PROJECTS = "projects_json"

private fun saveProjects(context: Context, projects: List<SavedProject>) {
    val arr = JSONArray()
    projects.forEach { proj ->
        val obj = JSONObject()
        obj.put("id", proj.id)
        obj.put("customerName", proj.customerName)
        obj.put("updatedAt", proj.updatedAt)
        val pArr = JSONArray()
        proj.pozlar.forEach { p ->
            val pObj = JSONObject()
            pObj.put("id", p.id)
            pObj.put("title", p.title)
            pObj.put("widthMm", p.widthMm)
            pObj.put("heightMm", p.heightMm)
            pObj.put("profileSeries", p.profileSeries)
            pObj.put("root", nodeToJson(p.root))
            pArr.put(pObj)
        }
        obj.put("pozlar", pArr)
        arr.put(obj)
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PROJECTS, arr.toString())
        .apply()
}

private fun loadProjects(context: Context): List<SavedProject> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PROJECTS, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            val pArr = obj.getJSONArray("pozlar")
            val pozlar = (0 until pArr.length()).map { j ->
                val pObj = pArr.getJSONObject(j)
                PozItem(
                    id = pObj.getString("id"),
                    title = pObj.getString("title"),
                    widthMm = pObj.getInt("widthMm"),
                    heightMm = pObj.getInt("heightMm"),
                    profileSeries = pObj.optString("profileSeries", "Aldoks"),
                    root = jsonToNode(pObj.getJSONObject("root"))
                )
            }
            SavedProject(
                id = obj.getString("id"),
                customerName = obj.getString("customerName"),
                updatedAt = obj.optLong("updatedAt", 0L),
                pozlar = pozlar
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun nodeToJson(node: CellNode): JSONObject = JSONObject().apply {
    put("id", node.id)
    put("widthMm", node.widthMm)
    put("heightMm", node.heightMm)
    put("splitAxis", node.splitAxis)
    node.content?.let { c ->
        put("content", JSONObject().apply {
            put("type", c.type.name)
            put("arrowDir", c.arrowDir.name)
            put("hasThreshold", c.hasThreshold)
        })
    }
    val chArr = JSONArray()
    node.children.forEach { chArr.put(nodeToJson(it)) }
    put("children", chArr)
}

private fun jsonToNode(obj: JSONObject): CellNode {
    val contentObj = obj.optJSONObject("content")
    val content = contentObj?.let {
        SashOrDoor(
            type = CellContent.valueOf(it.optString("type", "DOOR")),
            arrowDir = ArrowDir.valueOf(it.optString("arrowDir", "LEFT")),
            hasThreshold = it.optBoolean("hasThreshold", true)
        )
    }
    val chArr = obj.optJSONArray("children") ?: JSONArray()
    val children = (0 until chArr.length()).map { jsonToNode(chArr.getJSONObject(it)) }
    return CellNode(
        id = obj.getString("id"),
        widthMm = obj.getInt("widthMm"),
        heightMm = obj.getInt("heightMm"),
        splitAxis = obj.optString("splitAxis", "NONE"),
        children = children,
        content = content
    )
}
