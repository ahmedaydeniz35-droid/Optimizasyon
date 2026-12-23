package com.aydenizmetal.kesim

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

private enum class DragTool { DIKEY_KAYIT, YATAY_KAYIT }
private enum class ArrowDir { LEFT, RIGHT }
private enum class CellContent { DOOR, SASH }
private enum class ExportFormat(val ext: String, val mime: String) { JPG("jpg", "image/jpeg"), PDF("pdf", "application/pdf") }

private enum class ProfileColor(
    val label: String,
    val lightHex: Long,
    val midHex: Long,
    val darkHex: Long
) {
    METALLIC_GRAY("Metalik Gri", 0xFFD1D5DB, 0xFF94A3B8, 0xFF475569),
    ANTHRACITE("Antrasit", 0xFF475569, 0xFF334155, 0xFF0F172A),
    WHITE("Beyaz", 0xFFFFFFFF, 0xFFE2E8F0, 0xFF94A3B8),
    GOLDEN_OAK("Altın Meşe", 0xFFD4A373, 0xFFA47148, 0xFF5D3A1A),
    BRONZE("Bronz", 0xFF8D6E63, 0xFF5D4037, 0xFF3E2723),
    BLACK("Siyah", 0xFF334155, 0xFF1E293B, 0xFF020617);

    fun light() = Color(lightHex)
    fun mid() = Color(midHex)
    fun dark() = Color(darkHex)
    fun brushH() = Brush.verticalGradient(listOf(light(), mid(), dark()))
    fun brushV() = Brush.horizontalGradient(listOf(light(), mid(), dark()))
    fun frameBrush() = Brush.linearGradient(listOf(light(), mid(), dark()))

    companion object {
        fun fromName(name: String?): ProfileColor =
            entries.firstOrNull { it.name == name } ?: METALLIC_GRAY
    }
}

private data class SeriesSpec(
    val name: String,
    val citaThicknessMm: Double,
    val doubleRowCita: Boolean,
    val edgeDeductionMm: Int,
    val doorBottomBrushMm: Double,
    val kayitDeductionMm: Int
)

private fun getSeriesSpec(series: String): SeriesSpec = when (series) {
    "C60" -> SeriesSpec(
        name = "C60",
        citaThicknessMm = 1.3,
        doubleRowCita = true,
        edgeDeductionMm = 5,
        doorBottomBrushMm = 20.0 + 1.3,
        kayitDeductionMm = 5
    )
    else -> SeriesSpec(
        name = "Aldoks",
        citaThicknessMm = 1.3,
        doubleRowCita = false,
        edgeDeductionMm = 5,
        doorBottomBrushMm = 20.0 + 1.3,
        kayitDeductionMm = 0
    )
}

private data class SashOrDoor(
    val type: CellContent,
    val arrowDir: ArrowDir = ArrowDir.LEFT,
    val hasThreshold: Boolean = true
)

private data class CellNode(
    val id: String,
    val widthMm: Int,
    val heightMm: Int,
    val splitAxis: String = "NONE",
    val children: List<CellNode> = emptyList(),
    val content: SashOrDoor? = null
)

private data class PozItem(
    val id: String,
    val title: String,
    val widthMm: Int,
    val heightMm: Int,
    val profileSeries: String,
    val profileColor: ProfileColor = ProfileColor.METALLIC_GRAY,
    val root: CellNode
)

private data class SavedProject(
    val id: String,
    val customerName: String,
    val updatedAt: Long,
    val pozlar: List<PozItem>
)

private data class CutPiece(val label: String, val lengthMm: Int)
private data class StockBarPlan(val barIndex: Int, val stockMm: Int, val pieces: List<CutPiece>, val wasteMm: Int)

private data class ProjectReport(
    val kasaMeters: Double,
    val kayitMeters: Double,
    val kanatMeters: Double,
    val biniMeters: Double,
    val citaMeters: Double,
    val camAreaM2: Double,
    val esikDusulenMeters: Double,
    val esikSilinenAdet: Int,
    val kasaBars: List<StockBarPlan>,
    val kayitBars: List<StockBarPlan>,
    val kanatBars: List<StockBarPlan>,
    val biniBars: List<StockBarPlan>,
    val citaBars: List<StockBarPlan>
)

private data class ThresholdGap(val startRatio: Float, val endRatio: Float)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF334155),
                    secondary = Color(0xFF64748B),
                    background = Color(0xFFE9EEF3),
                    surface = Color(0xFFFDFEFE)
                )
            ) {
                AydenizApp()
            }
        }
    }
}

