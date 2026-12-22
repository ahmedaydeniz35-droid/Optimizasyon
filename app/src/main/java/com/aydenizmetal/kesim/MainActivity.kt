package com.aydenizmetal.kesim

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

// -------------------- MODEL & SERİ PARAMETRELERİ --------------------

enum class SeriesId(val label: String) {
    ALDOKS("Aldoks"),
    C60("C60")
}

data class ProfileSeriesConfig(
    val id: SeriesId,
    val barLengthMm: Int,
    val kerfMm: Int,
    val frameWidthMm: Int,
    val sashWidthMm: Int,
    val mullionWidthMm: Int,
    val sashOverlapMm: Int,
    val mullionOverlapMm: Int,
    val glazingDeductionMm: Int
)

fun defaultSeriesConfig(id: SeriesId): ProfileSeriesConfig = when (id) {
    SeriesId.ALDOKS -> ProfileSeriesConfig(
        id = SeriesId.ALDOKS,
        barLengthMm = 6000,
        kerfMm = 4,
        frameWidthMm = 50,
        sashWidthMm = 56,
        mullionWidthMm = 50,
        sashOverlapMm = 8,
        mullionOverlapMm = 4,
        glazingDeductionMm = 18
    )
    SeriesId.C60 -> ProfileSeriesConfig(
        id = SeriesId.C60,
        barLengthMm = 6000,
        kerfMm = 4,
        frameWidthMm = 60,
        sashWidthMm = 68,
        mullionWidthMm = 60,
        sashOverlapMm = 8,
        mullionOverlapMm = 4,
        glazingDeductionMm = 20
    )
}

enum class CellType(val label: String) {
    FIXED("Sabit Cam"),
    TILT_TURN_LEFT("Tek Açılım (Sol)"),
    TILT_TURN_RIGHT("Tek Açılım (Sağ)"),
    DOUBLE_SASH("Çift Kanat"),
    TRANSOM("Vasistas")
}

enum class SplitAxis { VERTICAL, HORIZONTAL }

sealed class CellNode {
    data class Leaf(val type: CellType) : CellNode()
    data class Split(
        val axis: SplitAxis,
        val ratio: Float, // 0.15f..0.85f
        val first: CellNode,
        val second: CellNode
    ) : CellNode()
}

data class PozItem(
    val id: Int,
    val name: String,
    val quantity: Int,
    val widthMm: Int,
    val heightMm: Int,
    val root: CellNode
)

data class CutPiece(
    val profileType: String, // Kasa, Kayıt, Kanat, Çıta
    val lengthMm: Int,
    val pozRef: String
)

data class CutBar(
    val barIndex: Int,
    val profileType: String,
    val barLengthMm: Int,
    val pieces: List<CutPiece>
) {
    val usedMm: Int get() = pieces.sumOf { it.lengthMm }
    val wasteMm: Int get() = max(0, barLengthMm - usedMm)
}

data class GlazingRow(
    val pozRef: String,
    val widthMm: Int,
    val heightMm: Int,
    val qty: Int
) {
    val areaM2: Double get() = (widthMm / 1000.0) * (heightMm / 1000.0) * qty
}

data class ProjectSummary(
    val barsByProfile: Map<String, List<CutBar>>,
    val glazingRows: List<GlazingRow>,
    val totalAreaM2: Double
)

// -------------------- HESAPLAMA & 1D OPTİMİZASYON --------------------

private fun collectLeafRects(
    node: CellNode,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    mullionW: Float,
    out: MutableList<Triple<CellType, RectFSimple, String>> ,
    path: String
) {
    when (node) {
        is CellNode.Leaf -> {
            out.add(Triple(node.type, RectFSimple(x, y, w, h), path))
        }
        is CellNode.Split -> {
            val r = node.ratio.coerceIn(0.15f, 0.85f)
            if (node.axis == SplitAxis.VERTICAL) {
                val halfGap = mullionW / 2f
                val w1 = max(10f, w * r - halfGap)
                val w2 = max(10f, w - w1 - mullionW)
                collectLeafRects(node.first, x, y, w1, h, mullionW, out, "${path}L")
                collectLeafRects(node.second, x + w1 + mullionW, y, w2, h, mullionW, out, "${path}R")
            } else {
                val halfGap = mullionW / 2f
                val h1 = max(10f, h * r - halfGap)
                val h2 = max(10f, h - h1 - mullionW)
                collectLeafRects(node.first, x, y, w, h1, mullionW, out, "${path}U")
                collectLeafRects(node.second, x, y + h1 + mullionW, w, h2, mullionW, out, "${path}D")
            }
        }
    }
}