@Composable
private fun AydenizApp() {
    val context = LocalContext.current
    var savedProjects by remember { mutableStateOf(loadProjects(context)) }
    var activeProject by remember { mutableStateOf<SavedProject?>(null) }
    var customerInput by remember { mutableStateOf("") }

    if (activeProject == null) {
        HomeScreen(
            customerInput = customerInput,
            onCustomerChange = { customerInput = it },
            projects = savedProjects,
            onStartNew = { name ->
                val clean = name.trim().ifEmpty { "Müşteri" }
                val poz1 = PozItem(
                    id = "poz_1",
                    title = "Poz 1",
                    widthMm = 3200,
                    heightMm = 2700,
                    profileSeries = "C60",
                    profileColor = ProfileColor.METALLIC_GRAY,
                    root = CellNode("root", 3200, 2700)
                )
                activeProject = SavedProject("proj_${System.currentTimeMillis()}", clean, System.currentTimeMillis(), listOf(poz1))
            },
            onOpen = { activeProject = it },
            onDelete = { id ->
                savedProjects = savedProjects.filterNot { it.id == id }
                saveProjects(context, savedProjects)
            }
        )
    } else {
        EditorScreen(
            project = activeProject!!,
            onBack = { activeProject = null },
            onSave = { updated ->
                val stamped = updated.copy(updatedAt = System.currentTimeMillis())
                activeProject = stamped
                val idx = savedProjects.indexOfFirst { it.id == stamped.id }
                savedProjects = if (idx >= 0) savedProjects.toMutableList().apply { set(idx, stamped) } else listOf(stamped) + savedProjects
                saveProjects(context, savedProjects)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    customerInput: String,
    onCustomerChange: (String) -> Unit,
    projects: List<SavedProject>,
    onStartNew: (String) -> Unit,
    onOpen: (SavedProject) -> Unit,
    onDelete: (String) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Aydeniz Metal", color = Color.White, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF334155))
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(Color(0xFFE9EEF3)),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 3.dp, color = Color.White) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Yeni Müşteri Projesi", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color(0xFF334155))
                        OutlinedTextField(
                            value = customerInput,
                            onValueChange = onCustomerChange,
                            label = { Text("Müşteri / İş Adı") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onStartNew(customerInput) },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Hazır Çerçeveyi Aç", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            item {
                Text("Kayıtlı Projeler", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF334155))
            }
            items(projects, key = { it.id }) { proj ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 2.dp,
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(proj) }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(proj.customerName, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF0F172A))
                            Text("${proj.pozlar.size} Poz", fontSize = 13.sp, color = Color(0xFF64748B))
                        }
                        IconButton(onClick = { onDelete(proj.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Sil", tint = Color(0xFFB91C1C))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen(
    project: SavedProject,
    onBack: () -> Unit,
    onSave: (SavedProject) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var pozlar by remember(project.id) { mutableStateOf(project.pozlar) }
    var activePozIndex by remember(project.id) { mutableStateOf(0) }
    val currentPoz = pozlar.getOrElse(activePozIndex) { pozlar.first() }

    var widthDraft by remember(currentPoz.id, currentPoz.widthMm) { mutableStateOf(currentPoz.widthMm.toString()) }
    var heightDraft by remember(currentPoz.id, currentPoz.heightMm) { mutableStateOf(currentPoz.heightMm.toString()) }

    var undoStack by remember(currentPoz.id) { mutableStateOf(listOf<PozItem>()) }
    var redoStack by remember(currentPoz.id) { mutableStateOf(listOf<PozItem>()) }

    var selectedId by remember(currentPoz.id) { mutableStateOf<String?>(findFirstLeafId(currentPoz.root)) }
    var activeTab by remember { mutableStateOf(0) }
    var statusNote by remember { mutableStateOf<String?>(null) }

    var activeDragTool by remember { mutableStateOf<DragTool?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var canvasBounds by remember { mutableStateOf(Rect.Zero) }
    var dropTargetId by remember { mutableStateOf<String?>(null) }

    var editingNode by remember { mutableStateOf<CellNode?>(null) }
    var nodeWText by remember { mutableStateOf("") }
    var nodeHText by remember { mutableStateOf("") }

    fun mutatePoz(transform: (PozItem) -> PozItem, recordUndo: Boolean = true) {
        val prevSnapshot = currentPoz.copy(root = cloneTree(currentPoz.root))
        val next = transform(currentPoz)
        if (recordUndo && next != prevSnapshot) {
            undoStack = (undoStack + prevSnapshot).takeLast(50)
            redoStack = emptyList()
        }
        pozlar = pozlar.mapIndexed { i, item -> if (i == activePozIndex) next else item }
        statusNote = null
    }

    fun resolveTargetLeafId(candidateId: String?): String? {
        if (candidateId != null) {
            val found = findNode(currentPoz.root, candidateId)
            if (found != null && found.children.isEmpty()) return found.id
            if (found != null) return findFirstLeafId(found)
        }
        return findFirstLeafId(currentPoz.root)
    }

    fun applyFrameSizeDraft() {
        val w = widthDraft.trim().toIntOrNull()
        val h = heightDraft.trim().toIntOrNull()
        if (w == null || h == null || w < 300 || h < 300) {
            statusNote = "En az 300 mm gir"
            return
        }
        val cleanW = w.coerceAtMost(12000)
        val cleanH = h.coerceAtMost(8000)
        widthDraft = cleanW.toString()
        heightDraft = cleanH.toString()
        mutatePoz({ it.copy(widthMm = cleanW, heightMm = cleanH, root = resizeTree(it.root, cleanW, cleanH)) })
        focusManager.clearFocus()
        statusNote = "Kasa ölçüsü uygulandı"
    }

    fun applyKayit(candidateId: String?, tool: DragTool) {
        val targetId = resolveTargetLeafId(candidateId) ?: return
        val axis = if (tool == DragTool.YATAY_KAYIT) "H" else "V"
        val updatedRoot = addMullionInSelectedCell(currentPoz.root, targetId, axis)
        mutatePoz({ it.copy(root = updatedRoot) })
        selectedId = findFirstLeafId(findNode(updatedRoot, targetId) ?: updatedRoot)
        statusNote = if (axis == "H") "Seçili göze yatay kayıt eklendi" else "Seçili göze dikey kayıt eklendi"
    }

    fun applyContent(type: CellContent, dir: ArrowDir) {
        val targetId = resolveTargetLeafId(selectedId) ?: return
        mutatePoz({ it.copy(root = setContentOnLeaf(it.root, targetId, SashOrDoor(type, dir, hasThreshold = true))) })
        selectedId = targetId
    }

    val report = remember(pozlar) { computeReport(pozlar, 6000) }
    val thresholdGaps = remember(currentPoz.root) { collectBottomThresholdGaps(currentPoz.root) }

    fun handleExport(format: ExportFormat, share: Boolean) {
        runCatching {
            val file = exportReportCacheFile(context, project.customerName, pozlar, report, format)
            if (share) {
                shareExportedFile(context, file, format.mime)
                statusNote = "${format.ext.uppercase()} paylaşım açıldı"
            } else {
                saveFileToDownloads(context, file, format.mime)
                statusNote = "${format.ext.uppercase()} indirildi (Downloads/AydenizMetal)"
            }
        }.onFailure {
            statusNote = "${format.ext.uppercase()} hatası: ${it.message}"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                },
                title = {
                    Column {
                        Text(project.customerName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "${currentPoz.title} • ${currentPoz.profileSeries} • ${currentPoz.profileColor.label}",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.last()
                            val currentSnapshot = currentPoz.copy(root = cloneTree(currentPoz.root))
                            undoStack = undoStack.dropLast(1)
                            redoStack = (redoStack + currentSnapshot).takeLast(50)
                            pozlar = pozlar.mapIndexed { i, p -> if (i == activePozIndex) prev else p }
                            widthDraft = prev.widthMm.toString()
                            heightDraft = prev.heightMm.toString()
                            selectedId = findNode(prev.root, selectedId ?: "")?.id ?: findFirstLeafId(prev.root)
                            statusNote = "Geri alındı"
                        }
                    }, enabled = undoStack.isNotEmpty()) { Icon(Icons.Default.Undo, null, tint = Color.White) }
                    IconButton(onClick = {
                        if (redoStack.isNotEmpty()) {
                            val next = redoStack.last()
                            val currentSnapshot = currentPoz.copy(root = cloneTree(currentPoz.root))
                            redoStack = redoStack.dropLast(1)
                            undoStack = (undoStack + currentSnapshot).takeLast(50)
                            pozlar = pozlar.mapIndexed { i, p -> if (i == activePozIndex) next else p }
                            widthDraft = next.widthMm.toString()
                            heightDraft = next.heightMm.toString()
                            selectedId = findNode(next.root, selectedId ?: "")?.id ?: findFirstLeafId(next.root)
                            statusNote = "İleri alındı"
                        }
                    }, enabled = redoStack.isNotEmpty()) { Icon(Icons.Default.Redo, null, tint = Color.White) }
                    IconButton(onClick = {
                        onSave(project.copy(pozlar = pozlar))
                        statusNote = "Kaydedildi"
                    }) { Icon(Icons.Default.Save, null, tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF334155))
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).background(Color(0xFFE9EEF3))) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pozlar.forEachIndexed { i, p ->
                            FilterChip(
                                selected = i == activePozIndex,
                                onClick = { activePozIndex = i; selectedId = findFirstLeafId(p.root) },
                                label = { Text(p.title) }
                            )
                        }
                        FilledTonalButton(onClick = {
                            val next = PozItem(
                                id = "poz_${UUID.randomUUID()}",
                                title = "Poz ${pozlar.size + 1}",
                                widthMm = currentPoz.widthMm,
                                heightMm = currentPoz.heightMm,
                                profileSeries = currentPoz.profileSeries,
                                profileColor = currentPoz.profileColor,
                                root = CellNode("root", currentPoz.widthMm, currentPoz.heightMm)
                            )
                            pozlar = pozlar + next
                            activePozIndex = pozlar.lastIndex
                            selectedId = "root"
                        }) { Text("+ Poz") }
                        if (pozlar.size > 1) {
                            TextButton(onClick = {
                                val copy = currentPoz.copy(id = "poz_${UUID.randomUUID()}", title = "Poz ${pozlar.size + 1}")
                                pozlar = pozlar + copy
                                activePozIndex = pozlar.lastIndex
                                statusNote = "Poz kopyalandı"
                            }) { Text("Kopyala") }
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = activeTab == 0, onClick = { activeTab = 0 }, label = { Text("Çizim") })
                        FilterChip(selected = activeTab == 1, onClick = { activeTab = 1 }, label = { Text("Malzeme & Kesim") })
                        if (statusNote != null) {
                            Text(statusNote!!, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155))
                        }
                    }
                }

                if (activeTab == 0) {
                    item {
                        Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp, color = Color.White) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = widthDraft,
                                        onValueChange = { s -> if (s.all { it.isDigit() } && s.length <= 5) widthDraft = s },
                                        label = { Text("Genişlik (mm)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { applyFrameSizeDraft() }),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = heightDraft,
                                        onValueChange = { s -> if (s.all { it.isDigit() } && s.length <= 5) heightDraft = s },
                                        label = { Text("Yükseklik (mm)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { applyFrameSizeDraft() }),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(onClick = { applyFrameSizeDraft() }, modifier = Modifier.height(54.dp)) {
                                        Icon(Icons.Default.Check, contentDescription = "Uygula")
                                    }
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = {
                                        val nextSeries = if (currentPoz.profileSeries == "Aldoks") "C60" else "Aldoks"
                                        mutatePoz({ it.copy(profileSeries = nextSeries) }, recordUndo = false)
                                    }) { Text(currentPoz.profileSeries, fontWeight = FontWeight.Bold) }
                                    ProfileColor.entries.forEach { pc ->
                                        val isChosen = currentPoz.profileColor == pc
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(pc.mid())
                                                .border(
                                                    width = if (isChosen) 3.dp else 1.dp,
                                                    color = if (isChosen) Color(0xFF0F172A) else Color(0xFF94A3B8),
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    mutatePoz({ it.copy(profileColor = pc) }, recordUndo = false)
                                                    statusNote = "Renk: ${pc.label}"
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp, color = Color.White) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DragChip(
                                        text = "Dikey Kayıt",
                                        color = Color(0xFF475569),
                                        modifier = Modifier.weight(1f),
                                        onTap = { applyKayit(selectedId, DragTool.DIKEY_KAYIT) },
                                        onStart = { activeDragTool = DragTool.DIKEY_KAYIT; dragPos = it },
                                        onMove = { dragPos = it; dropTargetId = findLeafAtPoint(currentPoz.root, canvasBounds, it) },
                                        onEnd = {
                                            applyKayit(dropTargetId ?: selectedId, DragTool.DIKEY_KAYIT)
                                            activeDragTool = null; dropTargetId = null
                                        }
                                    )
                                    DragChip(
                                        text = "Yatay Kayıt",
                                        color = Color(0xFF334155),
                                        modifier = Modifier.weight(1f),
                                        onTap = { applyKayit(selectedId, DragTool.YATAY_KAYIT) },
                                        onStart = { activeDragTool = DragTool.YATAY_KAYIT; dragPos = it },
                                        onMove = { dragPos = it; dropTargetId = findLeafAtPoint(currentPoz.root, canvasBounds, it) },
                                        onEnd = {
                                            applyKayit(dropTargetId ?: selectedId, DragTool.YATAY_KAYIT)
                                            activeDragTool = null; dropTargetId = null
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                                ) {
                                    OpeningIconButton(
                                        type = CellContent.DOOR,
                                        arrowDir = ArrowDir.LEFT,
                                        label = "Kapı",
                                        profileColor = currentPoz.profileColor,
                                        modifier = Modifier.weight(1f),
                                        onClick = { applyContent(CellContent.DOOR, ArrowDir.LEFT) }
                                    )
                                    OpeningIconButton(
                                        type = CellContent.DOOR,
                                        arrowDir = ArrowDir.RIGHT,
                                        label = "Kapı",
                                        profileColor = currentPoz.profileColor,
                                        modifier = Modifier.weight(1f),
                                        onClick = { applyContent(CellContent.DOOR, ArrowDir.RIGHT) }
                                    )
                                    OpeningIconButton(
                                        type = CellContent.SASH,
                                        arrowDir = ArrowDir.LEFT,
                                        label = "Kanat",
                                        profileColor = currentPoz.profileColor,
                                        modifier = Modifier.weight(1f),
                                        onClick = { applyContent(CellContent.SASH, ArrowDir.LEFT) }
                                    )
                                    OpeningIconButton(
                                        type = CellContent.SASH,
                                        arrowDir = ArrowDir.RIGHT,
                                        label = "Kanat",
                                        profileColor = currentPoz.profileColor,
                                        modifier = Modifier.weight(1f),
                                        onClick = { applyContent(CellContent.SASH, ArrowDir.RIGHT) }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            shadowElevation = 8.dp,
                            color = Color(0xFFD6DEE6),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val ratio = (currentPoz.widthMm.toFloat() / currentPoz.heightMm.toFloat()).coerceIn(0.45f, 1.8f)
                            val isDoubleCita = currentPoz.profileSeries == "C60"
                            OuterFrame3D(
                                profileColor = currentPoz.profileColor,
                                gaps = thresholdGaps,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                                    .aspectRatio(ratio)
                                    .shadow(10.dp, RoundedCornerShape(6.dp))
                                    .onGloballyPositioned { canvasBounds = it.boundsInRoot() }
                            ) {
                                ProfileTree3D(
                                    node = currentPoz.root,
                                    profileColor = currentPoz.profileColor,
                                    isDoubleCita = isDoubleCita,
                                    selectedId = selectedId,
                                    dropTargetId = dropTargetId,
                                    onSelect = { selectedId = it.id },
                                    onEdit = {
                                        editingNode = it
                                        nodeWText = it.widthMm.toString()
                                        nodeHText = it.heightMm.toString()
                                    }
                                )
                            }
                        }
                    }

                    item {
                        val sel = selectedId?.let { findNode(currentPoz.root, it) }
                        if (sel != null) {
                            Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp, color = Color.White) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${sel.widthMm}×${sel.heightMm}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    OutlinedButton(onClick = {
                                        editingNode = sel
                                        nodeWText = sel.widthMm.toString()
                                        nodeHText = sel.heightMm.toString()
                                    }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                        Icon(Icons.Default.Edit, null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ölçü", fontSize = 12.sp)
                                    }
                                    val c = sel.content
                                    if (c != null) {
                                        OutlinedButton(onClick = {
                                            val nextDir = if (c.arrowDir == ArrowDir.LEFT) ArrowDir.RIGHT else ArrowDir.LEFT
                                            mutatePoz({ it.copy(root = setContentOnLeaf(it.root, sel.id, c.copy(arrowDir = nextDir))) })
                                        }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                            Icon(Icons.Default.SyncAlt, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Yön", fontSize = 12.sp)
                                        }
                                        if (c.type == CellContent.DOOR) {
                                            if (c.hasThreshold) {
                                                Button(
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    onClick = { mutatePoz({ it.copy(root = setThreshold(it.root, sel.id, false)) }) }
                                                ) { Text("Eşik Sil", fontSize = 12.sp) }
                                            } else {
                                                OutlinedButton(
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    onClick = { mutatePoz({ it.copy(root = setThreshold(it.root, sel.id, true)) }) }
                                                ) { Text("Eşik Geri", fontSize = 12.sp) }
                                            }
                                        }
                                    }
                                    if (sel.id != "root") {
                                        IconButton(onClick = {
                                            val nextRoot = mergeParentSplit(currentPoz.root, sel.id)
                                            mutatePoz({ it.copy(root = nextRoot) })
                                            selectedId = resolveTargetLeafId(null)
                                        }) {
                                            Icon(Icons.Default.Merge, contentDescription = "Birleştir", tint = Color(0xFFB91C1C))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val shareText = buildShareText(project.customerName, pozlar, report)
                    item {
                        Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp, color = Color.White) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Malzeme & Çizim Raporu", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                    FilledTonalButton(onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("kesim_listesi", shareText))
                                        statusNote = "Kesim listesi kopyalandı"
                                    }) {
                                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Kopyala")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { handleExport(ExportFormat.JPG, share = false) }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("JPG İndir", fontSize = 12.sp)
                                    }
                                    FilledTonalButton(onClick = { handleExport(ExportFormat.JPG, share = true) }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("JPG Gönder", fontSize = 12.sp)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { handleExport(ExportFormat.PDF, share = false) }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("PDF İndir", fontSize = 12.sp)
                                    }
                                    OutlinedButton(onClick = { handleExport(ExportFormat.PDF, share = true) }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("PDF Gönder", fontSize = 12.sp)
                                    }
                                }
                                Text("Müşteri: ${project.customerName} • ${pozlar.size} Poz", fontSize = 12.sp, color = Color(0xFF475569))
                                Text("Kasa: ${"%.2f".format(report.kasaMeters)} m")
                                Text("Kayıt: ${"%.2f".format(report.kayitMeters)} m")
                                Text("Kapı / Kanat: ${"%.2f".format(report.kanatMeters)} m")
                                Text("Kasa İçi Bini: ${"%.2f".format(report.biniMeters)} m")
                                Text("Cam Çıtası: ${"%.2f".format(report.citaMeters)} m")
                                Text("Cam Alanı: ${"%.2f".format(report.camAreaM2)} m²")
                                Text("Düşülen Eşik: ${"%.2f".format(report.esikDusulenMeters)} m (${report.esikSilinenAdet} kapı)")
                            }
                        }
                    }
                    item { BarPlanCard("Kasa Optimizasyonu (6000 mm)", report.kasaBars) }
                    item { BarPlanCard("Kayıt Optimizasyonu (6000 mm)", report.kayitBars) }
                    item { BarPlanCard("Kanat Optimizasyonu (6000 mm)", report.kanatBars) }
                    item { BarPlanCard("Kasa İçi Bini Optimizasyonu (6000 mm)", report.biniBars) }
                    item { BarPlanCard("Cam Çıtası Optimizasyonu (6000 mm)", report.citaBars) }
                }
            }

            if (activeDragTool != null) {
                Surface(
                    modifier = Modifier.offset { IntOffset((dragPos.x - 55f).roundToInt(), (dragPos.y - 45f).roundToInt()) },
                    color = Color(0xFF334155),
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 8.dp
                ) {
                    Text(
                        if (activeDragTool == DragTool.YATAY_KAYIT) "Yatay Kayıt" else "Dikey Kayıt",
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    editingNode?.let { target ->
        AlertDialog(
            onDismissRequest = { editingNode = null },
            title = { Text("Bölme Ölçüsü (Kardeş dengelenir)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nodeWText,
                        onValueChange = { if (it.all { ch -> ch.isDigit() } && it.length <= 5) nodeWText = it },
                        label = { Text("Genişlik (mm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = nodeHText,
                        onValueChange = { if (it.all { ch -> ch.isDigit() } && it.length <= 5) nodeHText = it },
                        label = { Text("Yükseklik (mm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val w = nodeWText.toIntOrNull()?.coerceIn(150, 12000) ?: target.widthMm
                    val h = nodeHText.toIntOrNull()?.coerceIn(150, 8000) ?: target.heightMm
                    mutatePoz({ it.copy(root = updateNodeSizeBalanced(it.root, target.id, w, h)) })
                    editingNode = null
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { editingNode = null }) { Text("İptal") } }
        )
    }
}

@Composable
private fun OpeningIconButton(
    type: CellContent,
    arrowDir: ArrowDir,
    label: String,
    profileColor: ProfileColor,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF1F5F9),
        border = BorderStroke(1.dp, profileColor.dark().copy(alpha = 0.35f)),
        modifier = modifier
            .height(50.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Canvas(modifier = Modifier.size(28.dp, 26.dp)) {
                val stroke = profileColor.dark()
                drawRect(stroke, Offset(2f, 2f), Size(size.width - 4f, size.height - 4f), style = Stroke(2.2f))
                val hingeLeft = arrowDir == ArrowDir.LEFT
                val hx = if (hingeLeft) 2f else size.width - 2f
                val ox = if (hingeLeft) size.width - 2f else 2f
                val tri = Path().apply {
                    moveTo(hx, 2f)
                    lineTo(ox, size.height / 2f)
                    lineTo(hx, size.height - 2f)
                }
                drawPath(tri, stroke, style = Stroke(1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f)))
                drawCircle(stroke, radius = 2.2f, center = Offset(if (hingeLeft) size.width - 6f else 6f, size.height / 2f))
            }
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155))
        }
    }
}

private fun buildReportLines(customer: String, pozlar: List<PozItem>, r: ProjectReport): List<String> = buildList {
    add("Müşteri: $customer   |   Poz Sayısı: ${pozlar.size}")
    add("Kasa: ${"%.2f".format(r.kasaMeters)} m (${r.kasaBars.size} boy)  |  Kayıt: ${"%.2f".format(r.kayitMeters)} m (${r.kayitBars.size} boy)")
    add("Kanat: ${"%.2f".format(r.kanatMeters)} m (${r.kanatBars.size} boy)  |  Bini: ${"%.2f".format(r.biniMeters)} m (${r.biniBars.size} boy)")
    add("Çıta: ${"%.2f".format(r.citaMeters)} m (${r.citaBars.size} boy)  |  Cam: ${"%.2f".format(r.camAreaM2)} m²")
    add("Düşülen Eşik: ${"%.2f".format(r.esikDusulenMeters)} m (${r.esikSilinenAdet} kapı)")
    add(" ")
    r.kasaBars.forEach { b -> add("Kasa Boy ${b.barIndex}: ${b.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }} | Fire ${b.wasteMm}") }
    r.kayitBars.forEach { b -> add("Kayıt Boy ${b.barIndex}: ${b.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }} | Fire ${b.wasteMm}") }
    r.kanatBars.forEach { b -> add("Kanat Boy ${b.barIndex}: ${b.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }} | Fire ${b.wasteMm}") }
    r.biniBars.forEach { b -> add("Bini Boy ${b.barIndex}: ${b.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }} | Fire ${b.wasteMm}") }
    r.citaBars.forEach { b -> add("Çıta Boy ${b.barIndex}: ${b.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }} | Fire ${b.wasteMm}") }
}

private fun drawPozDiagramOnCanvas(canvas: AndroidCanvas, poz: PozItem, rect: RectF) {
    val isWood = poz.profileColor == ProfileColor.GOLDEN_OAK
    val isDoubleCita = poz.profileSeries == "C60"
    val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = poz.profileColor.midHex.toInt()
        style = Paint.Style.FILL
        if (!isWood) {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                poz.profileColor.lightHex.toInt(),
                poz.profileColor.darkHex.toInt(),
                Shader.TileMode.CLAMP
            )
        }
    }
    val frameBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = poz.profileColor.darkHex.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
    }
    val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#DCE7F2")
        style = Paint.Style.FILL
    }
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#0F172A")
        textSize = 15f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    val title = "${poz.title} (${poz.widthMm}×${poz.heightMm} mm • ${poz.profileSeries} • ${poz.profileColor.label})"
    canvas.drawText(title, rect.left, rect.top - 10f, labelPaint)

    val t = 11f
    canvas.drawRect(rect.left, rect.top, rect.right, rect.top + t, framePaint)
    canvas.drawRect(rect.left, rect.top, rect.left + t, rect.bottom, framePaint)
    canvas.drawRect(rect.right - t, rect.top, rect.right, rect.bottom, framePaint)

    val gaps = mergeGaps(collectBottomThresholdGaps(poz.root))
    var cursor = rect.left
    for (g in gaps) {
        val gs = rect.left + g.startRatio * rect.width()
        val ge = rect.left + g.endRatio * rect.width()
        if (gs > cursor) canvas.drawRect(cursor, rect.bottom - t, gs, rect.bottom, framePaint)
        cursor = ge
    }
    if (cursor < rect.right) canvas.drawRect(cursor, rect.bottom - t, rect.right, rect.bottom, framePaint)

    // 45° gönye çizgileri
    canvas.drawLine(rect.left, rect.top, rect.left + t, rect.top + t, frameBorderPaint)
    canvas.drawLine(rect.right, rect.top, rect.right - t, rect.top + t, frameBorderPaint)
    if (gaps.none { it.startRatio <= 0.02f }) {
        canvas.drawLine(rect.left, rect.bottom, rect.left + t, rect.bottom - t, frameBorderPaint)
    }
    if (gaps.none { it.endRatio >= 0.98f }) {
        canvas.drawLine(rect.right, rect.bottom, rect.right - t, rect.bottom - t, frameBorderPaint)
    }

    // Ahşap damarı (Altın Meşe)
    if (isWood) {
        val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = poz.profileColor.darkHex.toInt()
            alpha = 65
            strokeWidth = 1.2f
        }
        var gx = rect.left + 14f
        while (gx < rect.right - 14f) {
            canvas.drawLine(gx, rect.top + 1.5f, gx + 18f, rect.top + t - 1.5f, grainPaint)
            gx += 28f
        }
    }

    canvas.drawRect(rect, frameBorderPaint)

    val inner = RectF(rect.left + t, rect.top + t, rect.right - t, rect.bottom - t)
    // İç gölge
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        alpha = 38
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    canvas.drawRect(RectF(inner.left + 2f, inner.top + 2f, inner.right - 2f, inner.bottom - 2f), shadowPaint)

    fun drawNode(node: CellNode, r: RectF) {
        if (node.children.isNotEmpty()) {
            if (node.splitAxis == "H") {
                val total = node.children.sumOf { it.heightMm.coerceAtLeast(1) }.toFloat()
                var y = r.top
                node.children.forEachIndexed { i, ch ->
                    val h = r.height() * (ch.heightMm.coerceAtLeast(1) / total)
                    val childRect = RectF(r.left, y, r.right, (y + h).coerceAtMost(r.bottom))
                    drawNode(ch, childRect)
                    if (i < node.children.lastIndex) {
                        canvas.drawRect(r.left, childRect.bottom - 4f, r.right, childRect.bottom + 4f, framePaint)
                        canvas.drawLine(r.left, childRect.bottom - 4f, r.right, childRect.bottom - 4f, frameBorderPaint)
                        canvas.drawLine(r.left, childRect.bottom + 4f, r.right, childRect.bottom + 4f, frameBorderPaint)
                    }
                    y += h
                }
            } else {
                val total = node.children.sumOf { it.widthMm.coerceAtLeast(1) }.toFloat()
                var x = r.left
                node.children.forEachIndexed { i, ch ->
                    val w = r.width() * (ch.widthMm.coerceAtLeast(1) / total)
                    val childRect = RectF(x, r.top, (x + w).coerceAtMost(r.right), r.bottom)
                    drawNode(ch, childRect)
                    if (i < node.children.lastIndex) {
                        canvas.drawRect(childRect.right - 4f, r.top, childRect.right + 4f, r.bottom, framePaint)
                        canvas.drawLine(childRect.right - 4f, r.top, childRect.right - 4f, r.bottom, frameBorderPaint)
                        canvas.drawLine(childRect.right + 4f, r.top, childRect.right + 4f, r.bottom, frameBorderPaint)
                    }
                    x += w
                }
            }
        } else {
            canvas.drawRect(r, glassPaint)
            // Cam çapraz parlama
            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                alpha = 70
                style = Paint.Style.FILL
            }
            val sheen = AndroidPath().apply {
                moveTo(r.left + r.width() * 0.08f, r.top)
                lineTo(r.left + r.width() * 0.34f, r.top)
                lineTo(r.left + r.width() * 0.14f, r.bottom)
                lineTo(r.left, r.bottom)
                close()
            }
            canvas.drawPath(sheen, sheenPaint)

            // Fitil / çıta hattı (C60'ta çift sıra)
            val gasketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = poz.profileColor.darkHex.toInt()
                alpha = 135
                style = Paint.Style.STROKE
                strokeWidth = 1.4f
            }
            canvas.drawRect(RectF(r.left + 2.5f, r.top + 2.5f, r.right - 2.5f, r.bottom - 2.5f), gasketPaint)
            if (isDoubleCita && r.width() > 14f && r.height() > 14f) {
                canvas.drawRect(RectF(r.left + 5.5f, r.top + 5.5f, r.right - 5.5f, r.bottom - 5.5f), gasketPaint)
            }

            node.content?.let { c ->
                val leafStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = poz.profileColor.darkHex.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = if (c.type == CellContent.DOOR) 6f else 4.2f
                }
                val pad = 7f
                val lr = RectF(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad)
                if (lr.width() > 8f && lr.height() > 8f) {
                    canvas.drawRect(lr, leafStroke)
                    canvas.drawLine(lr.left, lr.top, lr.left + 7f, lr.top + 7f, frameBorderPaint)
                    canvas.drawLine(lr.right, lr.top, lr.right - 7f, lr.top + 7f, frameBorderPaint)

                    val opensRight = c.arrowDir == ArrowDir.LEFT
                    val hingeX = if (opensRight) lr.left else lr.right
                    val tipX = if (opensRight) lr.right else lr.left
                    val midY = lr.centerY()

                    val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = poz.profileColor.darkHex.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = 2.2f
                        pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
                    }
                    val tri = AndroidPath().apply {
                        moveTo(hingeX, lr.top)
                        lineTo(tipX, midY)
                        lineTo(hingeX, lr.bottom)
                    }
                    canvas.drawPath(tri, dashPaint)

                    val arrowLen = (lr.width() * 0.28f).coerceIn(14f, 44f)
                    val ax0 = if (opensRight) lr.centerX() - arrowLen / 2f else lr.centerX() + arrowLen / 2f
                    val ax1 = if (opensRight) lr.centerX() + arrowLen / 2f else lr.centerX() - arrowLen / 2f
                    val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = poz.profileColor.darkHex.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = 2.6f
                    }
                    canvas.drawLine(ax0, midY, ax1, midY, arrowPaint)
                    val head = 7f
                    val headDir = if (opensRight) -1f else 1f
                    canvas.drawLine(ax1, midY, ax1 + headDir * head, midY - head, arrowPaint)
                    canvas.drawLine(ax1, midY, ax1 + headDir * head, midY + head, arrowPaint)
                }
            }
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#0F172A")
                textSize = 13f
            }
            canvas.drawText("${node.widthMm}×${node.heightMm}", r.left + 10f, r.top + 22f, tagPaint)
        }
    }
    drawNode(poz.root, inner)
}

private fun exportReportCacheFile(
    context: Context,
    customer: String,
    pozlar: List<PozItem>,
    r: ProjectReport,
    format: ExportFormat
): File {
    val safeName = customer.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifEmpty { "musteri" }
    val outFile = File(context.cacheDir, "aydeniz_${safeName}.${format.ext}")
    val lines = buildReportLines(customer, pozlar, r)

    return when (format) {
        ExportFormat.JPG -> {
            val width = 1080
            val pozBoxH = 260
            val height = (140 + pozlar.size * (pozBoxH + 56) + lines.size * 32).coerceAtLeast(900)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            canvas.drawColor(android.graphics.Color.parseColor("#F8FAFC"))

            canvas.drawRect(0f, 0f, width.toFloat(), 96f, Paint().apply { color = android.graphics.Color.parseColor("#334155") })
            canvas.drawText("Aydeniz Metal — Poz Çizimi & Kesim Raporu", 36f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            })

            var y = 148f
            pozlar.forEach { poz ->
                val aspect = (poz.widthMm.toFloat() / poz.heightMm.toFloat()).coerceIn(0.6f, 2.4f)
                val drawW = (pozBoxH * aspect).coerceAtMost(width - 72f)
                drawPozDiagramOnCanvas(canvas, poz, RectF(36f, y, 36f + drawW, y + pozBoxH))
                y += pozBoxH + 56f
            }

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#0F172A")
                textSize = 24f
            }
            lines.forEach { line ->
                canvas.drawText(line.take(86), 36f, y, bodyPaint)
                y += 32f
            }

            FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            bmp.recycle()
            outFile
        }
        ExportFormat.PDF -> {
            val pdf = PdfDocument()
            val pageW = 595
            val pageH = 842
            val margin = 36f
            var pageIdx = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx).create())
            var canvas = page.canvas

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#334155")
                textSize = 17f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#0F172A")
                textSize = 10.5f
            }

            canvas.drawText("Aydeniz Metal — Poz Çizimi & Kesim Raporu", margin, 52f, titlePaint)
            var y = 92f
            pozlar.forEach { poz ->
                val boxH = 165f
                if (y + boxH > pageH - 40f) {
                    pdf.finishPage(page)
                    pageIdx += 1
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx).create())
                    canvas = page.canvas
                    y = 68f
                }
                val aspect = (poz.widthMm.toFloat() / poz.heightMm.toFloat()).coerceIn(0.6f, 2.5f)
                val drawW = (boxH * aspect).coerceAtMost(pageW - margin * 2f)
                drawPozDiagramOnCanvas(canvas, poz, RectF(margin, y, margin + drawW, y + boxH))
                y += boxH + 34f
            }

            for (line in lines) {
                if (y > pageH - 40f) {
                    pdf.finishPage(page)
                    pageIdx += 1
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx).create())
                    canvas = page.canvas
                    y = 54f
                }
                canvas.drawText(line.take(96), margin, y, bodyPaint)
                y += 18f
            }

            pdf.finishPage(page)
            FileOutputStream(outFile).use { pdf.writeTo(it) }
            pdf.close()
            outFile
        }
    }
}