private data class RectFSimple(val x: Float, val y: Float, val w: Float, val h: Float)

private fun countSplits(node: CellNode, axis: SplitAxis): Int = when (node) {
    is CellNode.Leaf -> 0
    is CellNode.Split -> (if (node.axis == axis) 1 else 0) +
        countSplits(node.first, axis) + countSplits(node.second, axis)
}

fun calculateProjectSummary(
    pozes: List<PozItem>,
    config: ProfileSeriesConfig
): ProjectSummary {
    val allPieces = mutableListOf<CutPiece>()
    val glazingList = mutableListOf<GlazingRow>()

    pozes.forEach { poz ->
        val ref = "P${poz.id}"
        val innerW = max(100, poz.widthMm - 2 * config.frameWidthMm)
        val innerH = max(100, poz.heightMm - 2 * config.frameWidthMm)

        repeat(poz.quantity.coerceAtLeast(1)) {
            // Kasa (45° dıştan dışa yaklaşımı)
            allPieces.add(CutPiece("Kasa", poz.widthMm, ref))
            allPieces.add(CutPiece("Kasa", poz.widthMm, ref))
            allPieces.add(CutPiece("Kasa", poz.heightMm, ref))
            allPieces.add(CutPiece("Kasa", poz.heightMm, ref))

            // Kayıtlar
            val vSplits = countSplits(poz.root, SplitAxis.VERTICAL)
            val hSplits = countSplits(poz.root, SplitAxis.HORIZONTAL)
            repeat(vSplits) {
                allPieces.add(CutPiece("Kayıt", innerH + config.mullionOverlapMm, ref))
            }
            repeat(hSplits) {
                allPieces.add(CutPiece("Kayıt", innerW + config.mullionOverlapMm, ref))
            }

            // Gözler (Kanat + Çıta + Cam)
            val leaves = mutableListOf<Triple<CellType, RectFSimple, String>>()
            collectLeafRects(
                node = poz.root,
                x = 0f,
                y = 0f,
                w = innerW.toFloat(),
                h = innerH.toFloat(),
                mullionW = config.mullionWidthMm.toFloat(),
                out = leaves,
                path = ""
            )

            leaves.forEach { (type, rect, _) ->
                val lw = rect.w.toInt().coerceAtLeast(80)
                val lh = rect.h.toInt().coerceAtLeast(80)
                val isOpenable = type != CellType.FIXED

                if (isOpenable) {
                    val sashW = lw + config.sashOverlapMm
                    val sashH = lh + config.sashOverlapMm
                    allPieces.add(CutPiece("Kanat", sashW, ref))
                    allPieces.add(CutPiece("Kanat", sashW, ref))
                    allPieces.add(CutPiece("Kanat", sashH, ref))
                    allPieces.add(CutPiece("Kanat", sashH, ref))

                    val beadW = max(50, sashW - 2 * config.sashWidthMm)
                    val beadH = max(50, sashH - 2 * config.sashWidthMm)
                    allPieces.add(CutPiece("Çıta", beadW, ref))
                    allPieces.add(CutPiece("Çıta", beadW, ref))
                    allPieces.add(CutPiece("Çıta", beadH, ref))
                    allPieces.add(CutPiece("Çıta", beadH, ref))

                    val glassW = max(50, beadW - config.glazingDeductionMm)
                    val glassH = max(50, beadH - config.glazingDeductionMm)
                    glazingList.add(GlazingRow(ref, glassW, glassH, 1))
                } else {
                    val beadW = max(50, lw - config.glazingDeductionMm)
                    val beadH = max(50, lh - config.glazingDeductionMm)
                    allPieces.add(CutPiece("Çıta", beadW, ref))
                    allPieces.add(CutPiece("Çıta", beadW, ref))
                    allPieces.add(CutPiece("Çıta", beadH, ref))
                    allPieces.add(CutPiece("Çıta", beadH, ref))

                    glazingList.add(GlazingRow(ref, beadW, beadH, 1))
                }
            }
        }
    }

    val profileOrder = listOf("Kasa", "Kayıt", "Kanat", "Çıta")
    val barsByProfile = linkedMapOf<String, List<CutBar>>()

    profileOrder.forEach { profileType ->
        val pieces = allPieces.filter { it.profileType == profileType }
        if (pieces.isNotEmpty()) {
            barsByProfile[profileType] = packFirstFitDecreasing(
                profileType = profileType,
                pieces = pieces,
                barLengthMm = config.barLengthMm,
                kerfMm = config.kerfMm
            )
        }
    }

    val mergedGlazing = glazingList
        .groupBy { Triple(it.pozRef, it.widthMm, it.heightMm) }
        .map { (key, rows) -> GlazingRow(key.first, key.second, key.third, rows.sumOf { it.qty }) }

    val totalArea = mergedGlazing.sumOf { it.areaM2 }
    return ProjectSummary(barsByProfile, mergedGlazing, totalArea)
}

private fun packFirstFitDecreasing(
    profileType: String,
    pieces: List<CutPiece>,
    barLengthMm: Int,
    kerfMm: Int
): List<CutBar> {
    val sorted = pieces.sortedByDescending { it.lengthMm }
    val bins = mutableListOf<MutableList<CutPiece>>()
    val binUsedWithKerf = mutableListOf<Int>()

    for (piece in sorted) {
        val needed = piece.lengthMm + kerfMm
        var placedIndex = -1
        for (i in bins.indices) {
            val current = binUsedWithKerf[i]
            val candidate = if (bins[i].isEmpty()) piece.lengthMm else current + needed
            if (candidate <= barLengthMm) {
                placedIndex = i
                break
            }
        }
        if (placedIndex >= 0) {
            bins[placedIndex].add(piece)
            binUsedWithKerf[placedIndex] = if (bins[placedIndex].size == 1) {
                piece.lengthMm
            } else {
                binUsedWithKerf[placedIndex] + needed
            }
        } else {
            bins.add(mutableListOf(piece))
            binUsedWithKerf.add(piece.lengthMm)
        }
    }

    return bins.mapIndexed { idx, list ->
        CutBar(
            barIndex = idx + 1,
            profileType = profileType,
            barLengthMm = barLengthMm,
            pieces = list
        )
    }
}

private fun buildShareText(
    projectName: String,
    config: ProfileSeriesConfig,
    pozes: List<PozItem>,
    summary: ProjectSummary
): String = buildString {
    appendLine("AYDENİZ METAL - KESİM & PROJE ÖZETİ")
    appendLine("Proje: $projectName | Seri: ${config.id.label} | Boy: ${config.barLengthMm} mm | Testere: ${config.kerfMm} mm")
    appendLine("Poz Sayısı: ${pozes.size} | Toplam Cam: ${"%.2f".format(summary.totalAreaM2)} m²")
    appendLine("----------------------------------------")
    summary.barsByProfile.forEach { (type, bars) ->
        val totalWaste = bars.sumOf { it.wasteMm }
        val totalLen = bars.size * config.barLengthMm
        val wastePct = if (totalLen > 0) (totalWaste * 100.0 / totalLen) else 0.0
        appendLine("$type: ${bars.size} boy (Fire: ${"%.1f".format(wastePct)}%)")
        bars.forEach { bar ->
            val cuts = bar.pieces.joinToString(" + ") { "${it.pozRef}:${it.lengthMm}" }
            appendLine("  B${bar.barIndex}: [$cuts] | Artık: ${bar.wasteMm} mm")
        }
    }
    if (summary.glazingRows.isNotEmpty()) {
        appendLine("----------------------------------------")
        appendLine("CAM LİSTESİ:")
        summary.glazingRows.forEach { g ->
            appendLine("  ${g.pozRef}: ${g.qty} adet - ${g.widthMm} x ${g.heightMm} mm")
        }
    }
}