private fun saveFileToDownloads(context: Context, sourceFile: File, mimeType: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AydenizMetal")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Downloads kaydı oluşturulamadı")
        resolver.openOutputStream(uri)?.use { out -> sourceFile.inputStream().use { it.copyTo(out) } }
            ?: throw IllegalStateException("Dosya yazılamadı")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AydenizMetal")
        dir.mkdirs()
        sourceFile.copyTo(File(dir, sourceFile.name), overwrite = true)
    }
}

private fun shareExportedFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Kesim Raporunu Gönder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun OuterFrame3D(
    profileColor: ProfileColor,
    gaps: List<ThresholdGap>,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameT = 10.dp.toPx()
            val frameBrush = profileColor.frameBrush()
            val edgeColor = profileColor.dark().copy(alpha = 0.7f)
            val isWood = profileColor == ProfileColor.GOLDEN_OAK

            drawRect(frameBrush, Offset.Zero, Size(size.width, frameT))
            drawRect(frameBrush, Offset.Zero, Size(frameT, size.height))
            drawRect(frameBrush, Offset(size.width - frameT, 0f), Size(frameT, size.height))

            val merged = mergeGaps(gaps)
            var cursor = 0f
            for (gap in merged) {
                val gStart = (gap.startRatio * size.width).coerceIn(0f, size.width)
                val gEnd = (gap.endRatio * size.width).coerceIn(gStart, size.width)
                if (gStart > cursor) {
                    drawRect(frameBrush, Offset(cursor, size.height - frameT), Size(gStart - cursor, frameT))
                }
                cursor = gEnd
            }
            if (cursor < size.width) {
                drawRect(frameBrush, Offset(cursor, size.height - frameT), Size(size.width - cursor, frameT))
            }

            // 45° gönye birleşim çizgileri ve ince conta hattı
            drawLine(edgeColor, Offset.Zero, Offset(frameT, frameT), strokeWidth = 1.4.dp.toPx())
            drawLine(edgeColor, Offset(size.width, 0f), Offset(size.width - frameT, frameT), strokeWidth = 1.4.dp.toPx())
            if (merged.none { it.startRatio <= 0.02f }) {
                drawLine(edgeColor, Offset(0f, size.height), Offset(frameT, size.height - frameT), strokeWidth = 1.4.dp.toPx())
            }
            if (merged.none { it.endRatio >= 0.98f }) {
                drawLine(edgeColor, Offset(size.width, size.height), Offset(size.width - frameT, size.height - frameT), strokeWidth = 1.4.dp.toPx())
            }
            drawRect(
                color = edgeColor,
                topLeft = Offset(frameT, frameT),
                size = Size((size.width - frameT * 2f).coerceAtLeast(0f), (size.height - frameT * 2f).coerceAtLeast(0f)),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Ahşap damarı (Altın Meşe)
            if (isWood) {
                var gx = 16.dp.toPx()
                while (gx < size.width - 16.dp.toPx()) {
                    drawLine(
                        color = profileColor.dark().copy(alpha = 0.25f),
                        start = Offset(gx, 1.dp.toPx()),
                        end = Offset(gx + 14.dp.toPx(), frameT - 1.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )
                    gx += 28.dp.toPx()
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize().padding(10.dp), content = content)
    }
}

private fun mergeGaps(gaps: List<ThresholdGap>): List<ThresholdGap> {
    if (gaps.isEmpty()) return emptyList()
    val sorted = gaps.sortedBy { it.startRatio }
    val out = mutableListOf(sorted.first())
    for (g in sorted.drop(1)) {
        val last = out.last()
        if (g.startRatio <= last.endRatio + 0.005f) {
            out[out.lastIndex] = ThresholdGap(last.startRatio, maxOf(last.endRatio, g.endRatio))
        } else {
            out += g
        }
    }
    return out
}

private fun collectBottomThresholdGaps(
    node: CellNode,
    x0: Float = 0f,
    x1: Float = 1f,
    isBottomEdge: Boolean = true
): List<ThresholdGap> {
    if (node.children.isEmpty()) {
        val c = node.content
        return if (isBottomEdge && c != null && c.type == CellContent.DOOR && !c.hasThreshold) listOf(ThresholdGap(x0, x1)) else emptyList()
    }
    val out = mutableListOf<ThresholdGap>()
    if (node.splitAxis == "H") {
        node.children.forEachIndexed { idx, ch ->
            if (isBottomEdge && idx == node.children.lastIndex) out += collectBottomThresholdGaps(ch, x0, x1, true)
        }
    } else {
        val totalW = node.children.sumOf { it.widthMm.coerceAtLeast(1) }.toFloat()
        var cursor = x0
        node.children.forEach { ch ->
            val span = (x1 - x0) * (ch.widthMm.coerceAtLeast(1) / totalW)
            out += collectBottomThresholdGaps(ch, cursor, cursor + span, isBottomEdge)
            cursor += span
        }
    }
    return out
}

private fun buildShareText(customer: String, pozlar: List<PozItem>, r: ProjectReport): String = buildString {
    appendLine("AYDENİZ METAL - KESİM LİSTESİ")
    appendLine("Müşteri: $customer | Poz Sayısı: ${pozlar.size}")
    pozlar.forEach { appendLine("• ${it.title}: ${it.widthMm}×${it.heightMm} mm (${it.profileSeries} • ${it.profileColor.label})") }
    appendLine("Kasa: ${"%.2f".format(r.kasaMeters)} m (${r.kasaBars.size} boy)")
    appendLine("Kayıt: ${"%.2f".format(r.kayitMeters)} m (${r.kayitBars.size} boy)")
    appendLine("Kapı/Kanat: ${"%.2f".format(r.kanatMeters)} m (${r.kanatBars.size} boy)")
    appendLine("Kasa İçi Bini: ${"%.2f".format(r.biniMeters)} m (${r.biniBars.size} boy)")
    appendLine("Cam Çıtası: ${"%.2f".format(r.citaMeters)} m (${r.citaBars.size} boy)")
    appendLine("Cam: ${"%.2f".format(r.camAreaM2)} m² | Düşülen Eşik: ${"%.2f".format(r.esikDusulenMeters)} m")
}

@Composable
private fun BarPlanCard(title: String, bars: List<StockBarPlan>) {
    Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp, color = Color.White) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$title • ${bars.size} Boy", fontWeight = FontWeight.Bold)
            if (bars.isEmpty()) Text("Kesim parçası yok.", fontSize = 12.sp, color = Color(0xFF64748B))
            bars.forEach { b ->
                Text("Boy ${b.barIndex}: ${b.pieces.joinToString(" + ") { "${it.label}(${it.lengthMm})" }} | Fire: ${b.wasteMm} mm", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DragChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onStart: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onEnd: () -> Unit
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var local by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .clickable(onClick = onTap)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .pointerInput(text) {
                detectDragGestures(
                    onDragStart = { local = it; onStart(origin + it) },
                    onDrag = { ch, d -> ch.consume(); local += d; onMove(origin + local) },
                    onDragEnd = onEnd,
                    onDragCancel = onEnd
                )
            },
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
}

@Composable
private fun ProfileTree3D(
    node: CellNode,
    profileColor: ProfileColor,
    isDoubleCita: Boolean,
    selectedId: String?,
    dropTargetId: String?,
    onSelect: (CellNode) -> Unit,
    onEdit: (CellNode) -> Unit
) {
    val isSel = node.id == selectedId
    val isDrop = node.id == dropTargetId && node.children.isEmpty()

    if (node.children.isNotEmpty()) {
        if (node.splitAxis == "H") {
            val totalH = node.children.sumOf { it.heightMm.coerceAtLeast(1) }.toFloat()
            Column(modifier = Modifier.fillMaxSize()) {
                node.children.forEachIndexed { idx, ch ->
                    Box(modifier = Modifier.weight((ch.heightMm.coerceAtLeast(1) / totalH).coerceAtLeast(0.05f)).fillMaxWidth()) {
                        ProfileTree3D(ch, profileColor, isDoubleCita, selectedId, dropTargetId, onSelect, onEdit)
                    }
                    if (idx < node.children.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .background(profileColor.brushH())
                                .border(0.6.dp, profileColor.dark().copy(alpha = 0.55f))
                        )
                    }
                }
            }
        } else {
            val totalW = node.children.sumOf { it.widthMm.coerceAtLeast(1) }.toFloat()
            Row(modifier = Modifier.fillMaxSize()) {
                node.children.forEachIndexed { idx, ch ->
                    Box(modifier = Modifier.weight((ch.widthMm.coerceAtLeast(1) / totalW).coerceAtLeast(0.05f)).fillMaxHeight()) {
                        ProfileTree3D(ch, profileColor, isDoubleCita, selectedId, dropTargetId, onSelect, onEdit)
                    }
                    if (idx < node.children.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(9.dp)
                                .fillMaxHeight()
                                .background(profileColor.brushV())
                                .border(0.6.dp, profileColor.dark().copy(alpha = 0.55f))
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
                    width = if (isDrop || isSel) 3.dp else 1.dp,
                    color = when {
                        isDrop -> Color(0xFFF59E0B)
                        isSel -> Color(0xFF38BDF8)
                        else -> Color(0xFF64748B)
                    }
                )
                .pointerInput(node.id) { detectTapGestures(onTap = { onSelect(node) }, onLongPress = { onEdit(node) }) }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawAluminumGlass(size, profileColor, isDoubleCita)
                node.content?.let { drawRealisticDoorOrSash(it, profileColor) }
            }
            Text(
                "${node.widthMm}×${node.heightMm}",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0F172A),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(4.dp))
                    .clickable { onEdit(node) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

private fun DrawScope.drawAluminumGlass(size: Size, profileColor: ProfileColor, isDoubleCita: Boolean) {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFCBD5E1), Color(0xFFE8F1F8), Color(0xFF94A3B8)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    val gl = Path().apply {
        moveTo(size.width * 0.08f, 0f)
        lineTo(size.width * 0.34f, 0f)
        lineTo(size.width * 0.14f, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(gl, color = Color.White.copy(alpha = 0.34f))

    // İç gölge ve fitil/çıta katmanı
    drawRect(
        color = Color.Black.copy(alpha = 0.14f),
        topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
        size = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), (size.height - 2.dp.toPx()).coerceAtLeast(0f)),
        style = Stroke(width = 3.dp.toPx())
    )
    val gasketColor = profileColor.dark().copy(alpha = 0.55f)
    drawRoundRect(
        color = gasketColor,
        topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
        size = Size((size.width - 6.dp.toPx()).coerceAtLeast(0f), (size.height - 6.dp.toPx()).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx())
    )
    if (isDoubleCita && size.width > 18.dp.toPx() && size.height > 18.dp.toPx()) {
        drawRoundRect(
            color = gasketColor,
            topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
            size = Size((size.width - 12.dp.toPx()).coerceAtLeast(0f), (size.height - 12.dp.toPx()).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

private fun DrawScope.drawRealisticDoorOrSash(content: SashOrDoor, profileColor: ProfileColor) {
    val pad = 7.dp.toPx()
    val w = size.width - pad * 2
    val h = size.height - pad * 2
    if (w <= 12f || h <= 12f) return

    val isDoor = content.type == CellContent.DOOR
    val outerColor = profileColor.dark()
    val innerColor = profileColor.mid()

    drawRect(outerColor, Offset(pad, pad), Size(w, h), style = Stroke(width = if (isDoor) 7.dp.toPx() else 5.dp.toPx()))
    drawRect(
        innerColor,
        Offset(pad + 3.dp.toPx(), pad + 3.dp.toPx()),
        Size((w - 6.dp.toPx()).coerceAtLeast(0f), (h - 6.dp.toPx()).coerceAtLeast(0f)),
        style = Stroke(width = 2.dp.toPx())
    )
    // Kanat köşelerinde 45° gönye çizgisi
    val miter = 6.dp.toPx()
    drawLine(outerColor, Offset(pad, pad), Offset(pad + miter, pad + miter), strokeWidth = 1.3.dp.toPx())
    drawLine(outerColor, Offset(pad + w, pad), Offset(pad + w - miter, pad + miter), strokeWidth = 1.3.dp.toPx())

    val opensRight = content.arrowDir == ArrowDir.LEFT
    val hingeEdgeX = if (opensRight) pad else pad + w
    val handleEdgeX = if (opensRight) pad + w - 13.dp.toPx() else pad + 13.dp.toPx()
    val midY = pad + h * 0.54f

    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
    val tri = Path().apply {
        moveTo(hingeEdgeX, pad)
        lineTo(if (opensRight) pad + w else pad, midY)
        lineTo(hingeEdgeX, pad + h)
    }
    drawPath(tri, color = outerColor.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), pathEffect = dash))

    val arrowLen = (w * 0.28f).coerceIn(14.dp.toPx(), 42.dp.toPx())
    val ax0 = if (opensRight) pad + w / 2f - arrowLen / 2f else pad + w / 2f + arrowLen / 2f
    val ax1 = if (opensRight) pad + w / 2f + arrowLen / 2f else pad + w / 2f - arrowLen / 2f
    val head = 7.dp.toPx()
    val headDir = if (opensRight) -1f else 1f
    drawLine(outerColor, Offset(ax0, midY), Offset(ax1, midY), strokeWidth = 2.6.dp.toPx())
    drawLine(outerColor, Offset(ax1, midY), Offset(ax1 + headDir * head, midY - head), strokeWidth = 2.6.dp.toPx())
    drawLine(outerColor, Offset(ax1, midY), Offset(ax1 + headDir * head, midY + head), strokeWidth = 2.6.dp.toPx())

    val hingeW = 5.5.dp.toPx()
    val hingeH = 18.dp.toPx().coerceAtMost(h * 0.14f)
    listOf(0.16f, 0.50f, 0.84f).forEach { r ->
        val cy = pad + h * r
        val hx = if (opensRight) hingeEdgeX - hingeW * 0.55f else hingeEdgeX - hingeW * 0.45f
        drawRoundRect(outerColor, Offset(hx, cy - hingeH / 2f), Size(hingeW, hingeH), CornerRadius(2.dp.toPx(), 2.dp.toPx()))
        drawLine(profileColor.light(), Offset(hx + hingeW * 0.5f, cy - hingeH / 2f + 2f), Offset(hx + hingeW * 0.5f, cy + hingeH / 2f - 2f), strokeWidth = 1.4.dp.toPx())
    }

    val plateW = 8.dp.toPx()
    val plateH = if (isDoor) 34.dp.toPx().coerceAtMost(h * 0.28f) else 22.dp.toPx().coerceAtMost(h * 0.2f)
    val plateTop = midY - plateH / 2f
    drawRoundRect(Color.Black.copy(alpha = 0.22f), Offset(handleEdgeX - plateW / 2f + 1.5f, plateTop + 1.5f), Size(plateW, plateH), CornerRadius(3.dp.toPx(), 3.dp.toPx()))
    drawRoundRect(outerColor, Offset(handleEdgeX - plateW / 2f, plateTop), Size(plateW, plateH), CornerRadius(3.dp.toPx(), 3.dp.toPx()))

    val leverDir = if (opensRight) -1f else 1f
    val leverLen = 16.dp.toPx().coerceAtMost(w * 0.22f)
    val leverY = if (isDoor) plateTop + plateH * 0.34f else midY
    drawLine(profileColor.light(), Offset(handleEdgeX, leverY), Offset(handleEdgeX + leverDir * leverLen, leverY), strokeWidth = 4.2.dp.toPx())
    drawCircle(outerColor, radius = 2.6.dp.toPx(), center = Offset(handleEdgeX, leverY))
    if (isDoor) {
        val lockY = plateTop + plateH * 0.76f
        drawCircle(innerColor, radius = 2.5.dp.toPx(), center = Offset(handleEdgeX, lockY))
        drawLine(outerColor, Offset(handleEdgeX, lockY - 1.5.dp.toPx()), Offset(handleEdgeX, lockY + 2.dp.toPx()), strokeWidth = 1.2.dp.toPx())
    }
}

private fun cloneTree(node: CellNode): CellNode = node.copy(
    content = node.content?.copy(),
    children = node.children.map { cloneTree(it) }
)

private fun addMullionInSelectedCell(node: CellNode, targetId: String, axis: String): CellNode {
    if (node.id == targetId && node.children.isEmpty()) {
        return splitCellEqually(node, axis, 2)
    }
    if (node.children.isEmpty()) return node
    return node.copy(children = node.children.map { addMullionInSelectedCell(it, targetId, axis) })
}

private fun splitCellEqually(parent: CellNode, axis: String, parts: Int): CellNode {
    val children = if (axis == "H") {
        val base = (parent.heightMm / parts).coerceAtLeast(120)
        val rem = parent.heightMm - base * (parts - 1)
        (0 until parts).map { i ->
            CellNode("${parent.id}_h${UUID.randomUUID().toString().take(6)}_$i", parent.widthMm, if (i == parts - 1) rem else base)
        }
    } else {
        val base = (parent.widthMm / parts).coerceAtLeast(120)
        val rem = parent.widthMm - base * (parts - 1)
        (0 until parts).map { i ->
            CellNode("${parent.id}_v${UUID.randomUUID().toString().take(6)}_$i", if (i == parts - 1) rem else base, parent.heightMm)
        }
    }
    return parent.copy(splitAxis = axis, children = children, content = null)
}

private fun setContentOnLeaf(node: CellNode, targetId: String, content: SashOrDoor): CellNode =
    if (node.id == targetId && node.children.isEmpty()) node.copy(content = content)
    else node.copy(children = node.children.map { setContentOnLeaf(it, targetId, content) })

private fun setThreshold(node: CellNode, targetId: String, hasThreshold: Boolean): CellNode =
    if (node.id == targetId && node.content != null) node.copy(content = node.content.copy(hasThreshold = hasThreshold))
    else node.copy(children = node.children.map { setThreshold(it, targetId, hasThreshold) })

private fun updateNodeSizeBalanced(node: CellNode, targetId: String, newW: Int, newH: Int): CellNode {
    if (node.id == targetId) return node.copy(widthMm = newW, heightMm = newH)
    if (node.children.isEmpty()) return node

    val idx = node.children.indexOfFirst { it.id == targetId }
    if (idx >= 0) {
        val list = node.children.toMutableList()
        val target = list[idx]
        if (node.splitAxis == "V" && list.size >= 2) {
            val deltaW = newW - target.widthMm
            val siblingIdx = if (idx < list.lastIndex) idx + 1 else idx - 1
            val sib = list[siblingIdx]
            val sibNewW = (sib.widthMm - deltaW).coerceAtLeast(150)
            val otherSum = node.children.sumOf { it.widthMm } - target.widthMm - sib.widthMm
            val actualTargetW = (node.widthMm - otherSum - sibNewW).coerceAtLeast(150)
            list[idx] = resizeTree(target, actualTargetW, newH)
            list[siblingIdx] = resizeTree(sib, sibNewW, sib.heightMm)
            return node.copy(children = list)
        } else if (node.splitAxis == "H" && list.size >= 2) {
            val deltaH = newH - target.heightMm
            val siblingIdx = if (idx < list.lastIndex) idx + 1 else idx - 1
            val sib = list[siblingIdx]
            val sibNewH = (sib.heightMm - deltaH).coerceAtLeast(150)
            val otherSum = node.children.sumOf { it.heightMm } - target.heightMm - sib.heightMm
            val actualTargetH = (node.heightMm - otherSum - sibNewH).coerceAtLeast(150)
            list[idx] = resizeTree(target, target.widthMm, actualTargetH)
            list[siblingIdx] = resizeTree(sib, sib.widthMm, sibNewH)
            return node.copy(children = list)
        }
        list[idx] = resizeTree(target, newW, newH)
        return node.copy(children = list)
    }

    return node.copy(children = node.children.map { updateNodeSizeBalanced(it, targetId, newW, newH) })
}

private fun resizeTree(node: CellNode, newW: Int, newH: Int): CellNode {
    if (node.children.isEmpty()) return node.copy(widthMm = newW, heightMm = newH)
    val scaled = if (node.splitAxis == "H") {
        val old = node.children.sumOf { it.heightMm }.coerceAtLeast(1)
        node.children.mapIndexed { i, ch ->
            val h = if (i == node.children.lastIndex) (newH - node.children.dropLast(1).sumOf { (it.heightMm * newH) / old }).coerceAtLeast(120)
            else ((ch.heightMm * newH) / old).coerceAtLeast(120)
            resizeTree(ch, newW, h)
        }
    } else {
        val old = node.children.sumOf { it.widthMm }.coerceAtLeast(1)
        node.children.mapIndexed { i, ch ->
            val w = if (i == node.children.lastIndex) (newW - node.children.dropLast(1).sumOf { (it.widthMm * newW) / old }).coerceAtLeast(120)
            else ((ch.widthMm * newW) / old).coerceAtLeast(120)
            resizeTree(ch, w, newH)
        }
    }
    return node.copy(widthMm = newW, heightMm = newH, children = scaled)
}

private fun mergeParentSplit(node: CellNode, targetId: String): CellNode {
    if (node.children.isEmpty()) return node
    if (node.children.any { it.id == targetId }) return CellNode(id = node.id, widthMm = node.widthMm, heightMm = node.heightMm)
    return node.copy(children = node.children.map { mergeParentSplit(it, targetId) })
}

private fun findNode(node: CellNode, id: String): CellNode? {
    if (node.id == id) return node
    for (c in node.children) findNode(c, id)?.let { return it }
    return null
}

private fun findFirstLeafId(node: CellNode): String? =
    if (node.children.isEmpty()) node.id else node.children.firstNotNullOfOrNull { findFirstLeafId(it) }

private fun findLeafAtPoint(node: CellNode, bounds: Rect, point: Offset): String? {
    if (bounds.isEmpty || !bounds.contains(point)) return null
    val rx = ((point.x - bounds.left) / bounds.width.coerceAtLeast(1f)).coerceIn(0f, 0.9999f)
    val ry = ((point.y - bounds.top) / bounds.height.coerceAtLeast(1f)).coerceIn(0f, 0.9999f)
    fun walk(cur: CellNode, x0: Float, x1: Float, y0: Float, y1: Float): String? {
        if (cur.children.isEmpty()) return cur.id
        return if (cur.splitAxis == "H") {
            val total = cur.children.sumOf { it.heightMm }.toFloat().coerceAtLeast(1f)
            var y = y0
            for (ch in cur.children) {
                val next = y + (y1 - y0) * (ch.heightMm / total)
                if (ry in y..next) return walk(ch, x0, x1, y, next)
                y = next
            }
            findFirstLeafId(cur.children.last())
        } else {
            val total = cur.children.sumOf { it.widthMm }.toFloat().coerceAtLeast(1f)
            var x = x0
            for (ch in cur.children) {
                val next = x + (x1 - x0) * (ch.widthMm / total)
                if (rx in x..next) return walk(ch, x, next, y0, y1)
                x = next
            }
            findFirstLeafId(cur.children.last())
        }
    }
    return walk(node, 0f, 1f, 0f, 1f)
}

private fun computeReport(pozlar: List<PozItem>, stockMm: Int): ProjectReport {
    val kasa = mutableListOf<CutPiece>()
    val kayit = mutableListOf<CutPiece>()
    val kanat = mutableListOf<CutPiece>()
    val bini = mutableListOf<CutPiece>()
    val cita = mutableListOf<CutPiece>()
    var esikDusulenMm = 0
    var esikSilinenAdet = 0
    var camAreaMm2 = 0.0

    pozlar.forEach { poz ->
        val spec = getSeriesSpec(poz.profileSeries)
        val citaRows = if (spec.doubleRowCita) 2 else 1
        val verticalCitaDeduct = if (spec.doubleRowCita) (spec.citaThicknessMm * 2.0) else 0.0
        val doorBrushInt = spec.doorBottomBrushMm.roundToInt()
        var pozEsikMm = 0

        fun addCitaForRect(labelPrefix: String, wMm: Int, hMm: Int) {
            val vertLen = (hMm - verticalCitaDeduct).roundToInt().coerceAtLeast(0)
            repeat(citaRows) {
                cita += CutPiece("$labelPrefix-ÇıtaG", wMm)
                cita += CutPiece("$labelPrefix-ÇıtaG", wMm)
                cita += CutPiece("$labelPrefix-ÇıtaY", vertLen)
                cita += CutPiece("$labelPrefix-ÇıtaY", vertLen)
            }
        }

        fun walk(n: CellNode) {
            if (n.children.isNotEmpty()) {
                repeat(n.children.size - 1) {
                    val rawLen = if (n.splitAxis == "H") n.widthMm else n.heightMm
                    val netLen = (rawLen - spec.kayitDeductionMm).coerceAtLeast(0)
                    kayit += CutPiece("${poz.title}-Kayıt", netLen)
                }
                n.children.forEach { walk(it) }
            } else {
                camAreaMm2 += n.widthMm.toDouble() * n.heightMm.toDouble()
                val c = n.content
                if (c != null) {
                    val isDoor = c.type == CellContent.DOOR
                    val leafW = (n.widthMm - spec.edgeDeductionMm * 2).coerceAtLeast(0)
                    val leafH = (n.heightMm - spec.edgeDeductionMm - if (isDoor) doorBrushInt else spec.edgeDeductionMm).coerceAtLeast(0)

                    kanat += CutPiece("${poz.title}-KanatY", leafH)
                    kanat += CutPiece("${poz.title}-KanatY", leafH)
                    kanat += CutPiece("${poz.title}-KanatG", leafW)
                    kanat += CutPiece("${poz.title}-KanatG", leafW)

                    bini += CutPiece("${poz.title}-BiniY", n.heightMm)
                    bini += CutPiece("${poz.title}-BiniY", n.heightMm)
                    bini += CutPiece("${poz.title}-BiniÜ", n.widthMm)
                    if (!isDoor || c.hasThreshold) {
                        bini += CutPiece("${poz.title}-BiniA", n.widthMm)
                    }

                    addCitaForRect("${poz.title}-Kanat", leafW, leafH)

                    if (isDoor && !c.hasThreshold) {
                        pozEsikMm += n.widthMm
                        esikSilinenAdet += 1
                    }
                } else {
                    addCitaForRect("${poz.title}-Kasa", n.widthMm, n.heightMm)
                }
            }
        }
        walk(poz.root)
        esikDusulenMm += pozEsikMm
        kasa += CutPiece("${poz.title}-KasaY", poz.heightMm)
        kasa += CutPiece("${poz.title}-KasaY", poz.heightMm)
        kasa += CutPiece("${poz.title}-KasaG", poz.widthMm)
        val altEshik = (poz.widthMm - pozEsikMm).coerceAtLeast(0)
        if (altEshik > 0) kasa += CutPiece("${poz.title}-Eşik", altEshik)
    }

    return ProjectReport(
        kasaMeters = kasa.sumOf { it.lengthMm } / 1000.0,
        kayitMeters = kayit.sumOf { it.lengthMm } / 1000.0,
        kanatMeters = kanat.sumOf { it.lengthMm } / 1000.0,
        biniMeters = bini.sumOf { it.lengthMm } / 1000.0,
        citaMeters = cita.sumOf { it.lengthMm } / 1000.0,
        camAreaM2 = camAreaMm2 / 1_000_000.0,
        esikDusulenMeters = esikDusulenMm / 1000.0,
        esikSilinenAdet = esikSilinenAdet,
        kasaBars = packBars(kasa, stockMm),
        kayitBars = packBars(kayit, stockMm),
        kanatBars = packBars(kanat, stockMm),
        biniBars = packBars(bini, stockMm),
        citaBars = packBars(cita, stockMm)
    )
}

private fun packBars(pieces: List<CutPiece>, stockMm: Int): List<StockBarPlan> {
    val sorted = pieces.filter { it.lengthMm > 0 }.sortedByDescending { it.lengthMm }
    val bins = mutableListOf<MutableList<CutPiece>>()
    val loads = mutableListOf<Int>()
    for (p in sorted) {
        val len = p.lengthMm.coerceAtMost(stockMm)
        var placed = false
        for (i in bins.indices) {
            if (loads[i] + len <= stockMm) {
                bins[i].add(p); loads[i] += len; placed = true; break
            }
        }
        if (!placed) { bins.add(mutableListOf(p)); loads.add(len) }
    }
    return bins.mapIndexed { i, l -> StockBarPlan(i + 1, stockMm, l, (stockMm - loads[i]).coerceAtLeast(0)) }
}

private const val PREFS = "aydeniz_projects_prefs"
private const val KEY_JSON = "projects_json"

private fun saveProjects(context: Context, projects: List<SavedProject>) {
    val arr = JSONArray()
    projects.forEach { proj ->
        val o = JSONObject().apply {
            put("id", proj.id); put("customerName", proj.customerName); put("updatedAt", proj.updatedAt)
            put("pozlar", JSONArray().apply {
                proj.pozlar.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id); put("title", p.title); put("widthMm", p.widthMm)
                        put("heightMm", p.heightMm); put("profileSeries", p.profileSeries)
                        put("profileColor", p.profileColor.name); put("root", nodeToJson(p.root))
                    })
                }
            })
        }
        arr.put(o)
    }
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_JSON, arr.toString()).apply()
}

private fun loadProjects(context: Context): List<SavedProject> {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_JSON, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val pArr = o.getJSONArray("pozlar")
            SavedProject(
                id = o.getString("id"),
                customerName = o.getString("customerName"),
                updatedAt = o.optLong("updatedAt", 0L),
                pozlar = (0 until pArr.length()).map { j ->
                    val p = pArr.getJSONObject(j)
                    PozItem(
                        p.getString("id"),
                        p.getString("title"),
                        p.getInt("widthMm"),
                        p.getInt("heightMm"),
                        p.optString("profileSeries", "C60"),
                        ProfileColor.fromName(p.optString("profileColor", ProfileColor.METALLIC_GRAY.name)),
                        jsonToNode(p.getJSONObject("root"))
                    )
                }
            )
        }
    } catch (_: Exception) { emptyList() }
}

private fun nodeToJson(node: CellNode): JSONObject = JSONObject().apply {
    put("id", node.id); put("widthMm", node.widthMm); put("heightMm", node.heightMm); put("splitAxis", node.splitAxis)
    node.content?.let { c -> put("content", JSONObject().apply { put("type", c.type.name); put("arrowDir", c.arrowDir.name); put("hasThreshold", c.hasThreshold) }) }
    put("children", JSONArray().apply { node.children.forEach { put(nodeToJson(it)) } })
}

private fun jsonToNode(obj: JSONObject): CellNode {
    val c = obj.optJSONObject("content")?.let { SashOrDoor(CellContent.valueOf(it.optString("type", "DOOR")), ArrowDir.valueOf(it.optString("arrowDir", "LEFT")), it.optBoolean("hasThreshold", true)) }
    val ch = obj.optJSONArray("children") ?: JSONArray()
    return CellNode(obj.getString("id"), obj.getInt("widthMm"), obj.getInt("heightMm"), obj.optString("splitAxis", "NONE"), (0 until ch.length()).map { jsonToNode(ch.getJSONObject(it)) }, c)
}