// -------------------- UI --------------------

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1565C0),
                    secondary = Color(0xFF00838F)
                )
            ) {
                AldoksC60App()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AldoksC60App() {
    val context = LocalContext.current
    var projectName by remember { mutableStateOf("Yeni Proje") }
    var activeSeries by remember { mutableStateOf(SeriesId.ALDOKS) }
    var configs by remember {
        mutableStateOf(
            mapOf(
                SeriesId.ALDOKS to defaultSeriesConfig(SeriesId.ALDOKS),
                SeriesId.C60 to defaultSeriesConfig(SeriesId.C60)
            )
        )
    }
    val currentConfig = configs[activeSeries] ?: defaultSeriesConfig(activeSeries)

    var pozes by remember {
        mutableStateOf(
            listOf(
                PozItem(
                    id = 1,
                    name = "Poz 1 - Pencere",
                    quantity = 2,
                    widthMm = 1600,
                    heightMm = 1300,
                    root = CellNode.Split(
                        axis = SplitAxis.VERTICAL,
                        ratio = 0.55f,
                        first = CellNode.Leaf(CellType.FIXED),
                        second = CellNode.Leaf(CellType.TILT_TURN_RIGHT)
                    )
                )
            )
        )
    }
    var selectedPozId by remember { mutableStateOf(1) }
    var tabIndex by remember { mutableStateOf(0) } // 0: Çizim, 1: Pozlar, 2: Proje Özeti, 3: Seri Ayar

    val selectedPoz = pozes.find { it.id == selectedPozId } ?: pozes.first()
    val summary = remember(pozes, currentConfig) { calculateProjectSummary(pozes, currentConfig) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(projectName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Seri: ${currentConfig.id.label} • ${currentConfig.barLengthMm} mm",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val nextId = (pozes.maxOfOrNull { it.id } ?: 0) + 1
                        val newPoz = PozItem(
                            id = nextId,
                            name = "Poz $nextId",
                            quantity = 1,
                            widthMm = 1200,
                            heightMm = 1200,
                            root = CellNode.Leaf(CellType.FIXED)
                        )
                        pozes = pozes + newPoz
                        selectedPozId = nextId
                        tabIndex = 0
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Yeni Poz")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    icon = { Icon(Icons.Default.Edit, null) },
                    label = { Text("Çizim") }
                )
                NavigationBarItem(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    icon = { Icon(Icons.Default.List, null) },
                    label = { Text("Pozlar") }
                )
                NavigationBarItem(
                    selected = tabIndex == 2,
                    onClick = { tabIndex = 2 },
                    icon = { Icon(Icons.Default.Assessment, null) },
                    label = { Text("Özet") }
                )
                NavigationBarItem(
                    selected = tabIndex == 3,
                    onClick = { tabIndex = 3 },
                    icon = { Icon(Icons.Default.Settings, null) },
                    label = { Text("Seri") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tabIndex) {
                0 -> DrawingTab(
                    poz = selectedPoz,
                    config = currentConfig,
                    onUpdatePoz = { updated ->
                        pozes = pozes.map { if (it.id == updated.id) updated else it }
                    }
                )
                1 -> PozListTab(
                    projectName = projectName,
                    onProjectNameChange = { projectName = it },
                    pozes = pozes,
                    selectedId = selectedPoz.id,
                    onSelect = {
                        selectedPozId = it
                        tabIndex = 0
                    },
                    onDelete = { id ->
                        if (pozes.size > 1) {
                            pozes = pozes.filterNot { it.id == id }
                            if (selectedPozId == id) selectedPozId = pozes.first().id
                        }
                    }
                )
                2 -> SummaryTab(
                    projectName = projectName,
                    config = currentConfig,
                    pozes = pozes,
                    summary = summary,
                    onShare = { text ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(intent, "Kesim Özeti Paylaş"))
                    },
                    onCopy = { text ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Kesim Özeti", text))
                        Toast.makeText(context, "Kopyalandı", Toast.LENGTH_SHORT).show()
                    }
                )
                3 -> SeriesSettingsTab(
                    activeSeries = activeSeries,
                    config = currentConfig,
                    onSelectSeries = { activeSeries = it },
                    onUpdateConfig = { updated ->
                        configs = configs + (updated.id to updated)
                    }
                )
            }
        }
    }
}

@Composable
private fun DrawingTab(
    poz: PozItem,
    config: ProfileSeriesConfig,
    onUpdatePoz: (PozItem) -> Unit
) {
    var widthText by remember(poz.id) { mutableStateOf(poz.widthMm.toString()) }
    var heightText by remember(poz.id) { mutableStateOf(poz.heightMm.toString()) }
    var qtyText by remember(poz.id) { mutableStateOf(poz.quantity.toString()) }
    var nameText by remember(poz.id) { mutableStateOf(poz.name) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = nameText,
            onValueChange = {
                nameText = it
                onUpdatePoz(poz.copy(name = it))
            },
            label = { Text("Poz Adı") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = widthText,
                onValueChange = { v ->
                    widthText = v
                    v.toIntOrNull()?.let { if (it in 200..6000) onUpdatePoz(poz.copy(widthMm = it)) }
                },
                label = { Text("En (mm)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = heightText,
                onValueChange = { v ->
                    heightText = v
                    v.toIntOrNull()?.let { if (it in 200..6000) onUpdatePoz(poz.copy(heightMm = it)) }
                },
                label = { Text("Boy (mm)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = qtyText,
                onValueChange = { v ->
                    qtyText = v
                    v.toIntOrNull()?.let { if (it in 1..200) onUpdatePoz(poz.copy(quantity = it)) }
                },
                label = { Text("Adet") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.width(84.dp)
            )
        }

        // Görsel Doğrama Çizimi
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(12.dp)
        ) {
            Box(Modifier.fillMaxSize().padding(12.dp)) {
                PozCanvas(
                    poz = poz,
                    config = config,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Hızlı Kayıt & Tip Kontrolleri
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = {
                    val splitRoot = CellNode.Split(
                        axis = SplitAxis.VERTICAL,
                        ratio = 0.5f,
                        first = poz.root,
                        second = CellNode.Leaf(CellType.FIXED)
                    )
                    onUpdatePoz(poz.copy(root = splitRoot))
                },
                modifier = Modifier.weight(1f)
            ) { Text("+ Dikey Kayıt") }

            Button(
                onClick = {
                    val splitRoot = CellNode.Split(
                        axis = SplitAxis.HORIZONTAL,
                        ratio = 0.5f,
                        first = poz.root,
                        second = CellNode.Leaf(CellType.FIXED)
                    )
                    onUpdatePoz(poz.copy(root = splitRoot))
                },
                modifier = Modifier.weight(1f)
            ) { Text("+ Yatay Kayıt") }

            OutlinedButton(
                onClick = { onUpdatePoz(poz.copy(root = CellNode.Leaf(CellType.FIXED))) }
            ) { Text("Sıfırla") }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            CellType.entries.forEach { type ->
                FilterChip(
                    selected = false,
                    onClick = {
                        onUpdatePoz(poz.copy(root = replaceFirstLeaf(poz.root, type)))
                    },
                    label = { Text(type.label, fontSize = 12.sp) }
                )
            }
        }
    }
}

private fun replaceFirstLeaf(node: CellNode, type: CellType): CellNode = when (node) {
    is CellNode.Leaf -> CellNode.Leaf(type)
    is CellNode.Split -> CellNode.Split(
        axis = node.axis,
        ratio = node.ratio,
        first = replaceFirstLeaf(node.first, type),
        second = node.second
    )
}

@Composable
private fun PozCanvas(
    poz: PozItem,
    config: ProfileSeriesConfig,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val pad = 28f
        val availW = max(1f, size.width - pad * 2)
        val availH = max(1f, size.height - pad * 2)
        val scale = min(availW / poz.widthMm.toFloat(), availH / poz.heightMm.toFloat())
        val drawW = poz.widthMm * scale
        val drawH = poz.heightMm * scale
        val left = (size.width - drawW) / 2f
        val top = (size.height - drawH) / 2f

        // Dış kasa
        drawRect(
            color = Color(0xFF90A4AE),
            topLeft = Offset(left, top),
            size = Size(drawW, drawH)
        )
        val framePx = config.frameWidthMm * scale
        val innerLeft = left + framePx
        val innerTop = top + framePx
        val innerW = max(10f, drawW - framePx * 2)
        val innerH = max(10f, drawH - framePx * 2)

        drawRect(
            color = Color(0xFFE3F2FD),
            topLeft = Offset(innerLeft, innerTop),
            size = Size(innerW, innerH)
        )

        fun drawNode(node: CellNode, x: Float, y: Float, w: Float, h: Float) {
            when (node) {
                is CellNode.Leaf -> {
                    val padInner = min(w, h) * 0.08f
                    if (node.type != CellType.FIXED) {
                        drawRect(
                            color = Color(0xFF1565C0),
                            topLeft = Offset(x + padInner, y + padInner),
                            size = Size(max(1f, w - padInner * 2), max(1f, h - padInner * 2)),
                            style = Stroke(width = 4f)
                        )
                        val path = Path()
                        when (node.type) {
                            CellType.TILT_TURN_RIGHT -> {
                                path.moveTo(x + padInner, y + padInner)
                                path.lineTo(x + w - padInner, y + h / 2f)
                                path.lineTo(x + padInner, y + h - padInner)
                            }
                            CellType.TILT_TURN_LEFT -> {
                                path.moveTo(x + w - padInner, y + padInner)
                                path.lineTo(x + padInner, y + h / 2f)
                                path.lineTo(x + w - padInner, y + h - padInner)
                            }
                            CellType.TRANSOM -> {
                                path.moveTo(x + padInner, y + h - padInner)
                                path.lineTo(x + w / 2f, y + padInner)
                                path.lineTo(x + w - padInner, y + h - padInner)
                            }
                            else -> {}
                        }
                        drawPath(path, color = Color(0xFF1565C0), style = Stroke(width = 2.5f))
                    }
                }
                is CellNode.Split -> {
                    val mPx = max(6f, config.mullionWidthMm * scale)
                    if (node.axis == SplitAxis.VERTICAL) {
                        val w1 = max(10f, w * node.ratio - mPx / 2f)
                        val w2 = max(10f, w - w1 - mPx)
                        drawRect(Color(0xFF607D8B), Offset(x + w1, y), Size(mPx, h))
                        drawNode(node.first, x, y, w1, h)
                        drawNode(node.second, x + w1 + mPx, y, w2, h)
                    } else {
                        val h1 = max(10f, h * node.ratio - mPx / 2f)
                        val h2 = max(10f, h - h1 - mPx)
                        drawRect(Color(0xFF607D8B), Offset(x, y + h1), Size(w, mPx))
                        drawNode(node.first, x, y, w, h1)
                        drawNode(node.second, x, y + h1 + mPx, w, h2)
                    }
                }
            }
        }

        drawNode(poz.root, innerLeft, innerTop, innerW, innerH)
        drawRect(Color(0xFF263238), Offset(left, top), Size(drawW, drawH), style = Stroke(width = 4f))
    }
}

@Composable
private fun PozListTab(
    projectName: String,
    onProjectNameChange: (String) -> Unit,
    pozes: List<PozItem>,
    selectedId: Int,
    onSelect: (Int) -> Unit,
    onDelete: (Int) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = projectName,
            onValueChange = onProjectNameChange,
            label = { Text("Proje / Müşteri Adı") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pozes, key = { it.id }) { poz ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(poz.id) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (poz.id == selectedId) Color(0xFFE3F2FD) else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(poz.name, fontWeight = FontWeight.Bold)
                            Text("${poz.widthMm} x ${poz.heightMm} mm • ${poz.quantity} adet")
                        }
                        if (pozes.size > 1) {
                            IconButton(onClick = { onDelete(poz.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Sil")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryTab(
    projectName: String,
    config: ProfileSeriesConfig,
    pozes: List<PozItem>,
    summary: ProjectSummary,
    onShare: (String) -> Unit,
    onCopy: (String) -> Unit
) {
    val shareText = remember(projectName, config, pozes, summary) {
        buildShareText(projectName, config, pozes, summary)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onShare(shareText) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Share, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Paylaş")
                }
                OutlinedButton(onClick = { onCopy(shareText) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ContentCopy, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Kopyala")
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Genel Özet (${config.id.label})", fontWeight = FontWeight.Bold)
                    Text("Toplam Cam Alanı: ${"%.2f".format(summary.totalAreaM2)} m²")
                    val totalBars = summary.barsByProfile.values.sumOf { it.size }
                    Text("Toplam Profil Boyu: $totalBars boy (${config.barLengthMm} mm)")
                }
            }
        }

        summary.barsByProfile.forEach { (profileType, bars) ->
            item {
                val totalWaste = bars.sumOf { it.wasteMm }
                val pct = if (bars.isNotEmpty()) totalWaste * 100.0 / (bars.size * config.barLengthMm) else 0.0
                Text(
                    "$profileType — ${bars.size} boy (Fire: ${"%.1f".format(pct)}%)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            items(bars) { bar ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Boy ${bar.barIndex} • Artık: ${bar.wasteMm} mm",
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFFECEFF1))
                        ) {
                            bar.pieces.forEachIndexed { idx, p ->
                                val frac = (p.lengthMm.toFloat() / bar.barLengthMm.toFloat()).coerceAtLeast(0.05f)
                                val bg = if (idx % 2 == 0) Color(0xFF1976D2) else Color(0xFF00838F)
                                Box(
                                    modifier = Modifier
                                        .weight(frac)
                                        .fillMaxHeight()
                                        .border(1.dp, Color.White)
                                        .background(bg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${p.pozRef}:${p.lengthMm}",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (summary.glazingRows.isNotEmpty()) {
            item {
                Text("Cam Ölçüleri", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            items(summary.glazingRows) { g ->
                Text("• ${g.pozRef}: ${g.qty} adet — ${g.widthMm} x ${g.heightMm} mm")
            }
        }
    }
}

@Composable
private fun SeriesSettingsTab(
    activeSeries: SeriesId,
    config: ProfileSeriesConfig,
    onSelectSeries: (SeriesId) -> Unit,
    onUpdateConfig: (ProfileSeriesConfig) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeriesId.entries.forEach { id ->
                FilterChip(
                    selected = activeSeries == id,
                    onClick = { onSelectSeries(id) },
                    label = { Text(id.label) }
                )
            }
        }

        NumField("Boy Uzunluğu (mm)", config.barLengthMm) {
            onUpdateConfig(config.copy(barLengthMm = it.coerceIn(1000, 12000)))
        }
        NumField("Testere Payı (mm)", config.kerfMm) {
            onUpdateConfig(config.copy(kerfMm = it.coerceIn(0, 20)))
        }
        NumField("Kasa Genişliği (mm)", config.frameWidthMm) {
            onUpdateConfig(config.copy(frameWidthMm = it.coerceIn(20, 150)))
        }
        NumField("Kanat Genişliği (mm)", config.sashWidthMm) {
            onUpdateConfig(config.copy(sashWidthMm = it.coerceIn(20, 150)))
        }
        NumField("Kayıt Genişliği (mm)", config.mullionWidthMm) {
            onUpdateConfig(config.copy(mullionWidthMm = it.coerceIn(20, 150)))
        }
        NumField("Kanat Bini Payı (mm)", config.sashOverlapMm) {
            onUpdateConfig(config.copy(sashOverlapMm = it.coerceIn(0, 30)))
        }
        NumField("Cam Çıtası Düşümü (mm)", config.glazingDeductionMm) {
            onUpdateConfig(config.copy(glazingDeductionMm = it.coerceIn(0, 60)))
        }

        OutlinedButton(
            onClick = { onUpdateConfig(defaultSeriesConfig(activeSeries)) }
        ) {
            Text("${activeSeries.label} Varsayılanlarına Dön")
        }
    }
}

@Composable
private fun NumField(label: String, value: Int, onValue: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { s ->
            text = s
            s.toIntOrNull()?.let { onValue(it) }
        },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}
